import { useMemo } from "react";
import { euros } from "../../lib/format";
import type { JourCalendrier } from "../../lib/types";

/** Revenus, depenses et reste du mois affiche. */
/** sansVirements : vue Tous, ou un virement entre ses comptes n est ni un revenu ni une depense. */
export default function BilanMois({ jours, sansVirements }: { jours: JourCalendrier[]; sansVirements?: boolean }) {
  const { revenus, depenses } = useMemo(() => {
    let revenus = 0, depenses = 0;
    for (const j of jours) {
      for (const m of j.mouvements) {
        if (m.origine === "SCENARIO" || (sansVirements && m.virement)) continue;
        if (m.type === "CREDIT") revenus += Number(m.montant);
        else depenses += Number(m.montant);
      }
    }
    return { revenus, depenses };
  }, [jours, sansVirements]);
  const reste = revenus - depenses;

  return (
    <section className="recap-mois">
      <div className="recap-bloc">
        <span className="etiquette">Revenus</span>
        <div className="recap-valeur texte-credit">+ {euros(revenus)}</div>
      </div>
      <div className="recap-bloc">
        <span className="etiquette">Depenses</span>
        <div className="recap-valeur texte-debit">− {euros(depenses)}</div>
      </div>
      <div className="recap-bloc">
        <span className="etiquette">Reste</span>
        <div className={"recap-valeur" + (reste < 0 ? " texte-debit" : "")}>{euros(reste)}</div>
      </div>
    </section>
  );
}
