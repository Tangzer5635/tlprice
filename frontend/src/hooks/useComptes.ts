import { useCallback, useEffect, useState } from "react";
import { api } from "../lib/client";
import type { Compte } from "../lib/types";
import { useChargement } from "./useChargement";

/** Compte affiche : un id, ou « tous » (somme des comptes visibles). */
export type Selection = number | "tous";

const CLE = "tlprice-compte";
const EVT = "tlprice:compte-choisi";

function lireSelection(): Selection | null {
  const v = localStorage.getItem(CLE);
  if (v === "tous") return "tous";
  return v && /^\d+$/.test(v) ? Number(v) : null;
}

/**
 * Les comptes de l utilisateur et le compte affiche, partage entre les
 * ecrans (Solde, Calendrier) et retenu d une visite a l autre.
 */
export function useComptes() {
  const { donnees: comptes, erreur, recharger } = useChargement<Compte[]>(() => api.get("/api/comptes"));
  const [memorisee, setMemorisee] = useState<Selection | null>(lireSelection);

  useEffect(() => {
    const suivre = () => setMemorisee(lireSelection());
    window.addEventListener(EVT, suivre);
    return () => window.removeEventListener(EVT, suivre);
  }, []);

  const actifs = (comptes ?? []).filter((c) => c.actif);
  const principal = (comptes ?? []).find((c) => c.principal) ?? actifs[0] ?? null;

  // Un compte masque ou supprime depuis : retour au principal.
  const selection: Selection | null = !comptes
    ? null
    : memorisee === "tous" && actifs.length > 1
      ? "tous"
      : typeof memorisee === "number" && actifs.some((c) => c.id === memorisee)
        ? memorisee
        : principal?.id ?? null;

  const choisir = useCallback((s: Selection) => {
    localStorage.setItem(CLE, String(s));
    window.dispatchEvent(new Event(EVT));
  }, []);

  /** Parametre a ajouter aux URL (?compte=ID), vide pour la vue Tous. */
  const parametre = selection === null || selection === "tous" ? "" : "compte=" + selection;

  const nomDe = useCallback(
    (id: number | null | undefined) => (comptes ?? []).find((c) => c.id === (id ?? principal?.id))?.nom ?? "",
    [comptes, principal?.id]
  );

  return {
    comptes: comptes ?? [],
    actifs,
    principal,
    plusieurs: actifs.length > 1,
    pret: comptes !== null,
    selection,
    choisir,
    parametre,
    nomDe,
    erreur,
    recharger,
  };
}
