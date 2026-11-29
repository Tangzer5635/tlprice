import { useEffect, useState } from "react";
import { api } from "../../lib/client";
import type { ConfigSmtp, ParametresApp } from "../../lib/types";
import { useAction, useChargement } from "../../hooks/useChargement";
import { Bouton, Carte, Message } from "../ui";
import SelecteurHeure from "./SelecteurHeure";

/** Preselections pour les fournisseurs courants. */
const PRESETS: Record<string, { host: string; port: number; starttls: boolean }> = {
  Gmail: { host: "smtp.gmail.com", port: 587, starttls: true },
  Outlook: { host: "smtp.office365.com", port: 587, starttls: true },
  Yahoo: { host: "smtp.mail.yahoo.com", port: 587, starttls: true },
  iCloud: { host: "smtp.mail.me.com", port: 587, starttls: true },
};

/** Le serveur d envoi : necessaire pour que le recap parte. */
function FormulaireSmtp({ config, onEnregistre }: { config: ConfigSmtp | null; onEnregistre: () => void }) {
  const [host, setHost] = useState("");
  const [port, setPort] = useState("587");
  const [utilisateur, setUtilisateur] = useState("");
  const [motDePasse, setMotDePasse] = useState("");
  const [expediteur, setExpediteur] = useState("");
  const [starttls, setStarttls] = useState(true);
  const action = useAction();
  const [message, setMessage] = useState("");

  useEffect(() => {
    if (!config) return;
    setHost(config.host ?? "");
    setPort(String(config.port ?? 587));
    setUtilisateur(config.username ?? "");
    setExpediteur(config.expediteur ?? "");
    setStarttls(config.starttls ?? true);
  }, [config]);

  const enregistrer = () =>
    action.executer(async () => {
      await api.put("/api/parametres/smtp", {
        host: host.trim(),
        port: Number(port),
        username: utilisateur.trim(),
        motDePasse: motDePasse || null,
        expediteur: expediteur.trim() || null,
        starttls,
      });
      setMotDePasse("");
      setMessage("Serveur d envoi enregistre.");
      onEnregistre();
    });

  const supprimer = () =>
    action.executer(async () => {
      await api.supprimer("/api/parametres/smtp");
      setMessage("Serveur d envoi supprime.");
      onEnregistre();
    });

  return (
    <details className="sous-bloc" open={!config?.configuree}>
      <summary>Serveur d envoi (SMTP){config?.configuree ? " · configure" : ""}</summary>
      <div className="ligne-champ">
        <span className="etiquette">Preselections</span>
        {Object.entries(PRESETS).map(([nom, p]) => (
          <button key={nom} className="puce" onClick={() => { setHost(p.host); setPort(String(p.port)); setStarttls(p.starttls); }}>
            {nom}
          </button>
        ))}
      </div>
      <div className="formulaire">
        <label>Serveur<input value={host} onChange={(e) => setHost(e.target.value)} placeholder="smtp.gmail.com" /></label>
        <label>Port<input type="number" value={port} onChange={(e) => setPort(e.target.value)} /></label>
        <label>Utilisateur<input value={utilisateur} onChange={(e) => setUtilisateur(e.target.value)} placeholder="ton.adresse@gmail.com" /></label>
        <label>
          Mot de passe {config?.configuree && <em>(vide pour garder l ancien)</em>}
          <input
            type="password"
            value={motDePasse}
            onChange={(e) => setMotDePasse(e.target.value)}
            placeholder={config?.configuree ? "•••••••• (deja enregistre)" : "xxxx xxxx xxxx xxxx"}
            autoComplete="new-password"
          />
          <em className="note-inline">
            Gmail : Compte Google → Securite → Validation en 2 etapes → Mots de passe des applications.
          </em>
        </label>
        <label>Adresse d expedition <em>(facultatif)</em>
          <input type="email" value={expediteur} onChange={(e) => setExpediteur(e.target.value)} placeholder="Par defaut : l utilisateur" />
        </label>
        <label className="ligne-interrupteur">
          <input type="checkbox" checked={starttls} onChange={(e) => setStarttls(e.target.checked)} />
          <span>Utiliser STARTTLS (recommande)</span>
        </label>
        <div className="actions-modal">
          {config?.configuree && <Bouton variante="danger" onClick={supprimer}>Supprimer</Bouton>}
          <Bouton onClick={enregistrer} occupe={action.occupe}>Enregistrer</Bouton>
        </div>
      </div>
      <Message>{message}</Message>
      <Message type="erreur">{action.erreur}</Message>
    </details>
  );
}

/** Le recap quotidien par e-mail : adresse, heure, activation, test. */
export default function BlocRecapEmail({ parametres, sauver }: {
  parametres: ParametresApp;
  sauver: (m: Partial<ParametresApp>) => Promise<void>;
}) {
  const { donnees: smtp, recharger: rechargerSmtp } = useChargement<ConfigSmtp>(() => api.get("/api/parametres/smtp"));
  const { donnees: dispo, recharger: rechargerDispo } = useChargement<{ disponible: boolean }>(
    () => api.get("/api/parametres/mail-disponible"));
  const [email, setEmail] = useState(parametres.email ?? "");
  const [message, setMessage] = useState("");
  const action = useAction();
  const disponible = !!dispo?.disponible;

  const tester = () =>
    action.executer(async () => {
      await sauver({ email: email.trim() });
      setMessage((await api.post("/api/parametres/test-email")).statut);
    });

  return (
    <Carte titre="Recap par e-mail" description="Chaque jour, le solde projete a 7 jours et les mouvements a venir.">
      <FormulaireSmtp config={smtp} onEnregistre={() => { rechargerSmtp(); rechargerDispo(); }} />
      {!disponible && <Message>Configure d abord le serveur d envoi ci-dessus.</Message>}
      <div className="ligne-champ">
        <input
          type="email"
          placeholder="Adresse de reception"
          value={email}
          onChange={(e) => setEmail(e.target.value)}
          onBlur={() => email.trim() !== (parametres.email ?? "") && sauver({ email: email.trim() })}
          disabled={!disponible}
        />
        <Bouton variante="texte" onClick={tester} disabled={!disponible || !email} occupe={action.occupe}>
          Envoyer un test
        </Bouton>
      </div>
      <label className="ligne-interrupteur">
        <input
          type="checkbox"
          checked={parametres.alertesEmail}
          onChange={(e) => sauver({ alertesEmail: e.target.checked, email: email.trim() })}
          disabled={!disponible}
        />
        <span>Recevoir le recap chaque jour</span>
      </label>
      <div className="ligne-champ">
        <span className="etiquette">Heure d envoi</span>
        <SelecteurHeure valeur={parametres.heureRecap} onChange={(h) => sauver({ heureRecap: h })} disabled={!disponible} />
        <span className="note-inline">Heure de Paris.</span>
      </div>
      <Message>{message}</Message>
      <Message type="erreur">{action.erreur}</Message>
    </Carte>
  );
}
