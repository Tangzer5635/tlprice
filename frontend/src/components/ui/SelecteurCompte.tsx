import type { Compte } from "../../lib/types";
import type { Selection } from "../../hooks/useComptes";
import Puces from "./Puces";

/** Le compte affiche, en pastilles. Rien a choisir avec un seul compte. */
export default function SelecteurCompte({ comptes, valeur, onChange }: {
  comptes: Compte[];
  valeur: Selection | null;
  onChange: (s: Selection) => void;
}) {
  if (comptes.length < 2 || valeur === null) return null;
  return (
    <div className="selecteur-compte">
      <Puces<Selection>
        etiquette="Compte"
        valeur={valeur}
        onChange={onChange}
        options={[
          ...comptes.map((c) => ({ valeur: c.id as Selection, libelle: c.nom })),
          { valeur: "tous" as Selection, libelle: "Tous" },
        ]}
      />
    </div>
  );
}
