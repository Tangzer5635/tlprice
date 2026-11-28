import { euros } from "../../lib/format";
import type { Sens } from "../../lib/types";

/** Montant signe et colore : − en rouge pour un debit, + en vert pour un credit. */
export default function Montant({ valeur, type, className }: { valeur: number; type: Sens; className?: string }) {
  const debit = type === "DEBIT";
  return (
    <span className={"mouvement-montant " + (debit ? "texte-debit" : "texte-credit") + (className ? " " + className : "")}>
      {debit ? "−" : "+"} {euros(valeur)}
    </span>
  );
}
