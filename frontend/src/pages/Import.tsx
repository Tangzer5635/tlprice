import { useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { api } from "../lib/client";
import type { Categorie } from "../lib/categories";
import { jourLong, prochaineDate } from "../lib/format";
import type { TransactionBancaire } from "../lib/types";
import { useAction, useChargement } from "../hooks/useChargement";
import { useStatutBanque } from "../hooks/useStatutBanque";
import { useComptes, type Selection } from "../hooks/useComptes";
import FeuilleBasse from "../components/FeuilleBasse";
import FormulaireOperation, { type SaisieOperation } from "../components/operations/FormulaireOperation";
import FormulairePonctuel, { type SaisiePonctuelle } from "../components/import/FormulairePonctuel";
import LigneImport from "../components/import/LigneImport";
import { Bouton, Chargement, EnTetePage, Message, Puces, SelecteurCompte, Vide } from "../components/ui";

type Formulaire = { mode: "recurrent" | "ponctuel"; ligne: TransactionBancaire };

/** Nom propose pour une ligne : la regle apprise, sinon l abonnement reconnu. */
const nomPropose = (l: TransactionBancaire) => l.libelleAuto ?? l.nomAbonnement ?? l.libelle;

const categorieProposee = (l: TransactionBancaire): Categorie =>
  l.categorieAuto ?? (l.type === "CREDIT" ? "REVENUS" : l.nomAbonnement ? "ABONNEMENTS" : "AUTRE");

/**
 * L historique bancaire, lu depuis le cache du serveur (instantane). Il est
 * recharge tout seul a chaque synchro et chaque jour a midi.
 */
export default function Import() {
  const { connectee, chargement: chargementBanque } = useStatutBanque();
  const [jours, setJours] = useState(30);
  const [abonnementsSeuls, setAbonnementsSeuls] = useState(false);
  const [voirIgnorees, setVoirIgnorees] = useState(false);
  const [enRenommage, setEnRenommage] = useState<number | null>(null);
  const [formulaire, setFormulaire] = useState<Formulaire | null>(null);
  const [message, setMessage] = useState("");
  const action = useAction();
  const comptes = useComptes();
  // Filtre propre a l import : par defaut les lignes de tous les comptes.
  const [compteFiltre, setCompteFiltre] = useState<Selection>("tous");
  const avecBanque = comptes.actifs.filter((c) => !c.manuel);

  const { donnees: lignes, chargement, erreur, recharger } = useChargement<TransactionBancaire[]>(
    () => api.get("/api/banque/transactions?jours=" + jours),
    [jours]
  );

  const visibles = useMemo(
    () => (lignes ?? []).filter((l) => (voirIgnorees || !l.ignoree) && (!abonnementsSeuls || l.nomAbonnement !== null)
      && (compteFiltre === "tous" || l.compteId === compteFiltre)),
    [lignes, voirIgnorees, abonnementsSeuls, compteFiltre]
  );
  const probables = (lignes ?? []).filter((l) => l.nomAbonnement !== null && !l.dejaImporte && !l.ignoree).length;

  const parJour = useMemo(() => {
    const groupes = new Map<string, TransactionBancaire[]>();
    for (const l of visibles) groupes.set(l.date, [...(groupes.get(l.date) ?? []), l]);
    return Array.from(groupes.entries()).sort(([a], [b]) => b.localeCompare(a));
  }, [visibles]);

  // ---- Actions ----

  const lier = (ligne: TransactionBancaire, type: "IMPORT" | "PONCTUELLE", cibleId: number) =>
    api.post(`/api/banque/transactions/${ligne.id}/lien`, { type, cibleId });

  /** Retenir le nom choisi pour les prochaines lignes semblables. */
  const apprendre = async (ligne: TransactionBancaire, libelle: string, categorie: Categorie) => {
    if (libelle === ligne.libelle && ligne.libelleAuto === null) return;
    try {
      await api.post("/api/regles-renommage", { libelleOriginal: ligne.libelle, libelleFinal: libelle, categorie });
    } catch {
      /* libelle trop generique pour une regle : sans gravite */
    }
  };

  const creerOperation = async (ligne: TransactionBancaire, saisie: SaisieOperation) => {
    const op = await api.post("/api/operations", saisie);
    await apprendre(ligne, saisie.libelle, saisie.categorie);
    await lier(ligne, "IMPORT", op.id);
  };

  const ajouterAbonnement = (ligne: TransactionBancaire) =>
    action.executer(async () => {
      const jour = new Date(ligne.date + "T00:00:00").getDate();
      await creerOperation(ligne, {
        libelle: nomPropose(ligne),
        montant: ligne.montant,
        type: ligne.type,
        frequence: "MENSUELLE",
        jourDuMois: jour,
        categorie: categorieProposee(ligne),
        dateDebut: prochaineDate(ligne.date, "MENSUELLE"),
        dateFin: null,
        active: true,
        compteId: ligne.compteId,
      });
      setMessage(`${nomPropose(ligne)} ajoute aux abonnements (le ${jour} de chaque mois).`);
      await recharger();
    });

  const validerRecurrent = async (saisie: SaisieOperation) => {
    if (!formulaire) return;
    await creerOperation(formulaire.ligne, saisie);
    setFormulaire(null);
    setMessage(`${saisie.libelle} ajoute aux operations recurrentes.`);
    await recharger();
  };

  const validerPonctuel = async ({ versCompteManuel, ...saisie }: SaisiePonctuelle) => {
    if (!formulaire) return;
    // La ligne vient de la banque : la depense est deja debitee.
    const t = await api.post("/api/transactions", { ...saisie, debiteeEnBanque: true });
    // Virement vers un livret saisi a la main : on reporte le montant sur son solde.
    const livret = comptes.comptes.find((c) => c.id === versCompteManuel);
    if (livret) {
      await api.put("/api/comptes/" + livret.id, { solde: Math.round((Number(livret.solde) + saisie.montant) * 100) / 100 });
      await comptes.recharger();
    }
    await apprendre(formulaire.ligne, saisie.libelle, saisie.categorie);
    await lier(formulaire.ligne, "PONCTUELLE", t.id);
    setFormulaire(null);
    setMessage(livret ? `${saisie.libelle} : ${livret.nom} credite.` : `${saisie.libelle} ajoute.`);
    await recharger();
  };

  const enregistrerNom = (ligne: TransactionBancaire, libelle: string, categorie: Categorie) =>
    action.executer(async () => {
      await api.post("/api/regles-renommage", { libelleOriginal: ligne.libelle, libelleFinal: libelle, categorie });
      setEnRenommage(null);
      setMessage("Regle enregistree : les lignes semblables portent maintenant ce nom.");
      await recharger();
    });

  const oublierRegle = (ligne: TransactionBancaire) =>
    action.executer(async () => {
      await api.supprimer("/api/regles-renommage/" + ligne.regleId);
      setEnRenommage(null);
      await recharger();
    });

  const ignorer = (ligne: TransactionBancaire) =>
    action.executer(async () => {
      await api.patch(`/api/banque/transactions/${ligne.id}/ignoree`, { ignoree: !ligne.ignoree });
      await recharger();
    });

  const actualiser = () =>
    action.executer(async () => {
      await api.post("/api/banque/transactions/actualiser");
      setMessage("Historique recharge depuis ta banque.");
      await recharger();
    });

  // ---- Affichage ----

  if (chargementBanque) return <Chargement />;
  if (!connectee) {
    return (
      <div>
        <EnTetePage titre="Import bancaire" intro="Connecte d abord ta banque pour retrouver tes transactions ici." />
        <Link to="/banque" className="bouton">Connecter ma banque</Link>
      </div>
    );
  }

  return (
    <div>
      <EnTetePage
        titre="Import bancaire"
        intro="Transforme tes transactions en abonnements, operations recurrentes ou depenses. Touche un nom pour le renommer : tlprice retiendra la regle."
        actions={<Bouton variante="texte" onClick={actualiser} occupe={action.occupe}>Recharger depuis la banque</Bouton>}
      />

      <SelecteurCompte comptes={avecBanque} valeur={compteFiltre} onChange={setCompteFiltre} />
      <Puces<number>
        etiquette="Periode"
        valeur={jours}
        onChange={setJours}
        options={[30, 60, 90].map((n) => ({ valeur: n, libelle: n + " jours" }))}
      />
      <div className="horizon-puces">
        <button className={"puce" + (abonnementsSeuls ? " active" : "")} onClick={() => setAbonnementsSeuls(!abonnementsSeuls)}>
          Abonnements probables ({probables})
        </button>
        <button className={"puce" + (voirIgnorees ? " active" : "")} onClick={() => setVoirIgnorees(!voirIgnorees)}>
          Lignes ignorees
        </button>
      </div>

      <Message>{message}</Message>
      <Message type="erreur">{erreur || action.erreur}</Message>
      {chargement && !lignes && <Chargement>Chargement des transactions…</Chargement>}
      {lignes && parJour.length === 0 && <Vide>Aucune transaction sur cette periode.</Vide>}

      {parJour.map(([date, liste]) => (
        <section key={date} className="groupe-jour">
          <h3 className="jour-titre">{jourLong(date)}</h3>
          <ul className="liste-import">
            {liste.map((l) => (
              <LigneImport
                key={l.id}
                ligne={l}
                nomCompte={avecBanque.length > 1 && compteFiltre === "tous" ? comptes.nomDe(l.compteId) : undefined}
                enRenommage={enRenommage === l.id}
                occupe={action.occupe}
                onRenommer={() => setEnRenommage(l.id)}
                onEnregistrerNom={(libelle, categorie) => enregistrerNom(l, libelle, categorie)}
                onOublierRegle={() => oublierRegle(l)}
                onAnnulerRenommage={() => setEnRenommage(null)}
                onAbonnement={() => ajouterAbonnement(l)}
                onRecurrent={() => setFormulaire({ mode: "recurrent", ligne: l })}
                onPonctuel={() => setFormulaire({ mode: "ponctuel", ligne: l })}
                onIgnorer={() => ignorer(l)}
              />
            ))}
          </ul>
        </section>
      ))}

      {formulaire && (
        <FeuilleBasse
          onFermer={() => setFormulaire(null)}
          titre={
            <>
              <p className="hero-eyebrow">
                {formulaire.mode === "recurrent" ? "Nouvelle operation recurrente" : "Nouvelle depense ponctuelle"}
              </p>
              <p className="note">Libelle bancaire : <em>{formulaire.ligne.libelle}</em></p>
            </>
          }
        >
          {formulaire.mode === "recurrent" ? (
            <FormulaireOperation
              libelleValider="Creer"
              preremplie={{
                libelle: nomPropose(formulaire.ligne),
                montant: formulaire.ligne.montant,
                type: formulaire.ligne.type,
                frequence: "MENSUELLE",
                jourDuMois: new Date(formulaire.ligne.date + "T00:00:00").getDate(),
                categorie: categorieProposee(formulaire.ligne),
                // Apres l occurrence deja debitee : pas de double comptage.
                dateDebut: prochaineDate(formulaire.ligne.date, "MENSUELLE"),
                compteId: formulaire.ligne.compteId,
              }}
              onValider={validerRecurrent}
            />
          ) : (
            <FormulairePonctuel
              initiale={{
                libelle: nomPropose(formulaire.ligne),
                montant: formulaire.ligne.montant,
                type: formulaire.ligne.type,
                categorie: categorieProposee(formulaire.ligne),
                dateOperation: formulaire.ligne.date,
                compteId: formulaire.ligne.compteId,
              }}
              onValider={validerPonctuel}
            />
          )}
        </FeuilleBasse>
      )}
    </div>
  );
}
