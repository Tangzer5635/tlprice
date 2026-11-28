/** Choix d une heure pleine (00:00 a 23:00). */
export default function SelecteurHeure({ valeur, onChange, disabled, id }: {
  valeur: number;
  onChange: (h: number) => void;
  disabled?: boolean;
  id?: string;
}) {
  return (
    <select id={id} value={valeur} onChange={(e) => onChange(Number(e.target.value))} disabled={disabled}>
      {Array.from({ length: 24 }, (_, h) => (
        <option key={h} value={h}>{String(h).padStart(2, "0")}:00</option>
      ))}
    </select>
  );
}
