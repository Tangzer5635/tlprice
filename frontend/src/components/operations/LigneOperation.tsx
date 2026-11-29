import { libelleCategorie } from "../../lib/categories";
import type { Operation } from "../../lib/types";
import { Badge, Bouton, Montant } from "../ui";

const rythme = (op: Operation) =>
  op.frequence === "MENSUELLE" ? "le " + op.jourDuMois + " du mois"
    : op.frequence === "HEBDOMADAIRE" ? "chaque semaine" : "chaque annee";

/** Une operation recurrente dans la liste, avec ses actions. */
export default function LigneOperation({ operation, nomCompte, onModifier, onBasculer, onSupprimer }: {
  operation: Operation;
  /** Renseigne quand il y a plusieurs comptes. */
  nomCompte?: string;
  onModifier: () => void;
  onBasculer: () => void;
  onSupprimer: () => void;
}) {
  return (
    <li className={"carte-ligne" + (operation.active ? "" : " inactive")}>
      <span className="mouvement-libelle">
        {operation.libelle}
        {operation.virementPartenaireId && <Badge variante="auto">virement</Badge>}
      </span>
      <span className="detail-frequence">
        {rythme(operation)} · {libelleCategorie(operation.categorie)}
        {nomCompte && <> · {nomCompte}</>}
      </span>
      <Montant valeur={operation.montant} type={operation.type} />
      <span className="actions-ligne">
        <Bouton variante="texte" onClick={onModifier}>Modifier</Bouton>
        <Bouton variante="texte" onClick={onBasculer}>{operation.active ? "Suspendre" : "Reactiver"}</Bouton>
        <Bouton variante="danger" onClick={onSupprimer}>Supprimer</Bouton>
      </span>
    </li>
  );
}
