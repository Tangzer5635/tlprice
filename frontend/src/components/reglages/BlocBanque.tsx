import { Link } from "react-router-dom";
import { dateFr } from "../../lib/format";
import { useStatutBanque } from "../../hooks/useStatutBanque";
import { Carte } from "../ui";

/**
 * La connexion bancaire, une fois en place, n a plus d ecran a elle : on la
 * retrouve ici, avec le bouton pour la refaire (consentement expire,
 * changement de banque).
 */
export default function BlocBanque() {
  const { statut } = useStatutBanque();
  if (!statut) return null;
  return (
    <Carte titre="Banque">
      {statut.connectee ? (
        <p className="note">
          Connectee a <strong>{statut.nomBanque}</strong>
          {statut.validUntil && <> · consentement valable jusqu au {dateFr(statut.validUntil.slice(0, 10))}</>}
        </p>
      ) : (
        <p className="note">Aucune banque connectee.</p>
      )}
      <Link to="/banque?refaire=1" className="bouton secondaire">
        {statut.connectee ? "Reconnecter ma banque" : "Connecter ma banque"}
      </Link>
    </Carte>
  );
}
