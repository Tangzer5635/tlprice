import { useParametres } from "../hooks/useParametres";
import BlocApplePay from "../components/reglages/BlocApplePay";
import BlocMotDePasse from "../components/reglages/BlocMotDePasse";
import BlocApparence from "../components/reglages/BlocApparence";
import BlocBanque from "../components/reglages/BlocBanque";
import BlocComptes from "../components/reglages/BlocComptes";
import BlocNotifications from "../components/reglages/BlocNotifications";
import BlocRecapEmail from "../components/reglages/BlocRecapEmail";
import { Chargement, EnTetePage, Message } from "../components/ui";

/** Reglages : apparence, banque, notifications, recap e-mail, Apple Pay, mot de passe. */
export default function Parametres() {
  const { parametres, erreur, sauver } = useParametres();

  return (
    <div>
      <EnTetePage titre="Reglages" />
      <Message type="erreur">{erreur}</Message>

      <BlocApparence />
      <BlocComptes />
      <BlocBanque />
      {parametres ? (
        <>
          <BlocNotifications parametres={parametres} sauver={sauver} />
          <BlocRecapEmail parametres={parametres} sauver={sauver} />
        </>
      ) : (
        !erreur && <Chargement />
      )}
      <BlocApplePay />
      <BlocMotDePasse />
    </div>
  );
}
