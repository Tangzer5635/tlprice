import { useEffect, useState } from "react";
import { api } from "../../lib/client";
import type { ParametresApp } from "../../lib/types";
import { activerPush, desactiverPush, estIOS, estInstallee, pushSupporte, verifierPush } from "../../push";
import { useAction } from "../../hooks/useChargement";
import BlocAppareils from "./BlocAppareils";
import { Bouton, Carte, Message } from "../ui";
import SelecteurHeure from "./SelecteurHeure";

/**
 * Notifications sur le telephone : rappel quotidien des mouvements, et
 * notification a chaque paiement Apple Pay. Une heure par appareil.
 */
export default function BlocNotifications({ parametres, sauver }: {
  parametres: ParametresApp;
  sauver: (m: Partial<ParametresApp>) => Promise<void>;
}) {
  const [serveurPret, setServeurPret] = useState(false);
  const [abonne, setAbonne] = useState(false);
  const [message, setMessage] = useState("");
  const action = useAction();

  useEffect(() => {
    api.get("/api/push/cle-publique").then((r) => setServeurPret(!!r.disponible)).catch(() => setServeurPret(false));
    // Verifie aussi que cet appareil recoit vraiment, et le repare au besoin.
    verifierPush(parametres.pushActif)
      .then((etat) => {
        setAbonne(etat === "ok" || etat === "repare");
        if (etat === "repare") setMessage("Cet appareil ne recevait plus rien : c est repare.");
        if (etat === "a-reactiver") setMessage("Les notifications sont coupees sur cet appareil : touche Activer.");
      })
      .catch(() => setAbonne(false));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const basculer = () =>
    action.executer(async () => {
      if (abonne) {
        await desactiverPush();
        setAbonne(false);
        await sauver({ pushActif: false });
        setMessage("Notifications desactivees sur cet appareil.");
        return;
      }
      const probleme = await activerPush();
      if (probleme) throw new Error(probleme);
      setAbonne(true);
      await sauver({ pushActif: true });
      setMessage("Cet appareil recevra les notifications.");
    });

  const tester = () => action.executer(async () => setMessage((await api.post("/api/push/test")).statut));

  const iphoneNonInstalle = estIOS() && !estInstallee();

  return (
    <Carte titre="Notifications sur le telephone">
      {!serveurPret && <Message>Le serveur n a pas de cles de notification (VAPID) configurees.</Message>}
      {serveurPret && iphoneNonInstalle && (
        <div className="avertissement">
          <strong>Etape obligatoire sur iPhone.</strong> Safari ne delivre les notifications qu aux apps installees :
          bouton Partager → <em>Sur l ecran d accueil</em>, puis rouvre tlprice depuis l icone.
        </div>
      )}
      {serveurPret && !pushSupporte() && !iphoneNonInstalle && (
        <Message type="erreur">Ce navigateur ne gere pas les notifications.</Message>
      )}

      {serveurPret && (
        <>
          <div className="ligne-champ">
            <Bouton variante={abonne ? "secondaire" : "plein"} onClick={basculer} occupe={action.occupe}>
              {abonne ? "Desactiver sur cet appareil" : "Activer sur cet appareil"}
            </Bouton>
            {abonne && <Bouton variante="texte" onClick={tester} disabled={action.occupe}>Envoyer un test</Bouton>}
          </div>
          <label className="champ-inline">
            <span>Heure du rappel</span>
            <SelecteurHeure valeur={parametres.heureRecapPush} onChange={(h) => sauver({ heureRecapPush: h })} />
            <em className="note-inline">Heure de Paris, pour les appareils qui n ont pas la leur.</em>
          </label>
          <label className="ligne-interrupteur">
            <input type="checkbox" checked={parametres.pushSiVide} onChange={(e) => sauver({ pushSiVide: e.target.checked })} />
            <span>Notifier aussi les jours sans mouvement</span>
          </label>
          <BlocAppareils heureCompte={parametres.heureRecapPush} onAppareilCourantRetire={() => setAbonne(false)} />
        </>
      )}
      <Message>{message}</Message>
      <Message type="erreur">{action.erreur}</Message>
    </Carte>
  );
}
