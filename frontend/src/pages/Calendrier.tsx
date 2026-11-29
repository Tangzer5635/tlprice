import { useState } from "react";
import { api } from "../lib/client";
import { NOMS_MOIS } from "../lib/format";
import type { JourCalendrier } from "../lib/types";
import { useChargement } from "../hooks/useChargement";
import { useComptes } from "../hooks/useComptes";
import BilanMois from "../components/calendrier/BilanMois";
import DetailJour from "../components/calendrier/DetailJour";
import GrilleMois from "../components/calendrier/GrilleMois";
import { Message, SelecteurCompte } from "../components/ui";

/** Le mois civil, jour par jour, avec le solde de fin de journee. */
export default function Calendrier() {
  const maintenant = new Date();
  const [annee, setAnnee] = useState(maintenant.getFullYear());
  const [mois, setMois] = useState(maintenant.getMonth() + 1);
  const [jourOuvert, setJourOuvert] = useState<JourCalendrier | null>(null);

  const comptes = useComptes();
  const { donnees: jours, erreur } = useChargement<JourCalendrier[] | null>(
    () => comptes.pret
      ? api.get(`/api/calendrier/${annee}/${String(mois).padStart(2, "0")}` + (comptes.parametre ? "?" + comptes.parametre : ""))
      : Promise.resolve(null),
    [annee, mois, comptes.parametre, comptes.pret]
  );

  const naviguer = (delta: number) => {
    const d = new Date(annee, mois - 1 + delta, 1);
    setAnnee(d.getFullYear());
    setMois(d.getMonth() + 1);
  };

  return (
    <div>
      <div className="titre-mois">
        <button className="fleche" onClick={() => naviguer(-1)} aria-label="Mois precedent">‹</button>
        <h1 className="titre-page nomargin">{NOMS_MOIS[mois - 1]} {annee}</h1>
        <button className="fleche" onClick={() => naviguer(1)} aria-label="Mois suivant">›</button>
      </div>

      <SelecteurCompte comptes={comptes.actifs} valeur={comptes.selection} onChange={comptes.choisir} />
      <BilanMois jours={jours ?? []} sansVirements={comptes.selection === "tous"} />
      <Message type="erreur">{erreur}</Message>
      <GrilleMois jours={jours ?? []} onNaviguer={naviguer} onChoisirJour={setJourOuvert} />

      {jourOuvert && <DetailJour jour={jourOuvert} onFermer={() => setJourOuvert(null)} />}
    </div>
  );
}
