package fr.tlprice.services;

import fr.tlprice.dto.AlerteSoldeDto;
import fr.tlprice.entities.Transaction;
import fr.tlprice.entities.Utilisateur;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Notification envoyee juste apres un paiement Apple Pay : la depense est
 * dans le calendrier, et voici ce qu il reste vraiment.
 */
@Service
public class NotificationPaiementService {

    private static final Logger log = LoggerFactory.getLogger(NotificationPaiementService.class);
    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("d MMM", Locale.FRENCH);

    private final SoldeService soldeService;
    private final PushService pushService;

    public NotificationPaiementService(SoldeService soldeService, PushService pushService) {
        this.soldeService = soldeService;
        this.pushService = pushService;
    }

    /** Ce qu il reste aujourd hui et en fin de mois, une fois la depense comptee. */
    public record Reste(BigDecimal aujourdhui, BigDecimal finDeMois, LocalDate dateFinDeMois,
                        AlerteSoldeDto alerte) {
        public String texte() {
            StringBuilder sb = new StringBuilder("Il te reste ").append(fmt(aujourdhui))
                .append(" · fin du mois : ").append(fmt(finDeMois));
            if (alerte != null && alerte.isAlerte()) {
                sb.append("\nAttention : sous ton seuil le ")
                  .append(alerte.getDateMinimum().format(JOUR));
            }
            return sb.toString();
        }
    }

    public Reste calculerReste(Utilisateur utilisateur) {
        LocalDate aujourdhui = LocalDate.now(PARIS);
        LocalDate finDeMois = YearMonth.from(aujourdhui).atEndOfMonth();
        BigDecimal resteJour = soldeService.calculerSoldeProjete(utilisateur, aujourdhui).getSoldeProjete();
        BigDecimal resteMois = soldeService.calculerSoldeProjete(utilisateur, finDeMois).getSoldeProjete();
        return new Reste(resteJour, resteMois, finDeMois, soldeService.verifierSeuil(utilisateur));
    }

    /**
     * Calcule le reste et envoie la notification sur les appareils abonnes.
     * Ne fait jamais echouer l enregistrement du paiement.
     */
    public Reste notifier(Utilisateur utilisateur, Transaction t) {
        Reste reste = null;
        try {
            reste = calculerReste(utilisateur);
            String titre = t.getLibelle() + " · −" + fmt(t.getMontant());
            String corps = "Ajoute au calendrier. " + reste.texte();
            pushService.envoyer(utilisateur, titre, corps, "/calendrier");
        } catch (Exception e) {
            log.warn("Notification de paiement non envoyee : {}", e.getMessage());
        }
        return reste;
    }

    static String fmt(BigDecimal montant) {
        return String.format(Locale.FRENCH, "%,.2f €", montant).replace(' ', ' ');
    }
}
