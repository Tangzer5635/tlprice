import { GROUPES_CATEGORIES, LIBELLES_CATEGORIES, type Categorie } from "../../lib/categories";

/** Liste deroulante des categories, rangees par groupes. */
export default function SelecteurCategorie({ valeur, onChange, id }: {
  valeur: Categorie;
  onChange: (c: Categorie) => void;
  id?: string;
}) {
  return (
    <select id={id} value={valeur} onChange={(e) => onChange(e.target.value as Categorie)}>
      {GROUPES_CATEGORIES.map((g) => (
        <optgroup key={g.titre} label={g.titre}>
          {g.categories.map((c) => (
            <option key={c} value={c}>{LIBELLES_CATEGORIES[c]}</option>
          ))}
        </optgroup>
      ))}
    </select>
  );
}
