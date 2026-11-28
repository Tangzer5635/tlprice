package fr.tlprice.services;

import fr.tlprice.dto.TransactionBancaireDto;
import fr.tlprice.entities.Transaction;
import fr.tlprice.entities.TypeOperation;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Logique pure (sans base ni reseau) autour des paiements Apple Pay :
 * lecture du montant envoye par le Raccourci, et rapprochement avec les
 * debits de la banque.
 */
public final class PaiementsApplePay {

    /** La banque comptabilise un paiement carte entre la veille et une semaine apres. */
    static final int JOURS_AVANT = 1;
    static final int JOURS_APRES = 7;

    private PaiementsApplePay() {}

    /**
     * Le Raccourci envoie le montant tel qu iOS l affiche, selon la langue
     * et la region du telephone : « 12,50 € », « €12.50 », « 1 234,56 € »,
     * « -12,50 » ou un simple nombre. On garde les chiffres et le dernier
     * separateur decimal.
     */
    public static Optional<BigDecimal> lireMontant(Object brut) {
        if (brut == null) return Optional.empty();
        if (brut instanceof Number n) {
            return valide(new BigDecimal(n.toString()).abs());
        }
        String texte = brut.toString().replaceAll("[^0-9,.]", "");
        if (texte.isEmpty()) return Optional.empty();

        int virgule = texte.lastIndexOf(',');
        int point = texte.lastIndexOf('.');
        int separateur = Math.max(virgule, point);
        String entier, decimales;
        // Un separateur suivi de 1 ou 2 chiffres est decimal ; suivi de 3,
        // c est un separateur de milliers (« 1,234 » en anglais).
        if (separateur >= 0 && texte.length() - separateur - 1 <= 2) {
            entier = texte.substring(0, separateur).replaceAll("[,.]", "");
            decimales = texte.substring(separateur + 1);
        } else {
            entier = texte.replaceAll("[,.]", "");
            decimales = "";
        }
        if (entier.isEmpty()) entier = "0";
        try {
            return valide(new BigDecimal(decimales.isEmpty() ? entier : entier + "." + decimales));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    private static Optional<BigDecimal> valide(BigDecimal montant) {
        BigDecimal m = montant.setScale(2, RoundingMode.HALF_UP);
        // Plafond de bon sens : un montant aberrant vient d une erreur de lecture.
        if (m.signum() <= 0 || m.compareTo(new BigDecimal("100000")) > 0) return Optional.empty();
        return Optional.of(m);
    }

    /**
     * Associe chaque depense en attente au debit bancaire qui la concretise :
     * meme montant, debit date entre la veille et sept jours apres l achat.
     * Un debit bancaire ne sert qu une fois ; a egalite, on prend le plus
     * proche de la date d achat. Les plus anciennes depenses passent d abord.
     *
     * @return id de la transaction -> date du debit bancaire
     */
    public static Map<Long, LocalDate> rapprocher(List<Transaction> enAttente,
                                                   List<TransactionBancaireDto> banque) {
        List<Transaction> depenses = new ArrayList<>(enAttente.stream()
            .filter(t -> t.getType() == TypeOperation.DEBIT && !t.isDebiteeEnBanque())
            .toList());
        depenses.sort(Comparator.comparing(Transaction::getDateOperation)
            .thenComparing(Transaction::getId, Comparator.nullsLast(Comparator.naturalOrder())));

        List<TransactionBancaireDto> debits = banque.stream()
            .filter(b -> !"CREDIT".equals(b.getType()) && b.getMontant() != null
                && b.getDate() != null && !b.getDate().isBlank())
            .toList();
        Set<Integer> utilises = new HashSet<>();
        Map<Long, LocalDate> resultat = new LinkedHashMap<>();

        for (Transaction t : depenses) {
            int meilleur = -1;
            long meilleurEcart = Long.MAX_VALUE;
            for (int i = 0; i < debits.size(); i++) {
                if (utilises.contains(i)) continue;
                TransactionBancaireDto b = debits.get(i);
                if (b.getMontant().compareTo(t.getMontant()) != 0) continue;
                long ecart = ChronoUnit.DAYS.between(t.getDateOperation(), LocalDate.parse(b.getDate()));
                if (ecart < -JOURS_AVANT || ecart > JOURS_APRES) continue;
                if (Math.abs(ecart) < meilleurEcart) {
                    meilleur = i;
                    meilleurEcart = Math.abs(ecart);
                }
            }
            if (meilleur >= 0) {
                utilises.add(meilleur);
                resultat.put(t.getId(), LocalDate.parse(debits.get(meilleur).getDate()));
            }
        }
        return resultat;
    }
}
