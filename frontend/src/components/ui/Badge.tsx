import type { ReactNode } from "react";

type Variante = "neutre" | "auto" | "deja" | "abonnement" | "applepay";

/** Petite etiquette accolee a un libelle (« auto », « Apple Pay »...). */
export default function Badge({ variante = "neutre", titre, children }: {
  variante?: Variante;
  titre?: string;
  children: ReactNode;
}) {
  return (
    <em className={"badge" + (variante === "neutre" ? "" : " " + variante)} title={titre}>
      {children}
    </em>
  );
}
