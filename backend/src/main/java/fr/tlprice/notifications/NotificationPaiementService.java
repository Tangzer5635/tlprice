package fr.tlprice.notifications;

import fr.tlprice.entities.Transaction;
import fr.tlprice.entities.Utilisateur;
import fr.tlprice.services.PushService;
import fr.tlprice.services.SoldeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;

/**
 * Notification envoyee juste apres un paiement Apple Pay : la depense est
 * dans le calendrier, et voici ce qu il reste vraiment.
 */
@Service
public class NotificationPaiementService {

    private static final Logger log = LoggerFactory.getLogger(NotificationPaiementService.class);
    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");

    private final SoldeService soldeService;
    private final PushService pushService;

    public NotificationPaiementService(SoldeService soldeService, PushService pushService) {
        this.soldeService = soldeService;
        this.pushService = pushService;
    }

    /** Ce qu il reste aujourd hui et en fin de mois, une fois la depense comptee. */
    public record Reste(BigDecimal aujourdhui, BigDecimal finDeMois, LocalDate dateFinDeMois) {
        public String texte() {
            return "Il te reste " + Formats.euros(aujourdhui) + " · fin du mois : " + Formats.euros(finDeMois);
        }
    }

    public Reste calculerReste(Utilisateur utilisateur) {
        LocalDate aujourdhui = LocalDate.now(PARIS);
        LocalDate finDeMois = YearMonth.from(aujourdhui).atEndOfMonth();
        return new Reste(
            soldeService.calculerSoldeProjete(utilisateur, aujourdhui).getSoldeProjete(),
            soldeService.calculerSoldeProjete(utilisateur, finDeMois).getSoldeProjete(),
            finDeMois);
    }

    /**
     * Calcule le reste et envoie la notification sur les appareils abonnes.
     * Ne fait jamais echouer l enregistrement du paiement.
     */
    public Reste notifier(Utilisateur utilisateur, Transaction t) {
        Reste reste = null;
        try {
            reste = calculerReste(utilisateur);
            String titre = t.getLibelle() + " · −" + Formats.euros(t.getMontant());
            String corps = "Ajoute au calendrier. " + reste.texte();
            pushService.envoyer(utilisateur, titre, corps, "/calendrier");
        } catch (Exception e) {
            log.warn("Notification de paiement non envoyee : {}", e.getMessage());
        }
        return reste;
    }
}
