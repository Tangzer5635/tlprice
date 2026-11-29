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
    private final fr.tlprice.comptes.ComptesService comptes;

    public NotificationPaiementService(SoldeService soldeService, PushService pushService,
                                       fr.tlprice.comptes.ComptesService comptes) {
        this.soldeService = soldeService;
        this.pushService = pushService;
        this.comptes = comptes;
    }

    /** Ce qu il reste aujourd hui et en fin de mois, une fois la depense comptee. */
    public record Reste(BigDecimal aujourdhui, BigDecimal finDeMois, LocalDate dateFinDeMois) {
        public String texte() {
            return "Il te reste " + Formats.euros(aujourdhui) + " · fin du mois : " + Formats.euros(finDeMois);
        }
    }

    /** Ce qu il reste sur le compte de la depense (le principal si elle n en a pas). */
    public Reste calculerReste(Utilisateur utilisateur, Long compteId) {
        LocalDate aujourdhui = LocalDate.now(PARIS);
        LocalDate finDeMois = YearMonth.from(aujourdhui).atEndOfMonth();
        Long id = comptes.resoudre(utilisateur, compteId).getId();
        return new Reste(
            soldeService.calculerSoldeProjete(utilisateur, aujourdhui, null, id).getSoldeProjete(),
            soldeService.calculerSoldeProjete(utilisateur, finDeMois, null, id).getSoldeProjete(),
            finDeMois);
    }

    /**
     * Calcule le reste et envoie la notification sur les appareils abonnes.
     * Ne fait jamais echouer l enregistrement du paiement.
     */
    public Reste notifier(Utilisateur utilisateur, Transaction t) {
        Reste reste = null;
        try {
            reste = calculerReste(utilisateur, t.getCompteId());
            String compte = comptes.lister(utilisateur).size() > 1
                ? " (" + comptes.resoudre(utilisateur, t.getCompteId()).getNom() + ")" : "";
            String titre = t.getLibelle() + " · −" + Formats.euros(t.getMontant()) + compte;
            String corps = "Ajoute au calendrier. " + reste.texte();
            pushService.envoyer(utilisateur, titre, corps, "/calendrier");
        } catch (Exception e) {
            log.warn("Notification de paiement non envoyee : {}", e.getMessage());
        }
        return reste;
    }
}
