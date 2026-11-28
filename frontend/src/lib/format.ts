// Mise en forme des montants et des dates, partout dans l app.

const FORMAT_EUROS = new Intl.NumberFormat("fr-FR", { style: "currency", currency: "EUR" });

export const euros = (montant: number | string) => FORMAT_EUROS.format(Number(montant));

/** « 12 nov. » */
export const dateFr = (iso: string) =>
  new Date(iso + "T00:00:00").toLocaleDateString("fr-FR", { day: "numeric", month: "short" });

/** « mardi 12 novembre » */
export const jourLong = (iso: string) =>
  new Date(iso + "T00:00:00").toLocaleDateString("fr-FR", {
    weekday: "long",
    day: "numeric",
    month: "long",
  });

export const NOMS_MOIS = [
  "janvier", "fevrier", "mars", "avril", "mai", "juin",
  "juillet", "aout", "septembre", "octobre", "novembre", "decembre",
];

export const NOMS_JOURS_COURTS = ["lun", "mar", "mer", "jeu", "ven", "sam", "dim"];

/**
 * Date au format YYYY-MM-DD dans le fuseau LOCAL. A utiliser partout au lieu
 * de toISOString().slice(0, 10), qui passe en UTC et decale parfois d un jour.
 */
export const formatLocal = (d: Date): string => {
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, "0");
  const j = String(d.getDate()).padStart(2, "0");
  return `${y}-${m}-${j}`;
};

export type Frequence = "HEBDOMADAIRE" | "MENSUELLE" | "ANNUELLE";

/** Occurrence suivante d une date selon la frequence, sans piege de fuseau. */
export const prochaineDate = (iso: string, frequence: Frequence): string => {
  const [y, m, j] = iso.split("-").map(Number);
  const d = new Date(y, m - 1, j);
  if (frequence === "HEBDOMADAIRE") d.setDate(d.getDate() + 7);
  else if (frequence === "MENSUELLE") d.setMonth(d.getMonth() + 1);
  else d.setFullYear(d.getFullYear() + 1);
  return formatLocal(d);
};

/** Saisie utilisateur « 12,5 » -> 12.5 ; NaN si illisible. */
export const lireMontant = (saisie: string) => Number(saisie.replace(/\s/g, "").replace(",", "."));
