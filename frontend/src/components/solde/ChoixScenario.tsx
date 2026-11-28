import { euros } from "../../lib/format";

type Props = {
  scenarios: { id: number; nom: string }[];
  actif: number | null;
  onChoisir: (id: number | null) => void;
  /** Soldes reel et avec scenario, pour afficher l ecart. */
  reel?: number;
  avecScenario?: number;
};

/** Bascule entre le reel et un scenario, avec ce que l hypothese change. */
export default function ChoixScenario({ scenarios, actif, onChoisir, reel, avecScenario }: Props) {
  if (scenarios.length === 0) return null;
  const ecart = reel != null && avecScenario != null ? avecScenario - reel : null;
  return (
    <div className="scenario-barre" role="group" aria-label="Scenario">
      <div className="horizon-puces">
        <button className={"puce" + (actif === null ? " active" : "")} onClick={() => onChoisir(null)}>
          Reel
        </button>
        {scenarios.map((s) => (
          <button
            key={s.id}
            className={"puce puce-scenario" + (actif === s.id ? " active" : "")}
            onClick={() => onChoisir(actif === s.id ? null : s.id)}
          >
            {s.nom}
          </button>
        ))}
      </div>
      {actif !== null && ecart !== null && reel != null && (
        <p className="scenario-compare">
          Reel <strong>{euros(reel)}</strong>
          {" → "}
          <span className={ecart < 0 ? "texte-debit" : "texte-credit"}>
            {ecart < 0 ? "−" : "+"} {euros(Math.abs(ecart))}
          </span>
        </p>
      )}
    </div>
  );
}
