import { libelleCategorie } from "../../lib/categories";
import { euros, jourLong } from "../../lib/format";
import type { JourCalendrier } from "../../lib/types";
import FeuilleBasse from "../FeuilleBasse";
import { Badge, Montant, Vide } from "../ui";

/** Ce qui se passe un jour donne : chaque mouvement, et le solde du soir. */
export default function DetailJour({ jour, onFermer }: { jour: JourCalendrier; onFermer: () => void }) {
  const net = jour.mouvements.reduce((n, m) => n + (m.type === "DEBIT" ? -m.montant : m.montant), 0);
  return (
    <FeuilleBasse
      onFermer={onFermer}
      titre={
        <>
          <p className="hero-eyebrow">{jourLong(jour.date)}</p>
          <p className="agenda-solde">
            Solde en fin de journee : <strong className={jour.soldeProjete < 0 ? "texte-debit" : ""}>{euros(jour.soldeProjete)}</strong>
          </p>
        </>
      }
    >
      {jour.mouvements.length === 0 ? (
        <Vide>Aucun mouvement ce jour.</Vide>
      ) : (
        <>
          <ul className="liste-mouvements">
            {jour.mouvements.map((m, i) => (
              <li key={i} className="mouvement mouvement-jour">
                <span className={"mouvement-barre " + (m.type === "DEBIT" ? "barre-debit" : "barre-credit")} />
                <span className="mouvement-libelle">
                  {m.libelle}
                  <span className="detail-frequence"> · {libelleCategorie(m.categorie)}</span>
                  {m.origine === "TRANSACTION" && <Badge>pas encore debitee</Badge>}
                </span>
                <Montant valeur={m.montant} type={m.type} />
              </li>
            ))}
          </ul>
          <p className="note">
            Total de la journee :{" "}
            <strong className={net < 0 ? "texte-debit" : "texte-credit"}>
              {net < 0 ? "−" : "+"} {euros(Math.abs(net))}
            </strong>
          </p>
        </>
      )}
    </FeuilleBasse>
  );
}
