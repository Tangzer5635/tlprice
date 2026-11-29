type Option<T> = { valeur: T; libelle: string };

type Props<T> = {
  options: Option<T>[];
  valeur: T;
  onChange: (valeur: T) => void;
  etiquette?: string;
};

/** Choix exclusif en pastilles (periode, horizon...). */
export default function Puces<T extends string | number>({ options, valeur, onChange, etiquette }: Props<T>) {
  return (
    <div className="horizon-puces" role="group" aria-label={etiquette}>
      {etiquette && <span className="etiquette">{etiquette}</span>}
      {options.map((o) => (
        <button
          key={String(o.valeur)}
          type="button"
          className={"puce" + (o.valeur === valeur ? " active" : "")}
          aria-pressed={o.valeur === valeur}
          onClick={() => onChange(o.valeur)}
        >
          {o.libelle}
        </button>
      ))}
    </div>
  );
}
