import { dateFr } from "../../lib/format";
import type { Verdict } from "../../scenarioCalcul";

/** Montant sans centimes : dans une tuile etroite, c est l ordre de grandeur qui compte. */
export const rond = (n: number) =>
  new Intl.NumberFormat("fr-FR", { style: "currency", currency: "EUR", maximumFractionDigits: 0 }).format(n);

export const COULEURS = { ok: "var(--credit)", seuil: "var(--alerte-bord)", decouvert: "var(--debit)" };

/** « Ca passe » ou « Decouvert le … », et ce que change le scenario. */
export default function VerdictScenario({ verdict: v, horizon, vide }: { verdict: Verdict; horizon: string; vide: boolean }) {
  const ecart = v.finAvec - v.finReel;
  const titre = vide ? "Ajoute un paiement"
    : v.niveau === "ok" ? "Ca passe"
    : "Decouvert le " + dateFr(v.date!);
  return (
    <section className={"verdict verdict-" + v.niveau}>
      <div className="verdict-tete">
        <span className="verdict-icone" aria-hidden="true">{v.niveau === "ok" ? "✓" : "✕"}</span>
        <div>
          <p className="verdict-titre">{titre}</p>
          {!vide && (
            <p className="verdict-sous">
              {v.niveau === "ok" ? "Marge au plus bas : " + rond(v.marge)
                : v.dejaSansScenario ? "Deja le cas sans ce scenario" : "A cause de ce scenario"}
            </p>
          )}
        </div>
      </div>
      <div className="hero-bandes">
        <span className="bande">
          <em>Sans</em>
          <strong>{rond(v.finReel)}</strong>
          <i>au {dateFr(horizon)}</i>
        </span>
        <span className="bande">
          <em>Avec</em>
          <strong style={{ color: COULEURS[v.niveau] }}>{rond(v.finAvec)}</strong>
          <i>{ecart < 0 ? "−" : "+"} {rond(Math.abs(ecart))}</i>
        </span>
        <span className="bande">
          <em>Point bas</em>
          <strong className={v.pointBas < 0 ? "texte-debit" : ""}>{rond(v.pointBas)}</strong>
          <i>{dateFr(v.datePointBas)}</i>
        </span>
      </div>
    </section>
  );
}
