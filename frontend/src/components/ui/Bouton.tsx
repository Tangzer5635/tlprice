import type { ButtonHTMLAttributes } from "react";

type Variante = "plein" | "secondaire" | "texte" | "danger" | "accent";

type Props = ButtonHTMLAttributes<HTMLButtonElement> & {
  variante?: Variante;
  petit?: boolean;
  /** Affiche « … » et desactive le bouton pendant une action. */
  occupe?: boolean;
};

const CLASSES: Record<Variante, string> = {
  plein: "bouton",
  secondaire: "bouton secondaire",
  accent: "bouton accent",
  texte: "bouton-texte",
  danger: "bouton-texte danger",
};

/** Le bouton de l app : une variante, une taille, un etat « occupe ». */
export default function Bouton({ variante = "plein", petit, occupe, disabled, className, children, ...reste }: Props) {
  const classes = [CLASSES[variante], petit ? "petit" : "", className ?? ""].filter(Boolean).join(" ");
  return (
    <button type="button" className={classes} disabled={disabled || occupe} {...reste}>
      {occupe ? "…" : children}
    </button>
  );
}
