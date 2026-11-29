import { useComptes } from "../../hooks/useComptes";
import Champ from "./Champ";

/** Liste deroulante du compte, dans les formulaires. Absente avec un seul compte. */
export default function ChoixCompte({ valeur, onChange, libelle = "Compte" }: {
  valeur: number | null;
  onChange: (id: number) => void;
  libelle?: string;
}) {
  const { comptes, actifs, principal } = useComptes();
  const choix = comptes.filter((c) => c.actif || c.id === valeur);
  if (actifs.length < 2) return null;
  return (
    <Champ libelle={libelle}>
      <select value={valeur ?? principal?.id ?? ""} onChange={(e) => onChange(Number(e.target.value))}>
        {choix.map((c) => <option key={c.id} value={c.id}>{c.nom}</option>)}
      </select>
    </Champ>
  );
}
