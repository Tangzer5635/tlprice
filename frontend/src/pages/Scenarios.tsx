import { useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { api } from "../lib/client";
import { formatLocal } from "../lib/format";
import type { Scenario, Sens } from "../lib/types";
import CourbeComparaison from "../components/CourbeComparaison";
import ChronologieScenario from "../components/scenarios/ChronologieScenario";
import LigneHypothese from "../components/scenarios/LigneHypothese";
import VerdictScenario, { COULEURS } from "../components/scenarios/VerdictScenario";
import { Bouton, Message } from "../components/ui";
import {
  ajouterMois, deplier, montantNombre, nouvelleCle, replier, trajectoires, verdict,
  type LigneApi, type LigneEdition, type MouvementSimple,
} from "../scenarioCalcul";

type Projection = { soldeReel: number; dateMaj: string; mouvements: MouvementSimple[] };

const HORIZONS = [
  { libelle: "1 mois", mois: 1 },
  { libelle: "3 mois", mois: 3 },
  { libelle: "6 mois", mois: 6 },
  { libelle: "1 an", mois: 12 },
];

const aujourdhui = () => formatLocal(new Date());

const nouvelleLigne = (type: Sens, repetition = 1, libelle = ""): LigneEdition => ({
  cle: nouvelleCle(),
  libelle,
  montant: "",
  type,
  categorie: type === "CREDIT" ? "REVENUS" : "AUTRE",
  date: aujourdhui(),
  repetition,
});

/** « Et si… » : des paiements hypothetiques et leur effet sur le solde. */
export default function Scenarios() {
  const [scenarios, setScenarios] = useState<Scenario[]>([]);
  const [selection, setSelection] = useState<number | null>(null);
  const [nom, setNom] = useState("");
  const [lignes, setLignes] = useState<LigneEdition[]>([nouvelleLigne("DEBIT")]);
  const [reference, setReference] = useState("");
  const [projection, setProjection] = useState<Projection | null>(null);
  const [horizonMois, setHorizonMois] = useState<number | null>(null);
  const [erreur, setErreur] = useState("");
  const [enCours, setEnCours] = useState(false);

  const hypotheses = useMemo(() => deplier(lignes), [lignes]);
  const modifie = JSON.stringify([nom.trim(), hypotheses]) !== reference;

  // Horizon auto : 3 mois, ou un mois apres le dernier paiement.
  const horizon = useMemo(() => {
    if (horizonMois !== null) return ajouterMois(aujourdhui(), horizonMois);
    const dernier = hypotheses.reduce((d, h) => (h.date > d ? h.date : d), aujourdhui());
    const auto = ajouterMois(dernier, 1);
    const min = ajouterMois(aujourdhui(), 3);
    const max = ajouterMois(aujourdhui(), 60);
    return auto < min ? min : auto > max ? max : auto;
  }, [horizonMois, hypotheses]);

  const ouvrir = (s: Scenario | null) => {
    setErreur("");
    if (s === null) {
      setSelection(null);
      setNom("");
      setLignes([nouvelleLigne("DEBIT")]);
      setReference(JSON.stringify(["", []]));
      return;
    }
    const replies = replier(s.lignes as LigneApi[]);
    setSelection(s.id);
    setNom(s.nom);
    setLignes(replies.length ? replies : [nouvelleLigne("DEBIT")]);
    setReference(JSON.stringify([s.nom.trim(), deplier(replies)]));
  };

  const chargerListe = async () => {
    const l: Scenario[] = await api.get("/api/scenarios");
    setScenarios(l);
    return l;
  };

  useEffect(() => {
    chargerListe().then((l) => ouvrir(l[0] ?? null)).catch((e) => {
      setErreur(e.message);
      ouvrir(null);
    });
  }, []);

  useEffect(() => {
    api.get("/api/solde/projete?date=" + horizon).then(setProjection).catch((e) => setErreur(e.message));
  }, [horizon]);

  const maj = (cle: string, modif: Partial<LigneEdition>) =>
    setLignes((l) => l.map((x) => (x.cle === cle ? { ...x, ...modif } : x)));

  const enregistrer = async () => {
    setErreur("");
    if (!nom.trim()) return setErreur("Donne un nom au scenario.");
    if (lignes.some((l) => !l.libelle.trim() && montantNombre(l.montant) > 0)) {
      return setErreur("Donne un nom a chaque paiement.");
    }
    if (hypotheses.length === 0) return setErreur("Ajoute au moins un paiement avec un nom et un montant.");
    setEnCours(true);
    try {
      const corps = { nom: nom.trim(), lignes: hypotheses };
      const s: Scenario = selection === null
        ? await api.post("/api/scenarios", corps)
        : await api.put("/api/scenarios/" + selection, corps);
      const liste = await chargerListe();
      ouvrir(liste.find((x) => x.id === s.id) ?? s);
    } catch (e) {
      setErreur(e instanceof Error ? e.message : "Erreur");
    } finally {
      setEnCours(false);
    }
  };

  const supprimer = async () => {
    if (selection === null || !window.confirm("Supprimer « " + nom + " » ?")) return;
    try {
      await api.supprimer("/api/scenarios/" + selection);
      ouvrir((await chargerListe())[0] ?? null);
    } catch (e) {
      setErreur(e instanceof Error ? e.message : "Erreur");
    }
  };

  const points = useMemo(
    () => projection ? trajectoires(projection.soldeReel, projection.dateMaj, horizon, projection.mouvements, hypotheses) : [],
    [projection, horizon, hypotheses]
  );
  const v = points.length > 1 ? verdict(points, null) : null;

  const etapes = useMemo(() => {
    const parDate = new Map(points.map((p) => [p.date, p]));
    return lignes
      .filter((l) => l.libelle.trim() && montantNombre(l.montant) > 0 && l.date)
      .map((l) => {
        const fin = ajouterMois(l.date, l.repetition - 1);
        return {
          cle: l.cle, libelle: l.libelle.trim(), type: l.type, montant: montantNombre(l.montant),
          repetition: l.repetition, date: l.date, fin, apres: parDate.get(fin)?.avec ?? null,
        };
      })
      .sort((a, b) => a.date.localeCompare(b.date));
  }, [lignes, points]);

  return (
    <div className="simulateur">
      <h1 className="titre-page">Et si…</h1>

      <div className="horizon-puces onglets-scenarios">
        {scenarios.map((s) => (
          <button key={s.id} className={"puce" + (selection === s.id ? " active" : "")} onClick={() => ouvrir(s)}>
            {s.nom}
          </button>
        ))}
        <button className={"puce puce-nouveau" + (selection === null ? " active" : "")} onClick={() => ouvrir(null)}>
          ＋ Nouveau
        </button>
      </div>

      {v && <VerdictScenario verdict={v} horizon={horizon} vide={hypotheses.length === 0} />}

      <section className="hero">
        <div className="horizon-puces" role="group" aria-label="Horizon">
          {HORIZONS.map((h) => (
            <button key={h.mois} className={"puce" + (horizonMois === h.mois ? " active" : "")}
              onClick={() => setHorizonMois(horizonMois === h.mois ? null : h.mois)}>
              {h.libelle}
            </button>
          ))}
        </div>
        {points.length > 1
          ? <CourbeComparaison points={points} seuil={null} evenements={hypotheses} couleur={v ? COULEURS[v.niveau] : "var(--accent)"} />
          : <div className="squelette squelette-courbe" />}
      </section>

      <section className="carte-parametre editeur-scenario">
        <label className="hypothese-champ nom-scenario-champ">
          <span>Nom du scenario</span>
          <input
            className="nom-scenario"
            placeholder="Vacances a Rome, nouvelle voiture…"
            value={nom}
            onChange={(e) => setNom(e.target.value)}
            maxLength={120}
          />
        </label>

        <ul className="lignes-hypotheses">
          {lignes.map((l, i) => (
            <LigneHypothese
              key={l.cle}
              ligne={l}
              numero={i + 1}
              onChange={(modif) => maj(l.cle, modif)}
              onRetirer={() => setLignes((x) => (x.length > 1 ? x.filter((y) => y.cle !== l.cle) : [nouvelleLigne("DEBIT")]))}
            />
          ))}
        </ul>

        <div className="ajouts">
          <button type="button" className="puce" onClick={() => setLignes((x) => [...x, nouvelleLigne("DEBIT")])}>− Depense</button>
          <button type="button" className="puce" onClick={() => setLignes((x) => [...x, nouvelleLigne("CREDIT")])}>+ Rentree</button>
          <button type="button" className="puce" onClick={() => setLignes((x) => [...x, nouvelleLigne("DEBIT", 12, "Mensualite")])}>↻ Mensualite</button>
        </div>

        <Message type="erreur">{erreur}</Message>

        <div className="hero-actions">
          <Bouton onClick={enregistrer} occupe={enCours} disabled={!modifie}>
            {selection === null || modifie ? "Enregistrer" : "Enregistre ✓"}
          </Bouton>
          {selection !== null && !modifie && (
            <Link className="bouton secondaire" to={"/?scenario=" + selection}>Voir sur Solde</Link>
          )}
          {selection !== null && <Bouton variante="danger" onClick={supprimer}>Supprimer</Bouton>}
        </div>
      </section>

      <ChronologieScenario etapes={etapes} />
    </div>
  );
}
