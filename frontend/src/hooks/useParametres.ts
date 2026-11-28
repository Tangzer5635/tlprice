import { useCallback } from "react";
import { api } from "../lib/client";
import type { ParametresApp } from "../lib/types";
import { useChargement } from "./useChargement";

/**
 * Les reglages du compte (recap e-mail et push). L API attend toujours
 * l objet complet : envoyer un champ seul remettrait les autres a leur
 * valeur par defaut. sauver() fusionne donc la modification avec l existant.
 */
export function useParametres() {
  const { donnees, setDonnees, erreur, recharger } = useChargement<ParametresApp>(() => api.get("/api/parametres"));

  const sauver = useCallback(async (modifs: Partial<ParametresApp>) => {
    if (!donnees) return;
    const corps = {
      email: donnees.email ?? "",
      alertesEmail: donnees.alertesEmail,
      heureRecap: donnees.heureRecap,
      pushActif: donnees.pushActif,
      heureRecapPush: donnees.heureRecapPush,
      pushSiVide: donnees.pushSiVide,
      ...modifs,
    };
    setDonnees(await api.put("/api/parametres", corps));
  }, [donnees, setDonnees]);

  return { parametres: donnees, erreur, sauver, recharger };
}
