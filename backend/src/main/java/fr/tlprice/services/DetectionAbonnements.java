package fr.tlprice.services;

import fr.tlprice.dto.AbonnementDetecteDto;
import fr.tlprice.dto.TransactionBancaireDto;
import fr.tlprice.entities.Categorie;
import fr.tlprice.entities.Frequence;
import fr.tlprice.entities.TypeOperation;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Repere, dans l historique bancaire, les mouvements qui reviennent a
 * intervalle regulier : abonnements, prelevements, salaire.
 *
 * Logique pure, sans base ni reseau, pour rester testable :
 *  1. on regroupe les transactions par libelle normalise (et par sens) ;
 *  2. un groupe est mensuel si chaque ecart entre deux occurrences tombe
 *     entre 26 et 35 jours, hebdomadaire s il tombe entre 6 et 8 jours ;
 *  3. le montant doit rester stable — sinon c est un commerce frequente
 *     (supermarche, boulangerie), pas un abonnement ;
 *  4. la derniere occurrence doit etre recente — sinon l abonnement a ete
 *     resilie et l ajouter fausserait la projection.
 */
public final class DetectionAbonnements {

    private static final int MENSUEL_MIN = 26;
    private static final int MENSUEL_MAX = 35;
    private static final int HEBDO_MIN = 6;
    private static final int HEBDO_MAX = 8;

    /** Avec deux occurrences seulement, on exige un montant quasi identique. */
    private static final BigDecimal ECART_MAX_DEUX = new BigDecimal("1.05");
    /** A partir de trois, une petite variation est toleree (facture d electricite). */
    private static final BigDecimal ECART_MAX_PLUSIEURS = new BigDecimal("1.15");

    private DetectionAbonnements() {}

    public static List<AbonnementDetecteDto> detecter(List<TransactionBancaireDto> transactions,
                                                      LocalDate aujourdhui) {
        Map<String, List<TransactionBancaireDto>> groupes = new LinkedHashMap<>();
        for (TransactionBancaireDto t : transactions) {
            String motif = cle(t);
            if (motif == null) continue;
            groupes.computeIfAbsent(motif, k -> new ArrayList<>()).add(t);
        }

        List<AbonnementDetecteDto> resultat = new ArrayList<>();
        for (var entree : groupes.entrySet()) {
            analyser(entree.getKey(), entree.getValue(), aujourdhui).ifPresent(resultat::add);
        }
        resultat.sort(Comparator.comparing(AbonnementDetecteDto::prochaineDate));
        return resultat;
    }

    /** Cle de regroupement : sens + tokens du libelle (celui d une regle apprise en priorite). */
    static String cle(TransactionBancaireDto t) {
        String source = t.getLibelleAuto() != null ? t.getLibelleAuto() : t.getLibelle();
        String motif = NormalisationLibelle.motifDe(source);
        if (motif.isBlank()) return null;
        return ("CREDIT".equals(t.getType()) ? "CREDIT" : "DEBIT") + "|" + motif;
    }

    private static Optional<AbonnementDetecteDto> analyser(String motif,
                                                           List<TransactionBancaireDto> groupe,
                                                           LocalDate aujourdhui) {
        // Une occurrence par jour : deux debits identiques le meme jour ne font pas un rythme.
        TreeMap<LocalDate, TransactionBancaireDto> parJour = new TreeMap<>();
        for (TransactionBancaireDto t : groupe) {
            if (t.getDate() == null || t.getDate().isBlank()) continue;
            parJour.putIfAbsent(LocalDate.parse(t.getDate()), t);
        }
        if (parJour.size() < 2) return Optional.empty();

        List<LocalDate> dates = new ArrayList<>(parJour.keySet());
        List<Long> ecarts = new ArrayList<>();
        for (int i = 1; i < dates.size(); i++) {
            ecarts.add(ChronoUnit.DAYS.between(dates.get(i - 1), dates.get(i)));
        }

        Frequence frequence;
        if (ecarts.stream().allMatch(e -> e >= MENSUEL_MIN && e <= MENSUEL_MAX)) {
            frequence = Frequence.MENSUELLE;
        } else if (dates.size() >= 3
                   && ecarts.stream().allMatch(e -> e >= HEBDO_MIN && e <= HEBDO_MAX)) {
            frequence = Frequence.HEBDOMADAIRE;
        } else {
            return Optional.empty();
        }

        if (!montantStable(parJour.values(), dates.size())) return Optional.empty();

        LocalDate derniere = dates.get(dates.size() - 1);
        long retardMax = frequence == Frequence.MENSUELLE ? 40 : 10;
        if (ChronoUnit.DAYS.between(derniere, aujourdhui) > retardMax) return Optional.empty();

        TransactionBancaireDto reference = parJour.lastEntry().getValue();
        TypeOperation type = "CREDIT".equals(reference.getType())
            ? TypeOperation.CREDIT : TypeOperation.DEBIT;
        LocalDate prochaine = frequence == Frequence.MENSUELLE
            ? derniere.plusMonths(1) : derniere.plusWeeks(1);
        Integer jourDuMois = frequence == Frequence.MENSUELLE ? derniere.getDayOfMonth() : null;
        Categorie categorie = reference.getCategorieAuto() != null
            ? reference.getCategorieAuto()
            : (type == TypeOperation.CREDIT ? Categorie.REVENUS : Categorie.ABONNEMENTS);
        String libelle = reference.getLibelleAuto() != null
            ? reference.getLibelleAuto()
            : joliLibelle(motif.substring(motif.indexOf('|') + 1));

        return Optional.of(new AbonnementDetecteDto(
            motif, libelle, reference.getMontant(), type, frequence, jourDuMois,
            categorie, prochaine, dates, null));
    }

    private static boolean montantStable(Collection<TransactionBancaireDto> occurrences, int nombre) {
        BigDecimal min = null, max = null;
        for (TransactionBancaireDto t : occurrences) {
            BigDecimal m = t.getMontant();
            if (m == null || m.signum() == 0) return false;
            min = min == null ? m : min.min(m);
            max = max == null ? m : max.max(m);
        }
        BigDecimal ratio = max.divide(min, 4, RoundingMode.HALF_UP);
        return ratio.compareTo(nombre == 2 ? ECART_MAX_DEUX : ECART_MAX_PLUSIEURS) <= 0;
    }

    /** "netflix international" -> "Netflix International" (4 mots au plus). */
    static String joliLibelle(String tokens) {
        StringBuilder sb = new StringBuilder();
        String[] mots = tokens.split(" ");
        for (int i = 0; i < Math.min(mots.length, 4); i++) {
            if (mots[i].isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(mots[i].charAt(0))).append(mots[i].substring(1));
        }
        return sb.toString();
    }
}
