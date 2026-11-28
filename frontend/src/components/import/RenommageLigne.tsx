import { useState } from "react";
import type { Categorie } from "../../lib/categories";
import { Bouton, SelecteurCategorie } from "../ui";

/**
 * Renommage d une ligne bancaire : cree (ou met a jour) la regle appliquee
 * a toutes les lignes semblables, maintenant et aux prochains imports.
 */
export default function RenommageLigne({ libelle, categorie, peutOublier, onEnregistrer, onOublier, onAnnuler }: {
  libelle: string;
  categorie: Categorie;
  /** Une regle existe deja : on peut l oublier. */
  peutOublier: boolean;
  onEnregistrer: (libelle: string, categorie: Categorie) => void;
  onOublier: () => void;
  onAnnuler: () => void;
}) {
  const [nom, setNom] = useState(libelle);
  const [cat, setCat] = useState<Categorie>(categorie);
  const enregistrer = () => nom.trim() && onEnregistrer(nom.trim(), cat);

  return (
    <span className="edition-inline">
      <input
        value={nom}
        onChange={(e) => setNom(e.target.value)}
        onKeyDown={(e) => {
          if (e.key === "Enter") enregistrer();
          if (e.key === "Escape") onAnnuler();
        }}
        aria-label="Nouveau nom"
        autoFocus
      />
      <SelecteurCategorie valeur={cat} onChange={setCat} />
      <Bouton variante="texte" onClick={enregistrer}>Enregistrer</Bouton>
      {peutOublier && <Bouton variante="danger" onClick={onOublier}>Oublier la regle</Bouton>}
      <Bouton variante="texte" onClick={onAnnuler} aria-label="Annuler">x</Bouton>
    </span>
  );
}
