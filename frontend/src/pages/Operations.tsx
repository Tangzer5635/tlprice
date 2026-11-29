import { useState } from "react";
import { api } from "../lib/client";
import type { Operation } from "../lib/types";
import { useAction, useChargement } from "../hooks/useChargement";
import { useComptes } from "../hooks/useComptes";
import FeuilleBasse from "../components/FeuilleBasse";
import FormulaireOperation, { type SaisieOperation } from "../components/operations/FormulaireOperation";
import LigneOperation from "../components/operations/LigneOperation";
import { Carte, EnTetePage, Message, Vide } from "../components/ui";

/** Les operations recurrentes : creer, modifier, suspendre, supprimer. */
export default function Operations() {
  const { donnees: operations, erreur, recharger } = useChargement<Operation[]>(() => api.get("/api/operations"));
  const action = useAction();
  const comptes = useComptes();
  const [enEdition, setEnEdition] = useState<Operation | null>(null);
  /** Change apres un ajout pour remettre le formulaire a zero. */
  const [cleFormulaire, setCleFormulaire] = useState(0);

  const ajouter = async ({ versCompteId, ...saisie }: SaisieOperation) => {
    if (versCompteId !== undefined) {
      await api.post("/api/operations/virement", { ...saisie, depuis: saisie.compteId, vers: versCompteId });
    } else {
      await api.post("/api/operations", saisie);
    }
    setCleFormulaire((c) => c + 1);
    await recharger();
  };

  const enregistrer = async (saisie: SaisieOperation) => {
    if (!enEdition) return;
    await api.put("/api/operations/" + enEdition.id, saisie);
    setEnEdition(null);
    await recharger();
  };

  const basculer = (op: Operation) =>
    action.executer(async () => {
      await api.put("/api/operations/" + op.id, { ...op, active: !op.active });
      await recharger();
    });

  /** Prevenir avant de supprimer, chiffres a l appui. */
  const supprimer = (op: Operation) =>
    action.executer(async () => {
      let question = "Supprimer « " + op.libelle + " » ?"
        + (op.virementPartenaireId ? "\nC est un virement : le debit et le credit seront supprimes tous les deux." : "");
      try {
        const impact = await api.get("/api/operations/" + op.id + "/impact");
        const pertes: string[] = [];
        if (impact.ajustements > 0) pertes.push(impact.ajustements + " ajustement(s) d echeance");
        if (impact.prelevementsRetrouves > 0) {
          pertes.push("le lien avec " + impact.prelevementsRetrouves + " prelevement(s) bancaire(s)");
        }
        if (pertes.length > 0) {
          question += "\n\nCela retirera aussi " + pertes.join(" et ")
            + ".\nPour garder l historique, utilise plutot Suspendre.";
        }
      } catch {
        /* impact indisponible : confirmation simple */
      }
      if (!window.confirm(question)) return;
      await api.supprimer("/api/operations/" + op.id);
      await recharger();
    });

  return (
    <div>
      <EnTetePage titre="Operations recurrentes" intro="Loyer, salaire, abonnements : tout ce qui revient a date fixe." />

      <Carte titre="Nouvelle operation">
        <FormulaireOperation key={cleFormulaire} onValider={ajouter} />
      </Carte>

      <Message type="erreur">{erreur || action.erreur}</Message>

      <ul className="liste-cartes">
        {(operations ?? []).map((op) => (
          <LigneOperation
            key={op.id}
            operation={op}
            nomCompte={comptes.plusieurs ? comptes.nomDe(op.compteId) : undefined}
            onModifier={() => setEnEdition(op)}
            onBasculer={() => basculer(op)}
            onSupprimer={() => supprimer(op)}
          />
        ))}
        {operations?.length === 0 && <Vide>Aucune operation.</Vide>}
      </ul>

      {enEdition && (
        <FeuilleBasse titre={"Modifier « " + enEdition.libelle + " »"} onFermer={() => setEnEdition(null)}>
          <FormulaireOperation initiale={enEdition} onValider={enregistrer} onAnnuler={() => setEnEdition(null)} />
        </FeuilleBasse>
      )}
    </div>
  );
}
