import type { ReactNode } from "react";

type Props = {
  titre: ReactNode;
  intro?: ReactNode;
  /** Boutons alignes a droite du titre (sur grand ecran). */
  actions?: ReactNode;
};

export default function EnTetePage({ titre, intro, actions }: Props) {
  return (
    <header className="entete-page">
      <div className="entete-page-ligne">
        <h1 className="titre-page">{titre}</h1>
        {actions && <div className="entete-page-actions">{actions}</div>}
      </div>
      {intro && <p className="intro">{intro}</p>}
    </header>
  );
}
