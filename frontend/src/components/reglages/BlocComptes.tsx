import { FormEvent, useState } from "react";
import { api } from "../../lib/client";
import { dateFr, euros, lireMontant } from "../../lib/format";
import type { Compte, TypeCompte } from "../../lib/types";
import { useAction } from "../../hooks/useChargement";
import { useComptes } from "../../hooks/useComptes";
import FeuilleBasse from "../FeuilleBasse";
import { Badge, Bouton, Carte, Champ, Message } from "../ui";

const TYPES: [TypeCompte, string][] = [["COURANT", "Compte courant"], ["EPARGNE", "Epargne"], ["AUTRE", "Autre"]];
const libelleType = (t: TypeCompte) => TYPES.find(([v]) => v === t)?.[1] ?? t;

/** Les comptes : renommer, masquer, compte principal, carte Apple Pay, comptes manuels. */
export default function BlocComptes() {
  const { comptes, recharger, erreur } = useComptes();
  const action = useAction();
  const [enEdition, setEnEdition] = useState<Compte | null>(null);
  const [ajout, setAjout] = useState(false);

  const modifier = (c: Compte, corps: Record<string, unknown>) =>
    action.executer(async () => {
      await api.put("/api/comptes/" + c.id, corps);
      await recharger();
    });

  const supprimer = (c: Compte) =>
    action.executer(async () => {
      if (!window.confirm("Supprimer « " + c.nom + " » ? Ses operations passeront sur le compte principal.")) return;
      await api.supprimer("/api/comptes/" + c.id);
      setEnEdition(null);
      await recharger();
    });

  return (
    <Carte
      titre="Comptes"
      description="Chaque banque connectee ajoute ses comptes ici. Un livret que ta banque ne partage pas ? Ajoute-le a la main."
    >
      <ul className="liste-comptes">
        {comptes.map((c) => (
          <li key={c.id} className={"ligne-compte" + (c.actif ? "" : " inactive")}>
            <span className="mouvement-libelle">
              {c.nom}
              {c.principal && <Badge variante="auto">principal</Badge>}
              {c.manuel && <Badge>manuel</Badge>}
              {!c.actif && <Badge variante="deja">masque</Badge>}
              <span className="detail-frequence">
                {" "}· {libelleType(c.type)}
                {c.banque && <> · {c.banque}</>}
                {c.ibanMasque && <> · {c.ibanMasque}</>}
              </span>
            </span>
            <span className="montant">{euros(c.solde)}</span>
            <Bouton variante="texte" onClick={() => setEnEdition(c)}>Modifier</Bouton>
          </li>
        ))}
      </ul>
      <Bouton variante="secondaire" onClick={() => setAjout(true)}>Ajouter un compte manuel</Bouton>
      <Message type="erreur">{erreur || action.erreur}</Message>

      {enEdition && (
        <FeuilleBasse titre={"« " + enEdition.nom + " »"} onFermer={() => setEnEdition(null)}>
          <EditionCompte
            compte={enEdition}
            occupe={action.occupe}
            onEnregistrer={async (corps) => {
              await modifier(enEdition, corps);
              setEnEdition(null);
            }}
            onSupprimer={() => supprimer(enEdition)}
          />
        </FeuilleBasse>
      )}
      {ajout && (
        <FeuilleBasse titre="Nouveau compte manuel" onFermer={() => setAjout(false)}>
          <NouveauCompte
            onCreer={async (corps) => {
              await api.post("/api/comptes", corps);
              setAjout(false);
              await recharger();
            }}
          />
        </FeuilleBasse>
      )}
    </Carte>
  );
}

