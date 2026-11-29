import { useMemo } from "react";
import { euros, formatLocal } from "../../lib/format";
import type { Mouvement } from "../../lib/types";
import { Badge, Bouton, Montant, Vide } from "../ui";

/** « aujourd hui », « demain », puis « mar. 12 nov. ». */
const jourRelatif = (iso: string) => {
  const ecart = Math.round(
    (new Date(iso + "T00:00:00").getTime() - new Date(formatLocal(new Date()) + "T00:00:00").getTime()) / 86400000
  );
  if (ecart === 0) return "aujourd hui";
  if (ecart === 1) return "demain";
  return new Date(iso + "T00:00:00").toLocaleDateString("fr-FR", { weekday: "short", day: "numeric", month: "short" });
};

type Props = {
  mouvements: Mouvement[];
  /** Suppression d une depense en attente (Apple Pay ou import). */
  onSupprimerDepense?: (m: Mouvement) => void;
  /** Vue « Tous » : nom du compte de chaque mouvement. */
  nomCompte?: (id: number | null) => string;
};

/**
 * Les mouvements groupes par jour, avec le net de chaque journee : sur un
 * telephone, une liste plate de quarante lignes ne dit plus quel jour est
 * charge.
 */
export default function ListeMouvements({ mouvements, onSupprimerDepense, nomCompte }: Props) {
  const parJour = useMemo(() => {
    const groupes = new Map<string, Mouvement[]>();
    for (const m of mouvements) {
      const liste = groupes.get(m.date);
      if (liste) liste.push(m);
      else groupes.set(m.date, [m]);
    }
    return Array.from(groupes.entries()).map(([jour, liste]) => ({
      jour,
      liste,
      net: liste.reduce((n, m) => n + (m.type === "DEBIT" ? -m.montant : m.montant), 0),
    }));
  }, [mouvements]);

  if (parJour.length === 0) return <Vide>Aucun mouvement prevu.</Vide>;

  return (
    <div className="jours">
      {parJour.map((g) => (
        <section key={g.jour} className="jour-bloc">
          <h3 className="jour-tete">
            <span className="jour-nom">{jourRelatif(g.jour)}</span>
            <span className={"jour-net " + (g.net < 0 ? "texte-debit" : "texte-credit")}>
              {g.net < 0 ? "−" : "+"} {euros(Math.abs(g.net))}
            </span>
          </h3>
          <ul className="liste-mouvements">
            {g.liste.map((m, i) => (
              <li key={i} className="mouvement mouvement-jour">
                <span className={"mouvement-barre " + (m.type === "DEBIT" ? "barre-debit" : "barre-credit")} />
                <span className="mouvement-libelle">
                  {m.libelle}
                  {nomCompte && <span className="detail-frequence"> · {nomCompte(m.compteId)}</span>}
                  {m.origine === "TRANSACTION" && <Badge>pas encore debitee</Badge>}
                  {m.origine === "SCENARIO" && <Badge variante="auto">scenario</Badge>}
                </span>
                <Montant valeur={m.montant} type={m.type} />
                {m.origine === "TRANSACTION" && m.transactionId != null && onSupprimerDepense && (
                  <Bouton variante="danger" petit aria-label={"Supprimer " + m.libelle} onClick={() => onSupprimerDepense(m)}>
                    ×
                  </Bouton>
                )}
              </li>
            ))}
          </ul>
        </section>
      ))}
    </div>
  );
}
