import { useEffect, useState } from "react";
import { Link, Navigate, Route, Routes, useLocation } from "react-router-dom";
import {
  api,
  euros,
  formatLocal,
  viderDonneesLocales,
  EVT_EN_LIGNE,
  EVT_HORS_LIGNE,
  EVT_SESSION_EXPIREE,
} from "./api";
import { abonnementActuel, activerPush, verifierPush, type EtatPush } from "./push";
import { useStatutBanque } from "./hooks/useStatutBanque";
import Connexion from "./pages/Connexion";
import Tableau from "./pages/Tableau";
import Calendrier from "./pages/Calendrier";
import Operations from "./pages/Operations";
import Import from "./pages/Import";
import Banque from "./pages/Banque";
import CallbackBanque from "./pages/CallbackBanque";
import Parametres from "./pages/Parametres";
import Scenarios from "./pages/Scenarios";

/**
 * A l ouverture (une fois par jour max), notification navigateur avec les
 * mouvements du jour. Pas de spam : la date est memorisee en localStorage.
 */
async function notifierAujourdhui() {
  if (typeof Notification === "undefined") return;
  if (Notification.permission !== "granted") return;
  // Si l appareil est abonne au push, le serveur s en charge deja :
  // pas la peine d en remettre une couche a l ouverture.
  if (await abonnementActuel()) return;
  const cle = "tlprice-notif-jour";
  const aujourdhui = formatLocal(new Date());
  if (localStorage.getItem(cle) === aujourdhui) return;
  try {
    const projection = await api.get("/api/solde/projete?date=" + aujourdhui);
    const jour = projection.mouvements.filter((m: any) => m.date === aujourdhui);
    if (jour.length === 0) return;
    let debits = 0, credits = 0;
    for (const m of jour) {
      if (m.type === "DEBIT") debits += Number(m.montant);
      else credits += Number(m.montant);
    }
    const parts: string[] = [];
    if (debits > 0) parts.push(jour.filter((m: any) => m.type === "DEBIT").length + " prelevement(s) pour " + euros(debits));
    if (credits > 0) parts.push(jour.filter((m: any) => m.type === "CREDIT").length + " credit(s) pour " + euros(credits));
    new Notification("tlprice · aujourd hui", {
      body: parts.join(" · "),
      icon: "/icone-192.png",
    });
    localStorage.setItem(cle, aujourdhui);
  } catch {
    /* silencieux */
  }
}