function EditionCompte({ compte, occupe, onEnregistrer, onSupprimer }: {
  compte: Compte;
  occupe: boolean;
  onEnregistrer: (corps: Record<string, unknown>) => Promise<void>;
  onSupprimer: () => void;
}) {
  const [nom, setNom] = useState(compte.nom);
  const [type, setType] = useState<TypeCompte>(compte.type);
  const [motsCarte, setMotsCarte] = useState(compte.motsCarte ?? "");
  const [actif, setActif] = useState(compte.actif);
  const [principal, setPrincipal] = useState(compte.principal);
  const [solde, setSolde] = useState(String(compte.solde).replace(".", ","));
  const [erreur, setErreur] = useState("");

  const valider = async (e: FormEvent) => {
    e.preventDefault();
    const corps: Record<string, unknown> = { nom: nom.trim(), type, motsCarte: motsCarte.trim(), actif };
    if (principal && !compte.principal) corps.principal = true;
    if (compte.manuel) {
      const valeur = lireMontant(solde);
      if (Number.isNaN(valeur)) return setErreur("Solde invalide.");
      if (valeur !== compte.solde) corps.solde = valeur;
    }
    if (compte.principal && !actif) return setErreur("Le compte principal ne peut pas etre masque.");
    setErreur("");
    await onEnregistrer(corps);
  };

  return (
    <form onSubmit={valider} className="formulaire-saisie">
      <Champ libelle="Nom" large>
        <input value={nom} onChange={(e) => setNom(e.target.value)} required />
      </Champ>
      <Champ libelle="Type">
        <select value={type} onChange={(e) => setType(e.target.value as TypeCompte)}>
          {TYPES.map(([v, l]) => <option key={v} value={v}>{l}</option>)}
        </select>
      </Champ>
      {compte.manuel && (
        <Champ libelle="Solde actuel">
          <input inputMode="decimal" value={solde} onChange={(e) => setSolde(e.target.value)} required />
        </Champ>
      )}
      <Champ libelle="Carte Apple Pay (mots du nom de la carte)" large>
        <input placeholder="revolut, metal" value={motsCarte} onChange={(e) => setMotsCarte(e.target.value)} />
      </Champ>
      <label className="case">
        <input type="checkbox" checked={actif} onChange={(e) => setActif(e.target.checked)} />
        Afficher ce compte (selecteur et vue Tous)
      </label>
      {!compte.principal && (
        <label className="case">
          <input type="checkbox" checked={principal} onChange={(e) => setPrincipal(e.target.checked)} />
          Compte principal (recaps, depenses sans compte)
        </label>
      )}
      {!compte.manuel && compte.dateMaj && (
        <p className="note">Solde lu a la banque le {dateFr(compte.dateMaj.slice(0, 10))}.</p>
      )}
      <div className="actions-formulaire">
        <Bouton type="submit" occupe={occupe}>Enregistrer</Bouton>
        {compte.manuel && !compte.principal && (
          <Bouton variante="danger" onClick={onSupprimer}>Supprimer</Bouton>
        )}
      </div>
      <Message type="erreur">{erreur}</Message>
    </form>
  );
}

function NouveauCompte({ onCreer }: { onCreer: (corps: Record<string, unknown>) => Promise<void> }) {
  const [nom, setNom] = useState("");
  const [type, setType] = useState<TypeCompte>("EPARGNE");
  const [solde, setSolde] = useState("");
  const action = useAction();

  const valider = (e: FormEvent) => {
    e.preventDefault();
    const valeur = lireMontant(solde || "0");
    if (Number.isNaN(valeur)) return action.setErreur("Solde invalide.");
    action.executer(() => onCreer({ nom: nom.trim(), type, solde: valeur }));
  };

  return (
    <form onSubmit={valider} className="formulaire-saisie">
      <Champ libelle="Nom" large>
        <input placeholder="Livret A" value={nom} onChange={(e) => setNom(e.target.value)} required />
      </Champ>
      <Champ libelle="Type">
        <select value={type} onChange={(e) => setType(e.target.value as TypeCompte)}>
          {TYPES.map(([v, l]) => <option key={v} value={v}>{l}</option>)}
        </select>
      </Champ>
      <Champ libelle="Solde actuel">
        <input placeholder="0,00" inputMode="decimal" value={solde} onChange={(e) => setSolde(e.target.value)} />
      </Champ>
      <div className="actions-formulaire">
        <Bouton type="submit" occupe={action.occupe}>Ajouter</Bouton>
      </div>
      <Message type="erreur">{action.erreur}</Message>
    </form>
  );
}
