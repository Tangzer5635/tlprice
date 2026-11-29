import { api } from "../lib/client";
import type { StatutBanque } from "../lib/types";
import { useChargement } from "./useChargement";

/**
 * Etat de la connexion bancaire (configuree, connectee, banque choisie).
 * @param actif faux tant que l utilisateur n est pas connecte (pas d appel)
 * @param cle   change de valeur pour forcer un nouveau chargement
 */
export function useStatutBanque(actif = true, cle: unknown = null) {
  const { donnees, chargement, recharger } = useChargement<StatutBanque | null>(
    () => (actif ? api.get("/api/banque/statut") : Promise.resolve(null)),
    [actif, cle]
  );
  return { statut: donnees, chargement, recharger, connectee: !!donnees?.connectee };
}
