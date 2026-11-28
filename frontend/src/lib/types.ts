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
