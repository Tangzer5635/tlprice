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
import java.util.function.Consumer;

/**
 * Repere, dans l historique bancaire, les mouvements qui reviennent a
 * intervalle regulier : abonnements, prelevements, salaire.
 *
 * Logique pure, sans base ni reseau, pour rester testable :
 *  1. on regroupe les transactions de meme sens dont les libelles partagent
 *     l essentiel de leurs mots, puis on separe les montants eloignes ;
 *  2. une serie est mensuelle si chaque ecart entre deux occurrences tombe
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
        return detecter(transactions, aujourdhui, trace -> {});
    }

    /**
     * Meme detection, en racontant a {@code trace} le sort de chaque serie :
     * sert au diagnostic quand un abonnement evident n est pas reconnu.
     */
    public static List<AbonnementDetecteDto> detecter(List<TransactionBancaireDto> transactions,
                                                      LocalDate aujourdhui,
                                                      Consumer<String> trace) {
        List<AbonnementDetecteDto> resultat = new ArrayList<>();
        for (Groupe groupe : regrouper(transactions)) {
            for (List<TransactionBancaireDto> serie : separerParMontant(groupe.membres)) {
                BigDecimal montant = serie.get(serie.size() - 1).getMontant();
                String motif = groupe.type + "|" + String.join(" ", groupe.tokens)
                    + "|" + montant.setScale(0, RoundingMode.HALF_UP).toPlainString();
                analyser(motif, serie, aujourdhui, trace).ifPresent(resultat::add);
            }
        }
        resultat.sort(Comparator.comparing(AbonnementDetecteDto::prochaineDate));
        return resultat;
    }

    /** Partie « mots du marchand » d un motif TYPE|tokens|montant. */
    static String tokensDuMotif(String motif) {
        return motif.split("\\|")[1];
    }

    /** Transactions de meme sens dont les libelles se ressemblent. */
    static final class Groupe {
        final String type;
        /** Mots communs a tous les membres : le nom du marchand, sans les references. */
        List<String> tokens;
        final List<TransactionBancaireDto> membres = new ArrayList<>();

        Groupe(String type, List<String> tokens) {
            this.type = type;
            this.tokens = tokens;
        }
    }

    /**
     * Les banques glissent dans le libelle des references qui changent a
     * chaque echeance (numero de mandat, d echeance, de facture) :
     * « PRLV SEPA FREE MOBILE FMABCD ECH/051126 ». Un regroupement a
     * l identique ne verrait donc jamais deux fois le meme abonnement.
     * On rapproche plutot les libelles qui partagent l essentiel de leurs mots.
     */
    static List<Groupe> regrouper(List<TransactionBancaireDto> transactions) {
        List<Groupe> groupes = new ArrayList<>();
        for (TransactionBancaireDto t : transactions) {
            if (t.getMontant() == null || t.getMontant().signum() == 0
                || t.getDate() == null || t.getDate().isBlank()) continue;
            String source = t.getLibelleAuto() != null ? t.getLibelleAuto() : t.getLibelle();
            List<String> tokens = NormalisationLibelle.tokens(source);
            if (tokens.isEmpty()) continue;
            String type = "CREDIT".equals(t.getType()) ? "CREDIT" : "DEBIT";

            Groupe meilleur = null;
            int meilleurScore = 0;
            for (Groupe g : groupes) {
                if (!g.type.equals(type)) continue;
                int communs = (int) tokens.stream().filter(g.tokens::contains).count();
                int plusPetit = Math.min(tokens.size(), g.tokens.size());
                boolean proche = communs >= Math.min(2, plusPetit) && communs * 2 >= plusPetit;
                if (proche && communs > meilleurScore) {
                    meilleur = g;
                    meilleurScore = communs;
                }
            }
            if (meilleur == null) {
                meilleur = new Groupe(type, new ArrayList<>(tokens));
                groupes.add(meilleur);
            } else {
                meilleur.tokens.retainAll(tokens);
            }
            meilleur.membres.add(t);
        }
        return groupes;
    }

    /**
     * Un meme marchand peut porter plusieurs abonnements (deux offres Apple,
     * l assurance auto et l assurance habitation) : on separe les montants
     * eloignes de plus de 15 %. Chaque serie est rendue dans l ordre des dates.
     */
    static List<List<TransactionBancaireDto>> separerParMontant(List<TransactionBancaireDto> membres) {
        List<TransactionBancaireDto> tries = new ArrayList<>(membres);
        tries.sort(Comparator.comparing(TransactionBancaireDto::getMontant));
        List<List<TransactionBancaireDto>> series = new ArrayList<>();
        List<TransactionBancaireDto> courante = null;
        BigDecimal plancher = null;
        for (TransactionBancaireDto t : tries) {
            if (courante == null
                || t.getMontant().compareTo(plancher.multiply(ECART_MAX_PLUSIEURS)) > 0) {
                courante = new ArrayList<>();
                series.add(courante);
                plancher = t.getMontant();
            }
            courante.add(t);
        }
        for (List<TransactionBancaireDto> serie : series) {
            serie.sort(Comparator.comparing(TransactionBancaireDto::getDate));
        }
        return series;
    }

    private static Optional<AbonnementDetecteDto> analyser(String motif,
                                                           List<TransactionBancaireDto> serie,
                                                           LocalDate aujourdhui,
                                                           Consumer<String> trace) {
        // Une occurrence par jour : deux debits identiques le meme jour ne font pas un rythme.
        TreeMap<LocalDate, TransactionBancaireDto> parJour = new TreeMap<>();
        for (TransactionBancaireDto t : serie) {
            parJour.putIfAbsent(LocalDate.parse(t.getDate()), t);
        }
        if (parJour.size() < 2) return Optional.empty();

        List<LocalDate> dates = new ArrayList<>(parJour.keySet());
        List<Long> ecarts = new ArrayList<>();
        for (int i = 1; i < dates.size(); i++) {
            ecarts.add(ChronoUnit.DAYS.between(dates.get(i - 1), dates.get(i)));
        }
        String resume = motif + " dates=" + dates + " montants="
            + parJour.values().stream().map(t -> t.getMontant().toPlainString()).toList();

        Frequence frequence;
        if (ecarts.stream().allMatch(e -> e >= MENSUEL_MIN && e <= MENSUEL_MAX)) {
            frequence = Frequence.MENSUELLE;
        } else if (dates.size() >= 3
                   && ecarts.stream().allMatch(e -> e >= HEBDO_MIN && e <= HEBDO_MAX)) {
            frequence = Frequence.HEBDOMADAIRE;
        } else {
            trace.accept("rejete (rythme " + ecarts + ") " + resume);
            return Optional.empty();
        }

        if (!montantStable(parJour.values(), dates.size())) {
            trace.accept("rejete (montant variable) " + resume);
            return Optional.empty();
        }

        LocalDate derniere = dates.get(dates.size() - 1);
        long retardMax = frequence == Frequence.MENSUELLE ? 40 : 10;
        if (ChronoUnit.DAYS.between(derniere, aujourdhui) > retardMax) {
            trace.accept("rejete (plus d occurrence recente) " + resume);
            return Optional.empty();
        }
        trace.accept("retenu " + frequence + " " + resume);

        TransactionBancaireDto reference = parJour.lastEntry().getValue();
        TypeOperation type = "CREDIT".equals(reference.getType())
            ? TypeOperation.CREDIT : TypeOperation.DEBIT;
        LocalDate prochaine = frequence == Frequence.MENSUELLE
            ? derniere.plusMonths(1) : derniere.plusWeeks(1);
        Integer jourDuMois = frequence == Frequence.MENSUELLE ? derniere.getDayOfMonth() : null;
        Categorie categorie = reference.getCategorieAuto() != null
            ? reference.getCategorieAuto()
            : (type == TypeOperation.CREDIT ? Categorie.REVENUS
                : AbonnementsConnus.categorie(AbonnementsConnus.deviner(reference.getLibelle()).orElse(null)));
        String libelle = reference.getLibelleAuto() != null
            ? reference.getLibelleAuto()
            : joliLibelle(tokensDuMotif(motif));

        return Optional.of(new AbonnementDetecteDto(
            motif, libelle, reference.getMontant(), type, frequence, jourDuMois,
            categorie, prochaine, dates, null, reference.getCompteId()));
    }

    private static boolean montantStable(Collection<TransactionBancaireDto> occurrences, int nombre) {
        BigDecimal min = null, max = null;
        for (TransactionBancaireDto t : occurrences) {
            BigDecimal m = t.getMontant();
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
        return sb.length() > 0 ? sb.toString() : "Abonnement";
    }
}
