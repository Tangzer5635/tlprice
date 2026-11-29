import { useCallback, useEffect, useRef, useState } from "react";

/**
 * Charge une donnee depuis l API et expose son etat : donnees, erreur,
 * chargement, et recharger() a appeler apres une modification.
 * Une reponse arrivee apres un rechargement plus recent est ignoree.
 */
export function useChargement<T>(charger: () => Promise<T>, dependances: unknown[] = []) {
  const [donnees, setDonnees] = useState<T | null>(null);
  const [erreur, setErreur] = useState("");
  const [chargement, setChargement] = useState(true);
  const generation = useRef(0);

  const recharger = useCallback(async () => {
    const moi = ++generation.current;
    setChargement(true);
    try {
      const resultat = await charger();
      if (moi === generation.current) {
        setDonnees(resultat);
        setErreur("");
      }
    } catch (e) {
      if (moi === generation.current) setErreur(e instanceof Error ? e.message : "Erreur");
    } finally {
      if (moi === generation.current) setChargement(false);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, dependances);

  useEffect(() => {
    recharger();
  }, [recharger]);

  return { donnees, setDonnees, erreur, setErreur, chargement, recharger };
}

/** Execute une action asynchrone en gardant son message d erreur. */
export function useAction() {
  const [occupe, setOccupe] = useState(false);
  const [erreur, setErreur] = useState("");
  const executer = useCallback(async <R,>(action: () => Promise<R>): Promise<R | undefined> => {
    setOccupe(true);
    setErreur("");
    try {
      return await action();
    } catch (e) {
      setErreur(e instanceof Error ? e.message : "Erreur");
      return undefined;
    } finally {
      setOccupe(false);
    }
  }, []);
  return { occupe, erreur, setErreur, executer };
}
