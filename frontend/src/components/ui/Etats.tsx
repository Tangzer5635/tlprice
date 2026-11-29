import type { ReactNode } from "react";

/** Texte discret quand une liste est vide. */
export function Vide({ children }: { children: ReactNode }) {
  return <p className="vide">{children}</p>;
}

/** Indication de chargement, centree. */
export function Chargement({ children = "Chargement…" }: { children?: ReactNode }) {
  return <p className="attente">{children}</p>;
}
