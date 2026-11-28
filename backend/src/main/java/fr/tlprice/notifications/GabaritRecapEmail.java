package fr.tlprice.notifications;

import fr.tlprice.dto.MouvementDto;
import fr.tlprice.dto.SoldeProjeteDto;
import fr.tlprice.entities.TypeOperation;

import java.time.LocalDate;

/**
 * Le HTML du recap e-mail, aux couleurs du theme sombre de tlprice.
 * Tableaux et styles en ligne : c est ce que les clients mail affichent
 * de facon fiable.
 */
final class GabaritRecapEmail {

    private GabaritRecapEmail() {}

    /** Palette figee, calquee sur le theme sombre du site. */
    private static final String BRUME = "#0f1613";
    private static final String PAPIER = "#182320";
    private static final String ENCRE = "#e7ede9";
    private static final String ENCRE_DOUCE = "#92a19b";
    private static final String FILET = "#2a3733";
    private static final String CREDIT = "#4dbf90";
    private static final String DEBIT = "#e8735f";
    private static final String ALERTE_FOND = "#2e1c18";
    private static final String POLICE = "Archivo, -apple-system, BlinkMacSystemFont, \"Segoe UI\", sans-serif";
    private static final String POLICE_MONO = "\"IBM Plex Mono\", ui-monospace, Menlo, Consolas, monospace";

    static String construire(SoldeProjeteDto projection, LocalDate aujourdhui) {
        StringBuilder sb = new StringBuilder();
        sb.append("<!DOCTYPE html>\n<html lang=\"fr\"><head><meta charset=\"UTF-8\">")
          .append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
          .append("<title>tlprice</title></head>")
          .append("<body style=\"margin:0;padding:0;background:").append(BRUME)
          .append(";font-family:").append(POLICE).append(";color:").append(ENCRE).append(";\">");

        // Wrapper
        sb.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" ")
          .append("style=\"background:").append(BRUME).append(";padding:32px 16px;\">")
          .append("<tr><td align=\"center\">")
          .append("<table role=\"presentation\" width=\"600\" cellpadding=\"0\" cellspacing=\"0\" ")
          .append("style=\"max-width:600px;width:100%;\">");

        // Header : marque
        sb.append("<tr><td style=\"padding:0 8px 24px;\">")
          .append("<span style=\"font-size:26px;font-weight:800;letter-spacing:-0.02em;color:")
          .append(ENCRE).append(";\">tlprice<span style=\"color:").append(CREDIT)
          .append(";\">·</span></span>")
          .append("<span style=\"float:right;font-size:12px;color:").append(ENCRE_DOUCE)
          .append(";text-transform:uppercase;letter-spacing:0.08em;padding-top:10px;\">")
          .append(aujourdhui.format(Formats.JOUR_LONG)).append("</span></td></tr>");

        // Hero : solde projete
        boolean negatif = projection.getSoldeProjete().signum() < 0;
        sb.append("<tr><td style=\"background:").append(PAPIER)
          .append(";border-radius:16px;padding:32px 24px;\">")
          .append("<p style=\"margin:0 0 4px;font-size:12px;text-transform:uppercase;")
          .append("letter-spacing:0.08em;color:").append(ENCRE_DOUCE)
          .append(";font-weight:600;\">Solde projete a 7 jours</p>")
          .append("<p style=\"margin:0 0 20px;font-size:44px;font-weight:600;color:")
          .append(negatif ? DEBIT : CREDIT).append(";font-family:").append(POLICE_MONO)
          .append(";letter-spacing:-0.03em;\">").append(Formats.euros(projection.getSoldeProjete()))
          .append("</p>")
          .append("<p style=\"margin:0;font-size:14px;color:").append(ENCRE_DOUCE).append(";\">")
          .append("Solde banque : <strong style=\"color:").append(ENCRE).append(";\">")
          .append(Formats.euros(projection.getSoldeReel())).append("</strong> au ")
          .append(projection.getDateMaj().format(Formats.JOUR_COURT))
          .append("<br><span style=\"font-family:").append(POLICE_MONO).append(";color:")
          .append(CREDIT).append(";\">+ ").append(Formats.euros(projection.getTotalCredits())).append("</span>")
          .append("&nbsp;&nbsp;<span style=\"font-family:").append(POLICE_MONO).append(";color:")
          .append(DEBIT).append(";\">− ").append(Formats.euros(projection.getTotalDebits())).append("</span></p>")
          .append("</td></tr>");

        // Mouvements a venir
        sb.append("<tr><td style=\"padding-top:24px;\">")
          .append("<h2 style=\"font-size:17px;font-weight:800;margin:0 0 12px;color:")
          .append(ENCRE).append(";\">D ici la semaine prochaine</h2>");

        if (projection.getMouvements().isEmpty()) {
            sb.append("<p style=\"color:").append(ENCRE_DOUCE)
              .append(";font-style:italic;font-size:14px;margin:0;\">")
              .append("Aucun mouvement prevu cette semaine.</p>");
        } else {
            sb.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\">");
            for (MouvementDto m : projection.getMouvements()) {
                String couleur = m.getType() == TypeOperation.CREDIT ? CREDIT : DEBIT;
                String signe = m.getType() == TypeOperation.CREDIT ? "+" : "−";
                sb.append("<tr><td style=\"padding:12px 0;border-bottom:1px solid ").append(FILET)
                  .append(";\"><table role=\"presentation\" width=\"100%\"><tr>")
                  .append("<td width=\"70\" style=\"font-family:").append(POLICE_MONO)
                  .append(";font-size:13px;color:").append(ENCRE_DOUCE).append(";vertical-align:middle;\">")
                  .append(m.getDate().format(Formats.JOUR_COURT)).append("</td>")
                  .append("<td width=\"3\" style=\"background:").append(couleur)
                  .append(";padding:0;\">&nbsp;</td>")
                  .append("<td style=\"padding-left:14px;font-size:14px;vertical-align:middle;color:")
                  .append(ENCRE).append(";\">").append(Formats.html(m.getLibelle())).append("</td>")
                  .append("<td align=\"right\" style=\"font-family:").append(POLICE_MONO)
                  .append(";color:").append(couleur).append(";font-size:14px;white-space:nowrap;")
                  .append("vertical-align:middle;\">").append(signe).append(" ")
                  .append(Formats.euros(m.getMontant())).append("</td>")
                  .append("</tr></table></td></tr>");
            }
            sb.append("</table>");
        }
        sb.append("</td></tr>");

        // Footer
        sb.append("<tr><td style=\"padding-top:32px;text-align:center;font-size:12px;color:")
          .append(ENCRE_DOUCE)
          .append(";\">Envoye par tlprice · <span style=\"color:").append(CREDIT).append(";\">·</span>")
          .append("</td></tr>");

        sb.append("</table></td></tr></table></body></html>");
        return sb.toString();
    }
}
