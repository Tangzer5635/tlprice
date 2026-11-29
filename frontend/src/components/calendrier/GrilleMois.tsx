import { useMemo, useRef, type TouchEvent } from "react";
import { euros, formatLocal, NOMS_JOURS_COURTS } from "../../lib/format";
import type { JourCalendrier } from "../../lib/types";

/** Au-dela, le geste horizontal est un changement de mois. */
const SEUIL_BALAYAGE = 60;

/** Au-dela de 1 000 euros, sans les centimes : la case d un jour est etroite sur telephone. */
const ENTIER = new Intl.NumberFormat("fr-FR", { style: "currency", currency: "EUR", maximumFractionDigits: 0 });
const soldeCourt = (v: number) => (Math.abs(v) >= 1000 ? ENTIER.format(v) : euros(v));

type Props = {
  jours: JourCalendrier[];
  /** -1 = mois precedent, +1 = mois suivant (balayage). */
  onNaviguer: (delta: number) => void;
  /** Toucher un jour ouvre son detail. */
  onChoisirJour: (jour: JourCalendrier) => void;
};

/**
 * La grille du mois : chaque jour montre ses mouvements et le solde en fin
 * de journee. Sur telephone, des points colores remplacent les libelles,
 * illisibles dans une case de 50 px : on touche le jour pour le detail.
 */
export default function GrilleMois({ jours, onNaviguer, onChoisirJour }: Props) {
  const aujourdhui = formatLocal(new Date());
  const geste = useRef({ x: 0, y: 0, balaye: false });

  const decalage = useMemo(() => {
    if (jours.length === 0) return 0;
    return (new Date(jours[0].date + "T00:00:00").getDay() + 6) % 7;
  }, [jours]);

  const debut = (e: TouchEvent) => {
    geste.current = { x: e.touches[0].clientX, y: e.touches[0].clientY, balaye: false };
  };
  const fin = (e: TouchEvent) => {
    const dx = e.changedTouches[0].clientX - geste.current.x;
    const dy = e.changedTouches[0].clientY - geste.current.y;
    // Plus vertical qu horizontal : c est un defilement de la page.
    if (Math.abs(dx) < SEUIL_BALAYAGE || Math.abs(dy) > Math.abs(dx)) return;
    geste.current.balaye = true;
    onNaviguer(dx < 0 ? 1 : -1);
  };

  const choisir = (jour: JourCalendrier) => {
    // Un balayage traverse plusieurs cases et finirait par ouvrir celle
    // sous le doigt : on l ignore.
    if (geste.current.balaye) {
      geste.current.balaye = false;
      return;
    }
    onChoisirJour(jour);
  };

  return (
    <>
      <div className="calendrier" onTouchStart={debut} onTouchEnd={fin}>
        {NOMS_JOURS_COURTS.map((j) => <div key={j} className="entete-jour">{j}</div>)}
        {Array.from({ length: decalage }).map((_, i) => <div key={"vide-" + i} className="cellule vide" />)}
        {jours.map((jour) => {
          const negatif = jour.soldeProjete < 0;
          return (
            <button
              key={jour.date}
              type="button"
              className={"cellule" + (jour.date === aujourdhui ? " aujourdhui" : "") + (negatif ? " solde-negatif" : "")}
              onClick={() => choisir(jour)}
              aria-label={"Detail du " + Number(jour.date.slice(-2))}
            >
              <span className="numero">{jour.date.slice(-2)}</span>
              <span className="points-jour" aria-hidden="true">
                {jour.mouvements.slice(0, 4).map((m, i) => (
                  <i key={i} className={"point " + (m.type === "DEBIT" ? "debit" : "credit")} />
                ))}
              </span>
              {jour.mouvements.slice(0, 3).map((m, i) => (
                <span
                  key={i}
                  className={"pastille " + (m.type === "DEBIT" ? "debit" : "credit")}
                  title={m.libelle + " · " + euros(m.montant)}
                >
                  {m.libelle}
                </span>
              ))}
              {jour.mouvements.length > 3 && <span className="pastille-plus">+{jour.mouvements.length - 3}</span>}
              <span className={"solde-jour" + (negatif ? " negatif" : "")}>{soldeCourt(jour.soldeProjete)}</span>
            </button>
          );
        })}
      </div>
      <p className="note note-geste">Touche un jour pour le detail, balaye pour changer de mois.</p>
    </>
  );
}
