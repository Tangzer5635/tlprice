import { dateFr, euros } from "../../lib/format";
import type { Sens } from "../../lib/types";

export type Etape = {
  cle: string;
  libelle: string;
  type: Sens;
  montant: number;
  repetition: number;
  date: string;
  fin: string;
  /** Solde juste apres la derniere occurrence, avec le scenario. */
  apres: number | null;
};

/** Les paiements du scenario dans l ordre, avec le solde apres chacun. */
export default function ChronologieScenario({ etapes }: { etapes: Etape[] }) {
  if (etapes.length === 0) return null;
  const total = etapes.reduce((t, e) => t + (e.type === "CREDIT" ? 1 : -1) * e.montant * e.repetition, 0);
  return (
    <section className="regle">
      <h2 className="titre-section">
        Au fil des jours{" "}
        <span className={total < 0 ? "texte-debit" : "texte-credit"}>
          {total < 0 ? "−" : "+"} {euros(Math.abs(total))}
        </span>
      </h2>
      <ol className="chronologie">
        {etapes.map((e) => (
          <li key={e.cle} className="chrono-etape">
            <span className="chrono-date">
              {dateFr(e.date)}
              {e.repetition > 1 && <> → {dateFr(e.fin)}</>}
            </span>
            <span className="chrono-libelle">{e.libelle}</span>
            <span className={"chrono-montant " + (e.type === "DEBIT" ? "texte-debit" : "texte-credit")}>
              {e.repetition > 1 && e.repetition + " × "}
              {e.type === "DEBIT" ? "−" : "+"} {euros(e.montant)}
            </span>
            <span className={"chrono-solde" + (e.apres !== null && e.apres < 0 ? " chrono-alerte" : "")}>
              {e.apres === null ? "—" : euros(e.apres)}
            </span>
          </li>
        ))}
      </ol>
    </section>
  );
}
