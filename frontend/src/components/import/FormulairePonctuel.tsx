import { FormEvent, useState } from "react";
import type { Categorie } from "../../lib/categories";
import { lireMontant } from "../../lib/format";
import type { Sens } from "../../lib/types";
import { Bouton, Champ, ChoixCompte, Message, SelecteurCategorie } from "../ui";
import { useComptes } from "../../hooks/useComptes";

export type SaisiePonctuelle = {
  libelle: string;
  montant: number;
  type: Sens;
  categorie: Categorie;
  dateOperation: string;
  compteId: number | null;
  /** Virement vers un compte manuel (livret) : son solde augmente d autant. */
  versCompteManuel?: number;
};

/** Une depense ou rentree ponctuelle, creee depuis une ligne bancaire. */
export default function FormulairePonctuel({ initiale, onValider }: {
  initiale: SaisiePonctuelle;
  onValider: (s: SaisiePonctuelle) => Promise<void>;
}) {
  const [libelle, setLibelle] = useState(initiale.libelle);
  const [montant, setMontant] = useState(String(initiale.montant).replace(".", ","));
  const [type, setType] = useState<Sens>(initiale.type);
  const [categorie, setCategorie] = useState<Categorie>(initiale.categorie);
  const [date, setDate] = useState(initiale.dateOperation);
  const [compteId, setCompteId] = useState<number | null>(initiale.compteId);
  const { actifs } = useComptes();
  const manuels = actifs.filter((c) => c.manuel && c.id !== compteId);
  const [vers, setVers] = useState("");
  const [occupe, setOccupe] = useState(false);
  const [erreur, setErreur] = useState("");

  const valider = async (e: FormEvent) => {
    e.preventDefault();
    const valeur = lireMontant(montant);
    if (!(valeur > 0)) return setErreur("Montant invalide.");
    setOccupe(true);
    setErreur("");
    try {
      await onValider({ libelle: libelle.trim(), montant: valeur, type, categorie, dateOperation: date, compteId,
        ...(type === "DEBIT" && vers ? { versCompteManuel: Number(vers) } : {}) });
    } catch (err) {
      setErreur(err instanceof Error ? err.message : "Erreur");
    } finally {
      setOccupe(false);
    }
  };

  return (
    <form onSubmit={valider} className="formulaire-saisie">
      <Champ libelle="Libelle" large>
        <input value={libelle} onChange={(e) => setLibelle(e.target.value)} required />
      </Champ>
      <Champ libelle="Montant">
        <input inputMode="decimal" value={montant} onChange={(e) => setMontant(e.target.value)} required />
      </Champ>
      <Champ libelle="Sens">
        <select value={type} onChange={(e) => setType(e.target.value as Sens)}>
          <option value="DEBIT">Debit</option>
          <option value="CREDIT">Credit</option>
        </select>
      </Champ>
      <Champ libelle="Categorie">
        <SelecteurCategorie valeur={categorie} onChange={setCategorie} />
      </Champ>
      <Champ libelle="Date">
        <input type="date" value={date} onChange={(e) => setDate(e.target.value)} required />
      </Champ>
      <ChoixCompte valeur={compteId} onChange={setCompteId} />
      {type === "DEBIT" && manuels.length > 0 && (
        <Champ libelle="Virement vers mon compte">
          <select value={vers} onChange={(e) => setVers(e.target.value)}>
            <option value="">Non, c est une depense</option>
            {manuels.map((c) => <option key={c.id} value={c.id}>{c.nom} (son solde augmente)</option>)}
          </select>
        </Champ>
      )}
      <div className="actions-formulaire">
        <Bouton type="submit" occupe={occupe}>Creer</Bouton>
      </div>
      <Message type="erreur">{erreur}</Message>
    </form>
  );
}
