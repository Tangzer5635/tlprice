import { FormEvent, useState } from "react";
import type { Categorie } from "../../lib/categories";
import { formatLocal, lireMontant, type Frequence } from "../../lib/format";
import type { Operation, Sens } from "../../lib/types";
import { Bouton, Champ, ChoixCompte, Message, SelecteurCategorie } from "../ui";

/** Ce que le formulaire envoie a l API (sans l id). */
export type SaisieOperation = Omit<Operation, "id">;

type Props = {
  /** Operation a modifier ; absente = creation. */
  initiale?: Operation;
  /** Valeurs de depart pour une creation (depuis l import par exemple). */
  preremplie?: Partial<SaisieOperation>;
  libelleValider?: string;
  onValider: (saisie: SaisieOperation) => Promise<void>;
  onAnnuler?: () => void;
};

/** Creation et modification d une operation recurrente : un seul formulaire. */
export default function FormulaireOperation({ initiale, preremplie, libelleValider, onValider, onAnnuler }: Props) {
  const depart = initiale ?? preremplie;
  const [libelle, setLibelle] = useState(depart?.libelle ?? "");
  const [montant, setMontant] = useState(depart?.montant != null ? String(depart.montant).replace(".", ",") : "");
  const [type, setType] = useState<Sens>(depart?.type ?? "DEBIT");
  const [frequence, setFrequence] = useState<Frequence>(depart?.frequence ?? "MENSUELLE");
  const [jourDuMois, setJourDuMois] = useState(String(depart?.jourDuMois ?? new Date().getDate()));
  const [categorie, setCategorie] = useState<Categorie>(depart?.categorie ?? "AUTRE");
  const [dateDebut, setDateDebut] = useState(depart?.dateDebut ?? formatLocal(new Date()));
  const [dateFin, setDateFin] = useState(depart?.dateFin ?? "");
  const [compteId, setCompteId] = useState<number | null>(depart?.compteId ?? null);
  const [occupe, setOccupe] = useState(false);
  const [erreur, setErreur] = useState("");

  const valider = async (e: FormEvent) => {
    e.preventDefault();
    const valeur = lireMontant(montant);
    if (!(valeur > 0)) {
      setErreur("Montant invalide.");
      return;
    }
    setOccupe(true);
    setErreur("");
    try {
      await onValider({
        libelle: libelle.trim(),
        montant: valeur,
        type,
        frequence,
        jourDuMois: frequence === "MENSUELLE" ? Number(jourDuMois) : null,
        categorie,
        dateDebut,
        dateFin: dateFin || null,
        active: initiale?.active ?? true,
        compteId,
      });
    } catch (err) {
      setErreur(err instanceof Error ? err.message : "Erreur");
    } finally {
      setOccupe(false);
    }
  };

  return (
    <form onSubmit={valider} className="formulaire-saisie">
      <Champ libelle="Libelle" large>
        <input placeholder="Loyer" value={libelle} onChange={(e) => setLibelle(e.target.value)} required />
      </Champ>
      <Champ libelle="Montant">
        <input placeholder="0,00" inputMode="decimal" value={montant} onChange={(e) => setMontant(e.target.value)} required />
      </Champ>
      <Champ libelle="Sens">
        <select value={type} onChange={(e) => setType(e.target.value as Sens)}>
          <option value="DEBIT">Debit</option>
          <option value="CREDIT">Credit</option>
        </select>
      </Champ>
      <Champ libelle="Frequence">
        <select value={frequence} onChange={(e) => setFrequence(e.target.value as Frequence)}>
          <option value="MENSUELLE">Mensuel</option>
          <option value="HEBDOMADAIRE">Hebdomadaire</option>
          <option value="ANNUELLE">Annuel</option>
        </select>
      </Champ>
      {frequence === "MENSUELLE" && (
        <Champ libelle="Jour du mois">
          <input type="number" min={1} max={31} value={jourDuMois} onChange={(e) => setJourDuMois(e.target.value)} required />
        </Champ>
      )}
      <Champ libelle="Categorie">
        <SelecteurCategorie valeur={categorie} onChange={setCategorie} />
      </Champ>
      <ChoixCompte valeur={compteId} onChange={setCompteId} />
      <Champ libelle={initiale ? "A partir du" : "Premiere echeance"}>
        <input type="date" value={dateDebut} onChange={(e) => setDateDebut(e.target.value)} required />
      </Champ>
      {initiale && (
        <Champ libelle="Jusqu au (facultatif)">
          <input type="date" value={dateFin} onChange={(e) => setDateFin(e.target.value)} />
        </Champ>
      )}
      <div className="actions-formulaire">
        <Bouton type="submit" occupe={occupe}>{libelleValider ?? (initiale ? "Enregistrer" : "Ajouter")}</Bouton>
        {onAnnuler && <Bouton variante="texte" onClick={onAnnuler}>Annuler</Bouton>}
      </div>
      <Message type="erreur">{erreur}</Message>
    </form>
  );
}
