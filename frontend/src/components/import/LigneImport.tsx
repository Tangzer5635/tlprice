import type { Categorie } from "../../lib/categories";
import type { TransactionBancaire } from "../../lib/types";
import { Badge, Bouton, Montant } from "../ui";
import RenommageLigne from "./RenommageLigne";

type Props = {
  ligne: TransactionBancaire;
  /** Nom du compte, quand plusieurs comptes sont melanges. */
  nomCompte?: string;
  enRenommage: boolean;
  occupe: boolean;
  onRenommer: () => void;
  onEnregistrerNom: (libelle: string, categorie: Categorie) => void;
  onOublierRegle: () => void;
  onAnnulerRenommage: () => void;
  onAbonnement: () => void;
  onRecurrent: () => void;
  onPonctuel: () => void;
  onIgnorer: () => void;
};

/** Une transaction bancaire de l import et ce qu on peut en faire. */
export default function LigneImport(p: Props) {
  const l = p.ligne;
  const nomAffiche = l.libelleAuto ?? l.libelle;

  return (
    <li className={"ligne-import" + (l.ignoree ? " inactive" : "")}>
      {p.enRenommage ? (
        <RenommageLigne
          libelle={nomAffiche}
          categorie={l.categorieAuto ?? "AUTRE"}
          peutOublier={l.regleId != null}
          onEnregistrer={p.onEnregistrerNom}
          onOublier={p.onOublierRegle}
          onAnnuler={p.onAnnulerRenommage}
        />
      ) : (
        <span className="mouvement-libelle libelle-cliquable" title={l.libelle + " (toucher pour renommer)"} onClick={p.onRenommer}>
          {nomAffiche}
          {p.nomCompte && <span className="detail-frequence"> · {p.nomCompte}</span>}
          {l.libelleAuto && <Badge variante="auto">auto</Badge>}
          {l.nomAbonnement && !l.dejaImporte && (
            <Badge variante="abonnement" titre={"Ressemble a un abonnement : " + l.nomAbonnement}>abonnement ?</Badge>
          )}
          {l.virementInterne ? <Badge variante="deja">virement entre tes comptes</Badge>
            : l.dejaImporte && <Badge variante="deja">deja dans tlprice</Badge>}
        </span>
      )}
      <Montant valeur={l.montant} type={l.type} />
      <span className="actions-import">
        <Bouton
          petit
          variante={l.nomAbonnement ? "accent" : "secondaire"}
          onClick={p.onAbonnement}
          occupe={p.occupe}
          disabled={l.dejaImporte}
          title="Abonnement mensuel, le meme jour chaque mois"
        >
          + Abonnement
        </Bouton>
        <Bouton petit onClick={p.onRecurrent} disabled={l.dejaImporte}>Recurrent</Bouton>
        <Bouton petit variante="secondaire" onClick={p.onPonctuel} disabled={l.dejaImporte}>Ponctuel</Bouton>
        <Bouton variante="texte" onClick={p.onIgnorer}>{l.ignoree ? "Reafficher" : "Ignorer"}</Bouton>
      </span>
    </li>
  );
}