/** "du 8 nov., 14:02" si la date du cache est connue, sinon "non actualisees". */
function dateDonnees(entete: string): string {
  const d = new Date(entete);
  if (!entete || isNaN(d.getTime())) return "non actualisees";
  return (
    "du " +
    d.toLocaleString("fr-FR", { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" })
  );
}

const Icone = ({ d }: { d: string }) => (
  <svg
    className="nav-icone"
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    strokeWidth="1.8"
    strokeLinecap="round"
    strokeLinejoin="round"
    aria-hidden="true"
  >
    <path d={d} />
  </svg>
);

/**
 * Six destinations. `principal` marque celles de la barre du bas sur mobile
 * (quatre au plus, pour des cibles assez larges au pouce) ; les autres sont
 * dans la feuille « Plus ». Solde est au centre : c est l ecran le plus
 * ouvert, et le centre le plus facile a atteindre a une main.
 */
type Onglet = { chemin: string; libelle: string; principal: boolean; centre?: boolean; icone: string };

const ONGLETS: Onglet[] = [
  { chemin: "/calendrier", libelle: "Calendrier", principal: true, icone: "M4 6h16v14H4zM4 10h16M8 3v4M16 3v4" },
  { chemin: "/operations", libelle: "Recurrent", principal: true, icone: "M4 10a8 8 0 0113-5m3 9a8 8 0 01-13 5M4 5v5h5m11 9v-5h-5" },
  { chemin: "/", libelle: "Solde", principal: true, centre: true, icone: "M3 17l5-6 4 4 6-8 3 3" },
  { chemin: "/import", libelle: "Import", principal: true, icone: "M12 4v11m0 0l-4-4m4 4l4-4M5 19h14" },
  { chemin: "/scenarios", libelle: "Scenarios", principal: false, icone: "M4 18l5-7 4 3 6-9" },
  { chemin: "/parametres", libelle: "Reglages", principal: false, icone: "M12 9a3 3 0 100 6 3 3 0 000-6M4 12h2m12 0h2M12 4v2m0 12v2M6.3 6.3l1.4 1.4m8.6 8.6l1.4 1.4M17.7 6.3l-1.4 1.4M7.7 16.3l-1.4 1.4" },
];

/** N apparait que tant que la banque n est pas connectee. */
const ONGLET_BANQUE: Onglet = {
  chemin: "/banque", libelle: "Banque", principal: false,
  icone: "M3 10l9-6 9 6M5 10v9m14-9v9M3 19h18M9 10v9m6-9v9",
};


export default function App() {
  const [email, setEmail] = useState<string | null>(null);
  const [chargement, setChargement] = useState(true);
  const [feuille, setFeuille] = useState(false);
  /** null = en ligne ; sinon date (en-tete HTTP) des donnees affichees, ou "". */
  const [horsLigne, setHorsLigne] = useState<string | null>(null);
  const [miseAJour, setMiseAJour] = useState(false);
  const [etatPush, setEtatPush] = useState<EtatPush>("inactif");
  const location = useLocation();
  const { statut: statutBanque } = useStatutBanque(!!email, location.pathname);

  // Session expiree, serveur injoignable, retour en ligne.
  useEffect(() => {
    const expiree = () => {
      viderDonneesLocales();
      setEmail(null);
    };
    const coupe = (e: Event) => setHorsLigne(((e as CustomEvent).detail as string) || "");
    const retour = () => setHorsLigne(null);
    window.addEventListener(EVT_SESSION_EXPIREE, expiree);
    window.addEventListener(EVT_HORS_LIGNE, coupe);
    window.addEventListener(EVT_EN_LIGNE, retour);
    return () => {
      window.removeEventListener(EVT_SESSION_EXPIREE, expiree);
      window.removeEventListener(EVT_HORS_LIGNE, coupe);
      window.removeEventListener(EVT_EN_LIGNE, retour);
    };
  }, []);

  // Nouvelle version deployee : le nouveau service worker a pris la main,
  // mais la page tourne encore avec l ancien code. On le dit, sans forcer.
  useEffect(() => {
    if (!("serviceWorker" in navigator)) return;
    const avaitUnControleur = !!navigator.serviceWorker.controller;
    const changement = () => {
      if (avaitUnControleur) setMiseAJour(true);
    };
    navigator.serviceWorker.addEventListener("controllerchange", changement);
    // Une PWA iOS peut rester des jours en memoire : on verifie au retour
    // au premier plan s il y a une nouvelle version.
    const visible = () => {
      if (document.visibilityState === "visible") {
        navigator.serviceWorker.getRegistration().then((r) => r?.update()).catch(() => {});
      }
    };
    document.addEventListener("visibilitychange", visible);
    return () => {
      navigator.serviceWorker.removeEventListener("controllerchange", changement);
      document.removeEventListener("visibilitychange", visible);
    };
  }, []);

  useEffect(() => {
    api
      .get("/api/auth/moi")
      .then((moi) => setEmail(moi.email))
      .catch(() => setEmail(null))
      .finally(() => setChargement(false));
  }, []);

  useEffect(() => {
    if (email) notifierAujourdhui();
  }, [email]);

  // Notifications : verifiees a chaque ouverture et a chaque retour au
  // premier plan (au plus toutes les 10 min). Un abonnement mort est refait
  // sans rien demander ; s il faut un toucher, un bandeau le propose.
  useEffect(() => {
    if (!email) return;
    let derniere = 0;
    const verifier = async () => {
      if (document.visibilityState !== "visible" || Date.now() - derniere < 600_000) return;
      derniere = Date.now();
      try {
        const parametres = await api.get("/api/parametres");
        setEtatPush(await verifierPush(!!parametres.pushActif));
      } catch {
        /* hors ligne : on reessaiera au prochain retour */
        derniere = 0;
      }
    };
    verifier();
    document.addEventListener("visibilitychange", verifier);
    return () => document.removeEventListener("visibilitychange", verifier);
  }, [email]);

  const reactiverPush = async () => {
    const probleme = await activerPush(true).catch((e) => (e instanceof Error ? e.message : "Erreur"));
    if (probleme) alert(probleme);
    else setEtatPush("ok");
  };

  // Fermer la feuille au changement de page, et empecher le fond de defiler
  // pendant qu elle est ouverte.
  useEffect(() => setFeuille(false), [location.pathname]);
  useEffect(() => {
    document.body.style.overflow = feuille ? "hidden" : "";
    return () => {
      document.body.style.overflow = "";
    };
  }, [feuille]);

  if (chargement) return <div className="ecran-attente">tlprice</div>;

  const onglets = statutBanque && !statutBanque.connectee ? [...ONGLETS, ONGLET_BANQUE] : ONGLETS;
  const principaux = onglets.filter((o) => o.principal);
  const secondaires = onglets.filter((o) => !o.principal);
  if (!email) return <Connexion onConnecte={(e) => setEmail(e)} />;

  const deconnecter = async () => {
    try {
      await api.post("/api/auth/logout");
    } finally {
      await viderDonneesLocales();
      setEmail(null);
    }
  };

  const bandeaux = (
    <>
      {horsLigne !== null && (
        <div className="bandeau bandeau-hors-ligne" role="status">
          Hors ligne — donnees {dateDonnees(horsLigne)}. Les modifications sont impossibles.
        </div>
      )}
      {etatPush === "a-reactiver" && (
        <button className="bandeau bandeau-maj" onClick={reactiverPush}>
          Notifications coupees sur cet appareil — toucher pour les reactiver
        </button>
      )}
      {miseAJour && (
        <button className="bandeau bandeau-maj" onClick={() => window.location.reload()}>
          Nouvelle version disponible — toucher pour recharger
        </button>
      )}
    </>
  );

  const lien = (o: Onglet, classe: string) => {
    const actif = location.pathname === o.chemin;
    return (
      <Link
        key={o.chemin}
        to={o.chemin}
        className={classe + (actif ? " actif" : "") + (o.centre ? " nav-centre" : "")}
        aria-current={actif ? "page" : undefined}
      >
        <span className="nav-icone-boite">
          <Icone d={o.icone} />
        </span>
        <span className="nav-libelle">{o.libelle}</span>
      </Link>
    );
  };

  return (
    <div className="app">
      <a className="lien-evitement" href="#contenu">
        Aller au contenu
      </a>

      <header className="entete">
        <span className="marque">
          tlprice<span className="marque-point">·</span>
        </span>
        <nav className="nav nav-bureau" aria-label="Navigation principale">
          {onglets.map((o) => lien(o, "nav-lien"))}
        </nav>
        <button className="bouton-texte deconnexion-bureau" onClick={deconnecter} title={email}>
          Se deconnecter
        </button>
      </header>

      {bandeaux}

      <main className="contenu" id="contenu">
        <Routes>
          <Route path="/" element={<Tableau />} />
          <Route path="/calendrier" element={<Calendrier />} />
          <Route path="/operations" element={<Operations />} />
          <Route path="/import" element={<Import />} />
          <Route path="/banque" element={<Banque />} />
          <Route path="/banque/callback" element={<CallbackBanque />} />
          <Route path="/parametres" element={<Parametres />} />
          <Route path="/scenarios" element={<Scenarios />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </main>

      {/* ---- Barre du bas, mobile uniquement ---- */}
      <nav className="nav-mobile" aria-label="Navigation">
        {principaux.map((o) => lien(o, "nav-lien"))}
        <button
          className={"nav-lien" + (feuille ? " actif" : "")}
          onClick={() => setFeuille((v) => !v)}
          aria-expanded={feuille}
          aria-label="Plus d options"
        >
          <span className="nav-icone-boite">
            <Icone d="M5 12h.01M12 12h.01M19 12h.01" />
          </span>
          <span className="nav-libelle">Plus</span>
        </button>
      </nav>

      {feuille && (
        <>
          <div className="feuille-voile" onClick={() => setFeuille(false)} />
          <div className="feuille" role="dialog" aria-label="Plus d options">
            <span className="feuille-poignee" aria-hidden="true" />
            <div className="feuille-grille">
              {secondaires.map((o) => (
                <Link key={o.chemin} to={o.chemin} className="feuille-item">
                  <Icone d={o.icone} />
                  <span>{o.libelle}</span>
                </Link>
              ))}
            </div>
            <button className="feuille-deconnexion" onClick={deconnecter}>
              Se deconnecter <em>{email}</em>
            </button>
          </div>
        </>
      )}
    </div>
  );
}
