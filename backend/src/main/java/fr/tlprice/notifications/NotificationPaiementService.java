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
    private final fr.tlprice.services.RegleRenommageService reglesService;
    private final fr.tlprice.services.BudgetService budgets;

    public NotificationPaiementService(SoldeService soldeService, PushService pushService,
                                       fr.tlprice.comptes.ComptesService comptes,
                                       fr.tlprice.services.RegleRenommageService reglesService,
                                       fr.tlprice.services.BudgetService budgets) {
        this.soldeService = soldeService;
        this.pushService = pushService;
        this.comptes = comptes;
        this.reglesService = reglesService;
        this.budgets = budgets;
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
    /**
     * Depenses vues a la synchro bancaire (Revolut, carte hors Apple Pay,
     * prelevement imprevu) : une notification par depense recente, ou un
     * resume au-dela de quatre. Les paiements Apple Pay deja notifies sont
     * lies a leur ligne avant cet appel et n arrivent donc pas ici.
     */
    public void notifierLignes(Utilisateur utilisateur, java.util.List<fr.tlprice.entities.LigneBancaire> lignes) {
        LocalDate recent = LocalDate.now(PARIS).minusDays(2);
        var depenses = lignes.stream()
            .filter(l -> l.getType() == fr.tlprice.entities.TypeOperation.DEBIT)
            .filter(l -> !l.getDateOperation().isBefore(recent))
            .toList();
        if (depenses.isEmpty()) return;
        try {
            boolean plusieurs = comptes.lister(utilisateur).size() > 1;
            if (depenses.size() > 4) {
                BigDecimal total = depenses.stream().map(fr.tlprice.entities.LigneBancaire::getMontant)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
                pushService.envoyer(utilisateur, depenses.size() + " nouvelles depenses · −" + Formats.euros(total),
                    calculerReste(utilisateur, null).texte(), "/import");
                return;
            }
            for (var l : depenses) {
                Reste reste = calculerReste(utilisateur, l.getCompteId());
                String compte = plusieurs ? " (" + comptes.resoudre(utilisateur, l.getCompteId()).getNom() + ")" : "";
                String nom = reglesService.appliquer(utilisateur, l.getLibelle())
                    .map(fr.tlprice.entities.RegleRenommage::getLibelleFinal).orElse(l.getLibelle());
                if (nom.length() > 40) nom = nom.substring(0, 40) + "…";
                pushService.envoyer(utilisateur, nom + " · −" + Formats.euros(l.getMontant()) + compte,
                    "Vu a la banque. " + reste.texte()
                        + budgets.alerte(utilisateur, categorieDe(utilisateur, l)).map(a -> "\n" + a).orElse(""),
                    "/import");
            }
        } catch (Exception e) {
            log.warn("Notification des depenses bancaires non envoyee : {}", e.getMessage());
        }
    }

    private fr.tlprice.entities.Categorie categorieDe(Utilisateur utilisateur, fr.tlprice.entities.LigneBancaire l) {
        return reglesService.appliquer(utilisateur, l.getLibelle())
            .map(fr.tlprice.entities.RegleRenommage::getCategorie)
            .orElseGet(() -> fr.tlprice.services.AbonnementsConnus.deviner(l.getLibelle())
                .map(fr.tlprice.services.AbonnementsConnus::categorie).orElse(null));
    }

    public Reste notifier(Utilisateur utilisateur, Transaction t) {
        return notifier(utilisateur, t, "Ajoute au calendrier. ");
    }

    /** Achats vus « en cours » a la banque (achats en ligne, Revolut...). */
    public void notifierEnCours(Utilisateur utilisateur, java.util.List<Transaction> nouvelles) {
        if (nouvelles.size() <= 3) {
            for (Transaction t : nouvelles) notifier(utilisateur, t, "En cours a la banque. ");
            return;
        }
        try {
            BigDecimal total = nouvelles.stream().map(Transaction::getMontant).reduce(BigDecimal.ZERO, BigDecimal::add);
            pushService.envoyer(utilisateur, nouvelles.size() + " depenses en cours · −" + Formats.euros(total),
                calculerReste(utilisateur, null).texte(), "/calendrier");
        } catch (Exception e) {
            log.warn("Notification des depenses en cours non envoyee : {}", e.getMessage());
        }
    }

    private Reste notifier(Utilisateur utilisateur, Transaction t, String prefixe) {
        Reste reste = null;
        try {
            reste = calculerReste(utilisateur, t.getCompteId());
            String compte = comptes.lister(utilisateur).size() > 1
                ? " (" + comptes.resoudre(utilisateur, t.getCompteId()).getNom() + ")" : "";
            String titre = t.getLibelle() + " · −" + Formats.euros(t.getMontant()) + compte;
            String corps = prefixe + reste.texte()
                + budgets.alerte(utilisateur, t.getCategorie()).map(a -> "\n" + a).orElse("");
            pushService.envoyer(utilisateur, titre, corps, "/calendrier");
        } catch (Exception e) {
            log.warn("Notification de paiement non envoyee : {}", e.getMessage());
        }
        return reste;
    }

    /** Le Raccourci a appele avec une bonne cle, mais le montant n a pas pu etre lu. */
    public void paiementIllisible(Utilisateur utilisateur) {
        try {
            pushService.envoyer(utilisateur, "Paiement Apple Pay non enregistre",
                "Le Raccourci a appele tlprice sans montant lisible. Verifie le champ montant du Raccourci.",
                "/parametres");
        } catch (Exception e) {
            log.warn("Alerte de paiement illisible non envoyee : {}", e.getMessage());
        }
    }
}
