package fr.tlprice.rapprochement;

import fr.tlprice.dto.MouvementDto;
import fr.tlprice.entities.LigneBancaire;
import fr.tlprice.entities.Transaction;
import fr.tlprice.services.NormalisationLibelle;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;

/**
 * Le moteur de rapprochement : associe ce que tlprice attend (depenses en
 * attente, echeances d operations recurrentes) aux lignes que la banque a
 * reellement comptabilisees.
 *
 * Logique pure, sans base ni reseau. Une ligne bancaire ne sert qu une fois.
 */
public final class MoteurRapprochement {

    /** Une depense carte est comptabilisee entre la veille et une semaine apres l achat. */
    static final int DEPENSE_AVANT = 1;
    static final int DEPENSE_APRES = 7;
    /** Un prelevement tombe a quelques jours pres de sa date prevue (week-end, jour ferie). */
    static final int ECHEANCE_TOLERANCE = 5;
    /** Sans libelle reconnu, on n associe qu a montant presque identique. */
    static final BigDecimal ECART_SANS_LIBELLE = new BigDecimal("0.10");

    private MoteurRapprochement() {}

    public enum Confiance {
        /** Le libelle designe clairement l operation (directement ou via une regle). */
        CERTAIN,
        /** Seuls le montant et la date concordent. */
        PROBABLE
    }

    public record Appariement(MouvementDto echeance, LigneBancaire ligne, Confiance confiance) {
        public boolean montantDifferent() {
            return ligne.getMontant().compareTo(echeance.getMontant()) != 0;
        }
    }

    /**
     * Depenses en attente -> debits bancaires de meme montant, dates entre la
     * veille et sept jours apres l achat. Les plus anciennes passent d abord ;
     * a egalite, le debit le plus proche de la date d achat.
     *
     * @return id de la depense -> ligne bancaire
     */
    public static Map<Long, LigneBancaire> apparierDepenses(List<Transaction> enAttente,
                                                            List<LigneBancaire> libres,
                                                            Set<LigneBancaire> consommees) {
        List<Transaction> depenses = new ArrayList<>(enAttente.stream()
            .filter(t -> !t.isDebiteeEnBanque())
            .toList());
        depenses.sort(Comparator.comparing(Transaction::getDateOperation)
            .thenComparing(Transaction::getId, Comparator.nullsLast(Comparator.naturalOrder())));

        Map<Long, LigneBancaire> resultat = new LinkedHashMap<>();
        for (Transaction t : depenses) {
            LigneBancaire meilleure = null;
            long meilleurEcart = Long.MAX_VALUE;
            for (LigneBancaire l : libres) {
                if (consommees.contains(l) || l.getType() != t.getType()) continue;
                if (l.getMontant().compareTo(t.getMontant()) != 0) continue;
                long ecart = ChronoUnit.DAYS.between(t.getDateOperation(), l.getDateOperation());
                if (ecart < -DEPENSE_AVANT || ecart > DEPENSE_APRES) continue;
                if (Math.abs(ecart) < meilleurEcart) {
                    meilleure = l;
                    meilleurEcart = Math.abs(ecart);
                }
            }
            if (meilleure != null) {
                consommees.add(meilleure);
                resultat.put(t.getId(), meilleure);
            }
        }
        return resultat;
    }

    /**
     * Echeances -> lignes bancaires. Deux passes par echeance : d abord une
     * ligne dont le libelle designe l operation (CERTAIN, le montant peut
     * avoir change), sinon une ligne de montant presque identique a la bonne
     * date (PROBABLE).
     *
     * @param reecriture libelle d une ligne apres application des regles de
     *                   renommage, ou null si aucune regle ne s applique
     */
    public static List<Appariement> apparierEcheances(List<MouvementDto> echeances,
                                                      List<LigneBancaire> libres,
                                                      Set<LigneBancaire> consommees,
                                                      Function<LigneBancaire, String> reecriture) {
        List<Appariement> resultat = new ArrayList<>();
        for (MouvementDto e : echeances) {
            if (e.getOperationId() == null) continue;
            String motif = NormalisationLibelle.motifDe(e.getLibelle());

            LigneBancaire certaine = null;
            LigneBancaire probable = null;
            BigDecimal meilleurEcart = null;
            for (LigneBancaire l : libres) {
                if (consommees.contains(l) || l.getType() != e.getType()) continue;
                long jours = Math.abs(ChronoUnit.DAYS.between(e.getDate(), l.getDateOperation()));
                if (jours > ECHEANCE_TOLERANCE) continue;

                BigDecimal ecart = l.getMontant().subtract(e.getMontant()).abs();
                if (designe(motif, l, reecriture)) {
                    if (certaine == null || ecart.compareTo(
                            certaine.getMontant().subtract(e.getMontant()).abs()) < 0) {
                        certaine = l;
                    }
                } else if (ecart.compareTo(e.getMontant().multiply(ECART_SANS_LIBELLE)) <= 0
                           && (meilleurEcart == null || ecart.compareTo(meilleurEcart) < 0)) {
                    probable = l;
                    meilleurEcart = ecart;
                }
            }
            if (certaine != null) {
                consommees.add(certaine);
                resultat.add(new Appariement(e, certaine, Confiance.CERTAIN));
            } else if (probable != null) {
                consommees.add(probable);
                resultat.add(new Appariement(e, probable, Confiance.PROBABLE));
            }
        }
        return resultat;
    }

    /** Le libelle bancaire (brut ou reecrit par une regle) designe-t-il l operation ? */
    private static boolean designe(String motif, LigneBancaire l,
                                   Function<LigneBancaire, String> reecriture) {
        if (motif.isBlank()) return false;
        if (NormalisationLibelle.matche(motif, l.getLibelle())) return true;
        String reecrit = reecriture.apply(l);
        return reecrit != null && NormalisationLibelle.matche(motif, reecrit);
    }

    /** Une echeance deja traitee lors d un passage precedent. */
    public static String cle(Long operationId, LocalDate date) {
        return operationId + "@" + date;
    }
}
