// Categories des mouvements, dans le meme ordre que l enum Java Categorie.

export type Categorie =
  | "LOGEMENT" | "ENERGIE" | "TELEPHONIE" | "ASSURANCES" | "ABONNEMENTS" | "IMPOTS" | "FRAIS_BANCAIRES"
  | "ALIMENTATION" | "RESTAURANTS" | "TRANSPORT" | "VOITURE" | "SANTE" | "SHOPPING" | "ANIMAUX" | "ENFANTS"
  | "LOISIRS" | "SPORT" | "VOYAGES" | "CADEAUX" | "EDUCATION"
  | "REVENUS" | "REMBOURSEMENTS" | "EPARGNE"
  | "AUTRE";

/** Groupes affiches dans les listes deroulantes. */
export const GROUPES_CATEGORIES: { titre: string; categories: Categorie[] }[] = [
  {
    titre: "Depenses fixes",
    categories: ["LOGEMENT", "ENERGIE", "TELEPHONIE", "ASSURANCES", "ABONNEMENTS", "IMPOTS", "FRAIS_BANCAIRES"],
  },
  {
    titre: "Vie courante",
    categories: ["ALIMENTATION", "RESTAURANTS", "TRANSPORT", "VOITURE", "SANTE", "SHOPPING", "ANIMAUX", "ENFANTS"],
  },
  { titre: "Plaisirs", categories: ["LOISIRS", "SPORT", "VOYAGES", "CADEAUX", "EDUCATION"] },
  { titre: "Entrees et epargne", categories: ["REVENUS", "REMBOURSEMENTS", "EPARGNE"] },
  { titre: "Autre", categories: ["AUTRE"] },
];

export const CATEGORIES: Categorie[] = GROUPES_CATEGORIES.flatMap((g) => g.categories);

export const LIBELLES_CATEGORIES: Record<Categorie, string> = {
  LOGEMENT: "Logement",
  ENERGIE: "Energie et eau",
  TELEPHONIE: "Internet et telephone",
  ASSURANCES: "Assurances",
  ABONNEMENTS: "Abonnements",
  IMPOTS: "Impots et taxes",
  FRAIS_BANCAIRES: "Frais bancaires",
  ALIMENTATION: "Courses",
  RESTAURANTS: "Restaurants",
  TRANSPORT: "Transport",
  VOITURE: "Voiture",
  SANTE: "Sante",
  SHOPPING: "Shopping",
  ANIMAUX: "Animaux",
  ENFANTS: "Enfants",
  LOISIRS: "Loisirs",
  SPORT: "Sport",
  VOYAGES: "Voyages",
  CADEAUX: "Cadeaux",
  EDUCATION: "Education",
  REVENUS: "Revenus",
  REMBOURSEMENTS: "Remboursements",
  EPARGNE: "Epargne",
  AUTRE: "Autre",
};

export const libelleCategorie = (c: string) => LIBELLES_CATEGORIES[c as Categorie] ?? c;
