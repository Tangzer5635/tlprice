import { useCallback, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { api } from "../lib/client";
import type { Mouvement, Scenario, SoldeProjete } from "../lib/types";
import { useChargement } from "../hooks/useChargement";
import { useStatutBanque } from "../hooks/useStatutBanque";
import { useComptes } from "../hooks/useComptes";
import CourbeSolde, { type PointPasse } from "../components/CourbeSolde";
import RepartitionCategories from "../components/RepartitionCategories";
import Budgets from "../components/solde/Budgets";
import TirerPourRafraichir from "../components/TirerPourRafraichir";
import ChoixScenario from "../components/solde/ChoixScenario";
import ListeMouvements from "../components/solde/ListeMouvements";
import SoldeHero, { HORIZON_PAR_DEFAUT, SoldeSquelette } from "../components/solde/SoldeHero";
import { Bouton, Message, SelecteurCompte } from "../components/ui";

type Projections = { reelle: SoldeProjete; affichee: SoldeProjete };

/** L ecran d accueil : le solde projete, sa courbe et ce qui l explique. */
export default function Tableau() {
  const [date, setDate] = useState(HORIZON_PAR_DEFAUT());
  // ?scenario=ID : ouvert depuis le simulateur, le scenario est deja applique.
  const [params] = useSearchParams();
  const [scenario, setScenario] = useState<number | null>(params.get("scenario") ? Number(params.get("scenario")) : null);
  const [message, setMessage] = useState("");
  const [sync, setSync] = useState(false);
  const { connectee } = useStatutBanque();
  const comptes = useComptes();
  const filtre = comptes.parametre ? "&" + comptes.parametre : "";

  const { donnees: projections, erreur, recharger } = useChargement<Projections | null>(async () => {
    if (!comptes.pret) return null;
    const reelle: SoldeProjete = await api.get("/api/solde/projete?date=" + date + filtre);
    const affichee = scenario === null ? reelle
      : await api.get("/api/solde/projete?date=" + date + "&scenario=" + scenario + filtre);
    return { reelle, affichee };
  }, [date, scenario, filtre, comptes.pret]);

  const { donnees: historique } = useChargement<PointPasse[] | null>(
    () => (comptes.pret ? api.get("/api/historique?jours=45" + filtre) : Promise.resolve(null)),
    [filtre, comptes.pret]
  );
  const { donnees: scenarios } = useChargement<Scenario[]>(() => api.get("/api/scenarios"));

  const synchroniser = useCallback(async () => {
    setSync(true);
    setMessage("");
    try {
      await api.post("/api/banque/synchroniser");
      await Promise.all([recharger(), comptes.recharger()]);
      setMessage("Solde synchronise avec ta banque.");
    } catch (e) {
      setMessage(e instanceof Error ? e.message : "Erreur");
    } finally {
      setSync(false);
    }
  }, [recharger, comptes.recharger]);

  const supprimerDepense = async (m: Mouvement) => {
    if (!window.confirm("Supprimer « " + m.libelle + " » ? Elle ne sera plus comptee dans ton solde.")) return;
    try {
      await api.supprimer("/api/transactions/" + m.transactionId);
      await recharger();
    } catch (e) {
      setMessage(e instanceof Error ? e.message : "Erreur");
    }
  };

  if (!projections) return erreur ? <Message type="erreur">{erreur}</Message> : <SoldeSquelette />;
  const { reelle, affichee } = projections;

  return (
    <TirerPourRafraichir onRafraichir={synchroniser} actif={connectee}>
      <SelecteurCompte comptes={comptes.actifs} valeur={comptes.selection} onChange={comptes.choisir} />
      <SoldeHero projection={affichee} date={date} onDate={setDate}>
        <ChoixScenario
          scenarios={scenarios ?? []}
          actif={scenario}
          onChoisir={setScenario}
          reel={reelle.soldeProjete}
          avecScenario={affichee.soldeProjete}
        />

        <div className="hero-actions">
          {connectee ? (
            <Bouton className="masquer-mobile" onClick={synchroniser} occupe={sync}>
              Synchroniser avec ma banque
            </Bouton>
          ) : (
            <Link to="/banque" className="bouton secondaire">Connecter ma banque</Link>
          )}
        </div>
        <Message>{message}</Message>

        <CourbeSolde
          soldeReel={affichee.soldeReel}
          dateMaj={affichee.dateMaj}
          dateProjection={affichee.dateProjection}
          mouvements={affichee.mouvements}
          historique={historique ?? []}
        />
      </SoldeHero>

      <RepartitionCategories
        mouvements={comptes.selection === "tous" ? affichee.mouvements.filter((m) => !m.virement) : affichee.mouvements}
      />

      <Budgets />

      <section className="regle">
        <h2 className="titre-section">D ici la</h2>
        <ListeMouvements
          mouvements={affichee.mouvements}
          onSupprimerDepense={supprimerDepense}
          nomCompte={comptes.selection === "tous" ? comptes.nomDe : undefined}
        />
      </section>
    </TirerPourRafraichir>
  );
}
