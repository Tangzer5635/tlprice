import type { ReactNode } from "react";
import { dateFr, euros, formatLocal } from "../../lib/format";
import type { SoldeProjete } from "../../lib/types";

const finDeMois = () => {
  const d = new Date();
  return formatLocal(new Date(d.getFullYear(), d.getMonth() + 1, 0));
};

const dansNJours = (n: number) => {
  const d = new Date();
  d.setDate(d.getDate() + n);
  return formatLocal(d);
};

export const HORIZON_PAR_DEFAUT = finDeMois;

const horizons = () => [
  { libelle: "7 jours", valeur: dansNJours(7) },
  { libelle: "Fin du mois", valeur: finDeMois() },
  { libelle: "30 jours", valeur: dansNJours(30) },
  { libelle: "90 jours", valeur: dansNJours(90) },
  { libelle: "12 mois", valeur: dansNJours(365) },
];

type Props = {
  projection: SoldeProjete;
  date: string;
  onDate: (d: string) => void;
  /** Contenu sous les chiffres : choix du scenario, synchro, courbe... */
  children?: ReactNode;
};

/** Le chiffre qui compte : ce qu il restera a la date choisie. */
export default function SoldeHero({ projection, date, onDate, children }: Props) {
  return (
    <section className="hero">
      <p className="hero-eyebrow">Ce qu il te restera le {dateFr(projection.dateProjection)}</p>
      <p className={"hero-montant" + (projection.soldeProjete < 0 ? " negatif" : "")}>
        {euros(projection.soldeProjete)}
      </p>

      <div className="horizon-puces" role="group" aria-label="Horizon de projection">
        {horizons().map((h) => (
          <button key={h.libelle} className={"puce" + (date === h.valeur ? " active" : "")} onClick={() => onDate(h.valeur)}>
            {h.libelle}
          </button>
        ))}
        <input
          type="date"
          className="horizon-date"
          value={date}
          min={formatLocal(new Date())}
          onChange={(e) => onDate(e.target.value)}
          aria-label="Autre date"
        />
      </div>

      <div className="hero-bandes">
        <span className="bande">
          <em>Banque</em>
          <strong>{euros(projection.soldeReel)}</strong>
          <i>au {dateFr(projection.dateMaj)}</i>
        </span>
        <span className="bande">
          <em>Entrees</em>
          <strong className="texte-credit">+ {euros(projection.totalCredits)}</strong>
        </span>
        <span className="bande">
          <em>Sorties</em>
          <strong className="texte-debit">− {euros(projection.totalDebits)}</strong>
        </span>
      </div>

      {children}
    </section>
  );
}

/** Squelette pendant le chargement : la page ne saute pas. */
export function SoldeSquelette() {
  return (
    <div aria-busy="true" aria-label="Chargement du solde">
      <section className="hero">
        <div className="squelette squelette-eyebrow" />
        <div className="squelette squelette-montant" />
        <div className="squelette squelette-ligne" />
      </section>
      <div className="squelette squelette-courbe" />
    </div>
  );
}
