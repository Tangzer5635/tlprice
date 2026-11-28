package fr.tlprice.notifications;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Mise en forme commune aux notifications (push et e-mail). */
public final class Formats {

    public static final DateTimeFormatter JOUR_LONG = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH);
    public static final DateTimeFormatter JOUR_COURT = DateTimeFormatter.ofPattern("d MMM", Locale.FRENCH);

    private Formats() {}

    /** « 1 234,56 € », avec une espace normale (les espaces fines passent mal en push). */
    public static String euros(BigDecimal montant) {
        if (montant == null) return "-";
        return String.format(Locale.FRENCH, "%,.2f €", montant).replace(' ', ' ');
    }

    public static String html(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
