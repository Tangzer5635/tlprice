import type { ReactNode } from "react";

/** Etiquette + controle de saisie, pour les formulaires en grille. */
export default function Champ({ libelle, large, children }: { libelle: string; large?: boolean; children: ReactNode }) {
  return (
    <label className={"champ" + (large ? " champ-large" : "")}>
      <span>{libelle}</span>
      {children}
    </label>
  );
}
