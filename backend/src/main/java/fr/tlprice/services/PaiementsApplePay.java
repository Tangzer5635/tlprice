package fr.tlprice.services;


import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;

/**
 * Lecture du montant envoye par le Raccourci Apple Pay. Le rapprochement
 * avec les debits de la banque est fait par le moteur de rapprochement.
 */
public final class PaiementsApplePay {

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
}
