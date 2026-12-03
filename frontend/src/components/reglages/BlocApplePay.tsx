import { useEffect, useState } from "react";
import { api } from "../../api";

type Statut = {
  active: boolean;
  apercu?: string;
  dateCreation?: string;
  derniereUtilisation?: string | null;
  /** Dernier vrai paiement recu (pas une lecture Siri). */
  dernierPaiement?: string | null;
};

const URL_PAIEMENT = `${window.location.origin}/api/raccourci/paiement`;
const URL_RESTE = `${window.location.origin}/api/raccourci/reste`;

const dateHeure = (iso?: string | null) =>
  iso
    ? new Date(iso).toLocaleString("fr-FR", { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" })
    : "jamais";

/** Champ en lecture seule avec un bouton Copier (indispensable sur iPhone). */
function Copiable({ valeur, etiquette }: { valeur: string; etiquette: string }) {
  const [copie, setCopie] = useState(false);
  const copier = async () => {
    try {
      await navigator.clipboard.writeText(valeur);
      setCopie(true);
      setTimeout(() => setCopie(false), 1500);
    } catch {
      /* presse-papiers refuse : la valeur reste selectionnable */
    }
  };
  return (
    <div className="copiable-ligne">
      <span className="etiquette">{etiquette}</span>
      <code className="copiable">{valeur}</code>
      <button className="bouton-texte" onClick={copier}>{copie ? "Copie ✓" : "Copier"}</button>
    </div>
  );
}

/**
 * Apple Pay -> tlprice. Le Raccourci iPhone declare chaque paiement sans
 * contact des qu il a lieu : la depense apparait dans le solde et le
 * calendrier trois jours avant que la banque ne l affiche, puis elle est
 * soldee automatiquement quand la banque la debite.
 */
export default function BlocApplePay() {
  const [statut, setStatut] = useState<Statut | null>(null);
  const [cle, setCle] = useState<string | null>(null);
  const [occupe, setOccupe] = useState(false);
  const [erreur, setErreur] = useState("");

  const charger = () =>
    api.get("/api/raccourci/cle").then(setStatut).catch(() => setStatut({ active: false }));

  useEffect(() => {
    charger();
  }, []);

  const generer = async () => {
    if (statut?.active && !confirm("Remplacer la cle ? Le Raccourci actuel cessera de fonctionner jusqu a ce que tu y colles la nouvelle.")) return;
    setOccupe(true);
    setErreur("");
    try {
      const r: { cle: string } = await api.post("/api/raccourci/cle");
      setCle(r.cle);
      await charger();
    } catch (e) {
      setErreur(e instanceof Error ? e.message : "Erreur");
    } finally {
      setOccupe(false);
    }
  };

  const revoquer = async () => {
    if (!confirm("Revoquer la cle ? Les paiements Apple Pay ne seront plus enregistres.")) return;
    setOccupe(true);
    try {
      await api.supprimer("/api/raccourci/cle");
      setCle(null);
      await charger();
    } finally {
      setOccupe(false);
    }
  };

  return (
    <section className="carte-parametre">
      <h2 className="titre-section">Paiements Apple Pay</h2>
      <p className="note">
        Chaque paiement Apple Pay cree aussitot une depense « pas encore debitee » :
        ton solde et le calendrier en tiennent compte sans attendre les 3 jours de
        la banque. Quand la banque la debite, tlprice la solde tout seul.
      </p>

      {erreur && <p className="message-erreur">{erreur}</p>}

      {statut?.active && !cle && (
        <p className="message-info">
          Cle active <code>{statut.apercu}…</code> · dernier paiement recu :{" "}
          {dateHeure(statut.dernierPaiement)}
        </p>
      )}

      <div className="ligne-champ">
        <button className={statut?.active ? "bouton secondaire" : "bouton"} onClick={generer} disabled={occupe}>
          {statut?.active ? "Generer une nouvelle cle" : "Generer ma cle"}
        </button>
        {statut?.active && (
          <button className="bouton-texte danger" onClick={revoquer} disabled={occupe}>
            Revoquer
          </button>
        )}
      </div>

      {cle && (
        <div className="avertissement">
          <strong>Ta cle, visible une seule fois.</strong> Colle-la dans le
          Raccourci (etape 4), puis quitte cette page : elle ne sera plus affichee.
          <Copiable etiquette="Valeur de l en-tete" valeur={`Bearer ${cle}`} />
        </div>
      )}

      <details className="guide-raccourci" open={!!cle}>
        <summary>Installer le Raccourci sur l iPhone (2 minutes)</summary>
        <ol>
          <li>
            Ouvre l app <strong>Raccourcis</strong> → onglet <strong>Automatisation</strong> → <strong>+</strong>.
          </li>
          <li>
            Choisis <strong>Transaction</strong>. Selectionne ta ou tes cartes, laisse
            toutes les categories, puis choisis <strong>Executer immediatement</strong> et
            desactive « Avertir lors de l execution ». <strong>Suivant</strong> →{" "}
            <strong>Nouveau raccourci vide</strong>.
          </li>
          <li>
            Ajoute l action <strong>Obtenir le contenu de l URL</strong> et colle l adresse :
            <Copiable etiquette="URL" valeur={URL_PAIEMENT} />
          </li>
          <li>
            Touche la fleche de l action : <strong>Methode</strong> = <code>POST</code>.
            Dans <strong>En-tetes</strong>, ajoute la cle <code>Authorization</code> avec
            comme valeur <code>Bearer tlp_…</code> (bouton « Generer ma cle » ci-dessus).
          </li>
          <li>
            <strong>Corps de la requete</strong> = <code>JSON</code>, ajoute trois champs
            de type Texte :
            <ul>
              <li><code>montant</code> → touche le champ, choisis la variable <em>Entree du raccourci</em>, puis la propriete <strong>Montant</strong></li>
              <li><code>marchand</code> → <em>Entree du raccourci</em>, propriete <strong>Commercant</strong></li>
              <li><code>carte</code> → <em>Entree du raccourci</em>, propriete <strong>Carte ou pass</strong> :
                la depense va sur le compte de cette carte (mots a regler dans Reglages → Comptes)</li>
            </ul>
          </li>
          <li>
            Fais un petit achat Apple Pay : la depense apparait dans <strong>Transactions</strong> avec
            le badge <em>Apple Pay</em>.
          </li>
        </ol>
        <p className="note">
          Un achat n arrive pas ? Regarde « dernier paiement recu » ci-dessus. S il n a pas
          bouge, l iPhone n a rien envoye : dans l automatisation, verifie que <strong>toutes
          tes cartes</strong> sont cochees (Revolut comprise) et qu elle est sur
          {" "}<strong>Executer immediatement</strong>. Un achat en ligne ou dans une app peut
          ne pas la declencher.
        </p>
        <p className="note">
          La cle sert a declarer des depenses et a lire ce qu il te reste (Siri, widget),
          rien d autre. En cas de perte du telephone, clique sur Revoquer.
        </p>
      </details>

      <details className="guide-raccourci">
        <summary>« Dis Siri, combien il me reste ? » et widget</summary>
        <ol>
          <li>
            Dans <strong>Raccourcis</strong>, cree un nouveau raccourci nomme
            <strong> Combien il me reste</strong> (c est la phrase a dire a Siri).
          </li>
          <li>
            Action <strong>Obtenir le contenu de l URL</strong> avec l adresse :
            <Copiable etiquette="URL" valeur={URL_RESTE} />
            Methode <code>GET</code>, en-tete <code>Authorization</code> = <code>Bearer tlp_…</code> (la meme cle).
          </li>
          <li>
            Action <strong>Obtenir la valeur du dictionnaire</strong> : cle <code>message</code>.
          </li>
          <li>
            Action <strong>Afficher le resultat</strong> : Siri le lit a voix haute.
          </li>
          <li>
            Widget : appui long sur l ecran d accueil → <strong>+</strong> → Raccourcis, et
            choisis ce raccourci. Un toucher affiche ce qu il te reste.
          </li>
        </ol>
        <p className="note">
          Le dictionnaire contient aussi <code>aujourdhui</code>, <code>finDeMois</code> et
          <code> comptes</code> (le detail par compte) pour un widget plus pousse.
        </p>
      </details>
    </section>
  );
}
