import { useState } from "react";
import { api } from "../../lib/client";
import { CATEGORIES, libelleCategorie, type Categorie } from "../../lib/categories";
import { euros, lireMontant } from "../../lib/format";
import type { SuiviBudget } from "../../lib/types";
import { useAction, useChargement } from "../../hooks/useChargement";
import FeuilleBasse from "../FeuilleBasse";
import { Bouton, Champ, Message } from "../ui";

/** Categories ou un budget a du sens (pas les entrees). */
const DEPENSES = CATEGORIES.filter((c) => !["REVENUS", "REMBOURSEMENTS", "EPARGNE"].includes(c));

/**
 * Budgets du mois, tous comptes confondus : ce qui est deja parti (plein),
 * ce qui doit encore tomber (hachure), par rapport au budget.
 */
export default function Budgets() {
  const { donnees: suivis, setDonnees, recharger } = useChargement<SuiviBudget[]>(() => api.get("/api/budgets"));
  const [edition, setEdition] = useState(false);

  if (!suivis) return null;

  return (
    <section className="regle budgets">
      <div className="budgets-tete">
        <h2 className="titre-section">Budgets du mois</h2>
        <Bouton variante="texte" onClick={() => setEdition(true)}>{suivis.length ? "Modifier" : "Definir"}</Bouton>
      </div>
      {suivis.length === 0 && (
        <p className="note">Fixe un plafond par categorie (courses, restaurants…) : tlprice te previent a 80 %.</p>
      )}
      <ul className="liste-budgets">
        {suivis.map((s) => {
          const depense = Number(s.depense), prevu = Number(s.prevu), budget = Number(s.budget);
          const echelle = Math.max(budget, depense + prevu);
          const depasse = depense + prevu > budget;
          return (
            <li key={s.categorie} className="budget">
              <div className="budget-ligne">
                <span>{libelleCategorie(s.categorie)}</span>
                <span className={depasse ? "texte-debit" : ""}>
                  {euros(depense)} <span className="note">/ {euros(budget)}</span>
                </span>
              </div>
              <div className="budget-barre" aria-hidden>
                <span className={"budget-depense" + (depense > budget ? " depasse" : "")} style={{ width: (depense / echelle) * 100 + "%" }} />
                <span className="budget-prevu" style={{ width: (prevu / echelle) * 100 + "%" }} />
                {echelle > budget && <span className="budget-limite" style={{ left: (budget / echelle) * 100 + "%" }} />}
              </div>
              <div className="note">
                {prevu > 0 && <>+ {euros(prevu)} encore prevu · </>}
                {budget - depense - prevu >= 0
                  ? <>reste {euros(budget - depense - prevu)}</>
                  : <span className="texte-debit">depassement de {euros(depense + prevu - budget)}</span>}
              </div>
            </li>
          );
        })}
      </ul>

      {edition && (
        <FeuilleBasse titre="Budgets mensuels" onFermer={() => { setEdition(false); recharger(); }}>
          <EditionBudgets suivis={suivis} onMaj={setDonnees} />
        </FeuilleBasse>
      )}
    </section>
  );
}

function EditionBudgets({ suivis, onMaj }: { suivis: SuiviBudget[]; onMaj: (s: SuiviBudget[]) => void }) {
  const [valeurs, setValeurs] = useState<Record<string, string>>(() =>
    Object.fromEntries(suivis.map((s) => [s.categorie, String(s.budget).replace(".", ",")]))
  );
  const action = useAction();
  const [enregistre, setEnregistre] = useState<Categorie | null>(null);

  const enregistrer = (c: Categorie) =>
    action.executer(async () => {
      const texte = (valeurs[c] ?? "").trim();
      const montant = texte ? lireMontant(texte) : 0;
      if (Number.isNaN(montant) || montant < 0) throw new Error("Montant invalide.");
      onMaj(await api.put("/api/budgets/" + c, { montant }));
      setEnregistre(c);
    });

  return (
    <div className="formulaire-saisie">
      <p className="note champ-large">Laisse vide pour ne pas suivre une categorie. Enregistre a la sortie du champ.</p>
      {DEPENSES.map((c) => (
        <Champ key={c} libelle={libelleCategorie(c) + (enregistre === c ? " ✓" : "")}>
          <input
            inputMode="decimal"
            placeholder="—"
            value={valeurs[c] ?? ""}
            onChange={(e) => setValeurs({ ...valeurs, [c]: e.target.value })}
            onBlur={() => {
              const avant = suivis.find((s) => s.categorie === c);
              const texte = (valeurs[c] ?? "").trim();
              if ((avant ? String(avant.budget).replace(".", ",") : "") !== texte) enregistrer(c);
            }}
          />
        </Champ>
      ))}
      <Message type="erreur">{action.erreur}</Message>
    </div>
  );
}
