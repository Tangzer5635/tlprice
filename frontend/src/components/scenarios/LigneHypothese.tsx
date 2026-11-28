import { euros } from "../../lib/format";
import { montantNombre, type LigneEdition } from "../../scenarioCalcul";

const REPETITIONS = [1, 2, 3, 4, 6, 10, 12, 18, 24, 36, 48, 60];

type Props = {
  ligne: LigneEdition;
  numero: number;
  onChange: (modif: Partial<LigneEdition>) => void;
  onRetirer: () => void;
};

/** Un paiement du scenario : son nom, son montant, sa date et sa repetition. */
export default function LigneHypothese({ ligne, numero, onChange, onRetirer }: Props) {
  const debit = ligne.type === "DEBIT";
  const sansNom = !ligne.libelle.trim() && montantNombre(ligne.montant) > 0;
  return (
    <li className={"hypothese " + (debit ? "est-debit" : "est-credit")}>
      <div className="hypothese-ligne">
        <button
          type="button"
          className="sens"
          onClick={() => onChange({ type: debit ? "CREDIT" : "DEBIT" })}
          aria-label={debit ? "Depense (toucher pour rentree)" : "Rentree (toucher pour depense)"}
        >
          {debit ? "−" : "+"}
        </button>
        <label className="hypothese-champ hypothese-libelle">
          <span>Nom du paiement {numero}</span>
          <input
            placeholder={debit ? "Billet d avion, velo…" : "Prime, remboursement…"}
            value={ligne.libelle}
            onChange={(e) => onChange({ libelle: e.target.value })}
            aria-invalid={sansNom}
          />
        </label>
        <label className="hypothese-champ hypothese-montant">
          <span>Montant</span>
          <input inputMode="decimal" placeholder="0 €" value={ligne.montant} onChange={(e) => onChange({ montant: e.target.value })} />
        </label>
        <button type="button" className="retirer" onClick={onRetirer} aria-label="Retirer ce paiement">✕</button>
      </div>
      <div className="hypothese-ligne hypothese-quand">
        <input type="date" value={ligne.date} onChange={(e) => onChange({ date: e.target.value })} aria-label="Date" />
        <select value={ligne.repetition} onChange={(e) => onChange({ repetition: Number(e.target.value) })} aria-label="Repetition">
          {REPETITIONS.map((n) => (
            <option key={n} value={n}>{n === 1 ? "Une fois" : n + " mois"}</option>
          ))}
        </select>
        {ligne.repetition > 1 && montantNombre(ligne.montant) > 0 && (
          <span className="hypothese-total">= {euros(montantNombre(ligne.montant) * ligne.repetition)}</span>
        )}
      </div>
      {sansNom && <p className="message-erreur hypothese-alerte">Donne un nom a ce paiement pour qu il soit pris en compte.</p>}
    </li>
  );
}
