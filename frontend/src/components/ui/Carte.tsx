import type { ReactNode } from "react";

type Props = {
  titre?: string;
  /** Phrase d explication sous le titre. */
  description?: ReactNode;
  children: ReactNode;
  className?: string;
};

/** Bloc encadre avec un titre : l unite de mise en page des ecrans. */
export default function Carte({ titre, description, children, className }: Props) {
  return (
    <section className={"carte-parametre" + (className ? " " + className : "")}>
      {titre && <h2 className="titre-section">{titre}</h2>}
      {description && <p className="note">{description}</p>}
      {children}
    </section>
  );
}
