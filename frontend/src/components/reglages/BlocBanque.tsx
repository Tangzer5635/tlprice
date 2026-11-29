import { Link } from "react-router-dom";
import { api } from "../../lib/client";
import { dateFr } from "../../lib/format";
import type { ConnexionBanque } from "../../lib/types";
import { useAction } from "../../hooks/useChargement";
import { useStatutBanque } from "../../hooks/useStatutBanque";
import { Bouton, Carte, Message } from "../ui";

/**
 * Les banques connectees (une connexion par banque, chacune avec ses comptes),
 * leur consentement, et de quoi en ajouter une, la renouveler ou la retirer.
 */
export default function BlocBanque() {
  const { statut, recharger } = useStatutBanque();
  const action = useAction();
  if (!statut) return null;
  const connexions = statut.connexions ?? [];

  const reconnecter = (c: ConnexionBanque) =>
    action.executer(async () => {
      await api.post("/api/banque/choisir", { nom: c.nomBanque, pays: c.paysBanque });
      const { url } = await api.get("/api/banque/connexion");
      window.location.href = url;
    });

  const retirer = (c: ConnexionBanque) =>
    action.executer(async () => {
      if (!window.confirm("Retirer " + c.nomBanque + " ? Ses comptes restent, en comptes manuels (solde fige).")) return;
      await api.supprimer("/api/banque/connexions/" + c.id);
      await recharger();
    });

  return (
    <Carte titre="Banques">
      {connexions.length === 0 && <p className="note">Aucune banque connectee.</p>}
      <ul className="liste-comptes">
        {connexions.map((c) => (
          <li key={c.id} className={"ligne-compte" + (c.valide ? "" : " inactive")}>
            <span className="mouvement-libelle">
              {c.nomBanque}
              <span className="detail-frequence">
                {" "}· {c.comptes} compte{c.comptes > 1 ? "s" : ""}
                {c.valide && c.validUntil
                  ? <> · valable jusqu au {dateFr(c.validUntil.slice(0, 10))}</>
                  : <> · consentement expire</>}
              </span>
            </span>
            <span className="actions-ligne">
              <Bouton variante={c.valide ? "texte" : "plein"} petit={!c.valide} onClick={() => reconnecter(c)} occupe={action.occupe}>
                {c.valide ? "Renouveler" : "Reconnecter"}
              </Bouton>
              <Bouton variante="danger" onClick={() => retirer(c)}>Retirer</Bouton>
            </span>
          </li>
        ))}
      </ul>
      <Message type="erreur">{action.erreur}</Message>
      <Link to={connexions.length ? "/banque?ajout=1" : "/banque?refaire=1"} className="bouton secondaire">
        {connexions.length ? "Ajouter une banque" : "Connecter ma banque"}
      </Link>
      {connexions.length > 0 && (
        <p className="note">
          Un compte n apparait pas (Revolut, livret…) ? Lie-le d abord dans le Control Panel
          Enable Banking, puis renouvelle la banque concernee.
        </p>
      )}
    </Carte>
  );
}
