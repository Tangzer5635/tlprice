// Formes des donnees renvoyees par l API.

import type { Categorie } from "./categories";
import type { Frequence } from "./format";

export type Sens = "DEBIT" | "CREDIT";

export type Mouvement = {
  date: string;
  libelle: string;
  montant: number;
  type: Sens;
  categorie: Categorie;
  /** ECHEANCE = operation recurrente, TRANSACTION = depense en attente, SCENARIO = hypothese. */
  origine: "ECHEANCE" | "TRANSACTION" | "SCENARIO";
  operationId: number | null;
  montantOriginal: number | null;
  /** Depense en attente (Apple Pay, import) : supprimable depuis le solde. */
  transactionId: number | null;
  /** Compte concerne (null = compte principal). */
  compteId: number | null;
  /** Moitie d un virement entre ses comptes. */
  virement?: boolean;
};

export type TypeCompte = "COURANT" | "EPARGNE" | "AUTRE";

export type Compte = {
  id: number;
  nom: string;
  type: TypeCompte;
  /** Banque d origine (null pour un compte manuel). */
  banque: string | null;
  ibanMasque: string | null;
  /** Connexion bancaire ; null = compte manuel, solde saisi a la main. */
  connexionId: number | null;
  manuel: boolean;
  principal: boolean;
  ordre: number;
  /** Masque = absent des selecteurs et de la vue Tous. */
  actif: boolean;
  /** Mots du nom de carte Apple Pay qui designent ce compte. */
  motsCarte: string | null;
  solde: number;
  dateMaj: string | null;
};

export type SoldeProjete = {
  soldeReel: number;
  dateMaj: string;
  dateProjection: string;
  totalDebits: number;
  totalCredits: number;
  soldeProjete: number;
  mouvements: Mouvement[];
};

export type PointHistorique = { date: string; solde: number };

export type JourCalendrier = {
  date: string;
  mouvements: Mouvement[];
  soldeProjete: number;
};

export type Operation = {
  id: number;
  libelle: string;
  montant: number;
  type: Sens;
  frequence: Frequence;
  jourDuMois: number | null;
  categorie: Categorie;
  dateDebut: string;
  dateFin: string | null;
  active: boolean;
  compteId: number | null;
  /** Virement entre comptes : l operation jumelle sur l autre compte. */
  virementPartenaireId?: number | null;
};

export type LigneScenario = {
  id?: number;
  libelle: string;
  montant: number;
  type: Sens;
  categorie: Categorie;
  date: string;
};

export type Scenario = {
  id: number;
  nom: string;
  lignes: LigneScenario[];
};

export type StatutBanque = {
  configuree: boolean;
  applicationId: string | null;
  nomBanque: string | null;
  paysBanque: string | null;
  connectee: boolean;
  validUntil: string | null;
  connexions: ConnexionBanque[];
};

export type ConnexionBanque = {
  id: number;
  nomBanque: string;
  paysBanque: string;
  validUntil: string | null;
  valide: boolean;
  comptes: number;
};

export type TransactionBancaire = {
  /** Id de la ligne en cache cote serveur. */
  id: number;
  reference: string | null;
  date: string;
  libelle: string;
  libelleAuto: string | null;
  categorieAuto: Categorie | null;
  /** Regle de renommage appliquee, modifiable depuis l import. */
  regleId: number | null;
  dejaImporte: boolean;
  ignoree: boolean;
  montant: number;
  type: Sens;
  /** Nom de l abonnement devine d apres le libelle, null si ca n en a pas l air. */
  nomAbonnement: string | null;
  compteId: number;
  /** Virement entre ses propres comptes, repere automatiquement. */
  virementInterne: boolean;
};

export type SuiviBudget = {
  categorie: Categorie;
  budget: number;
  /** Deja parti ce mois-ci. */
  depense: number;
  /** Encore prevu d ici la fin du mois (echeances). */
  prevu: number;
};

export type ConfigSmtp = {
  host: string | null;
  port: number;
  username: string | null;
  expediteur: string | null;
  starttls: boolean;
  configuree: boolean;
};

export type ParametresApp = {
  id?: number;
  email: string | null;
  alertesEmail: boolean;
  /** Heure du recap e-mail. */
  heureRecap: number;
  pushActif: boolean;
  /** Heure du push, independante de celle de l e-mail. */
  heureRecapPush: number;
  pushSiVide: boolean;
};
