package fr.tlprice.notifications;

import fr.tlprice.dto.MouvementDto;
import fr.tlprice.dto.SoldeProjeteDto;
import fr.tlprice.entities.*;
import fr.tlprice.repositories.AbonnementPushRepository;
import fr.tlprice.repositories.ParametresRepository;
import fr.tlprice.repositories.TransactionRepository;
import fr.tlprice.services.EcheanceService;
import fr.tlprice.services.PushService;
import fr.tlprice.services.SoldeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Notification quotidienne des mouvements du jour, sur chaque appareil a
 * sa propre heure (l iPhone a midi, l ordinateur a 22h).
 */
@Service
public class RecapPushService {

    private static final Logger log = LoggerFactory.getLogger(RecapPushService.class);
    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");

    private final ParametresRepository parametres;
    private final AbonnementPushRepository appareils;
    private final PushService push;
    private final SoldeService solde;
    private final EcheanceService echeances;
    private final TransactionRepository transactions;

    public RecapPushService(ParametresRepository parametres, AbonnementPushRepository appareils,
                            PushService push, SoldeService solde, EcheanceService echeances,
                            TransactionRepository transactions) {
        this.parametres = parametres;
        this.appareils = appareils;
        this.push = push;
        this.solde = solde;
        this.echeances = echeances;
        this.transactions = transactions;
    }

    /**
     * Chaque heure pile. Un appareil sans heure propre suit celle du compte.
     * La journee est marquee meme sans envoi (rien aujourd hui), sinon on
     * retenterait a chaque heure suivante.
     */
    @Scheduled(cron = "0 0 * * * *", zone = "Europe/Paris")
    public void envoisDeLHeure() {
        if (!push.disponible()) return;
        int heure = LocalTime.now(PARIS).getHour();
        LocalDate aujourdhui = LocalDate.now(PARIS);
        for (Parametres p : parametres.findByPushActifTrue()) {
            Utilisateur u = p.getUtilisateur();
            List<AbonnementPush> cibles = appareils.findByUtilisateur(u).stream()
                .filter(a -> a.heureEffective(p.getHeureRecapPush()) == heure)
                .filter(a -> !aujourdhui.equals(a.getDernierPush()))
                .toList();
            if (cibles.isEmpty()) continue;
            try {
                envoyerJournee(u, p.isPushSiVide(), cibles);
                cibles.forEach(a -> a.setDernierPush(aujourdhui));
                appareils.saveAll(cibles);
            } catch (Exception e) {
                log.warn("Echec push quotidien pour {} : {}", u.getEmail(), e.getMessage());
            }
        }
    }

    /** Bouton « envoyer un test » des reglages. */
    public String envoyerTest(Utilisateur utilisateur) {
        if (!push.disponible()) return "Le push n est pas configure sur ce serveur (cles VAPID absentes).";
        if (!push.abonne(utilisateur)) return "Aucun appareil abonne. Active les notifications sur ton iPhone d abord.";
        return envoyerJournee(utilisateur, true, appareils.findByUtilisateur(utilisateur))
            ? "Notification envoyee. Si rien n arrive, verifie que l app est ajoutee a l ecran d accueil."
            : "Envoi refuse par le service de push. Reabonne cet appareil.";
    }

    /** Renvoie faux si rien n a ete envoye (journee vide et pas d envoi « meme si vide »). */
    private boolean envoyerJournee(Utilisateur u, boolean memeSiVide, List<AbonnementPush> cibles) {
        LocalDate aujourdhui = LocalDate.now(PARIS);
        List<MouvementDto> duJour = mouvementsDuJour(u, aujourdhui);
        if (duJour.isEmpty() && !memeSiVide) return false;
        SoldeProjeteDto dans7j = solde.calculerSoldeProjete(u, aujourdhui.plusDays(7));
        return push.envoyerA(cibles, titre(duJour), corps(duJour, dans7j), "/", "tlprice-jour") > 0;
    }

    static String titre(List<MouvementDto> duJour) {
        BigDecimal debits = BigDecimal.ZERO, credits = BigDecimal.ZERO;
        for (MouvementDto m : duJour) {
            if (m.getType() == TypeOperation.DEBIT) debits = debits.add(m.getMontant());
            else credits = credits.add(m.getMontant());
        }
        if (duJour.isEmpty()) return "Rien aujourd hui";
        if (debits.signum() > 0 && credits.signum() > 0) {
            return Formats.euros(debits) + " preleves, " + Formats.euros(credits) + " recus";
        }
        if (debits.signum() > 0) {
            return duJour.size() + (duJour.size() > 1 ? " prelevements" : " prelevement")
                + " · " + Formats.euros(debits);
        }
        return "Credit de " + Formats.euros(credits);
    }

    static String corps(List<MouvementDto> duJour, SoldeProjeteDto dans7j) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < duJour.size(); i++) {
            if (i == 3) {
                int reste = duJour.size() - 3;
                sb.append(" · +").append(reste).append(reste > 1 ? " autres" : " autre");
                break;
            }
            MouvementDto m = duJour.get(i);
            if (i > 0) sb.append(" · ");
            sb.append(m.getType() == TypeOperation.CREDIT ? "+ " : "− ").append(m.getLibelle());
        }
        if (sb.length() > 0) sb.append('\n');
        return sb.append("Projete a 7 jours : ").append(Formats.euros(dans7j.getSoldeProjete())).toString();
    }

    /**
     * Echeances du jour + depenses du jour pas encore debitees. Lu en direct :
     * la projection demarre au lendemain de la derniere synchro et masquerait
     * la journee.
     */
    private List<MouvementDto> mouvementsDuJour(Utilisateur u, LocalDate jour) {
        List<MouvementDto> liste = new ArrayList<>(echeances.genererEcheances(u, jour, jour));
        for (Transaction t : transactions.findByUtilisateurAndDebiteeEnBanqueFalse(u)) {
            if (t.getDateOperation().equals(jour)) {
                liste.add(new MouvementDto(t.getDateOperation(), t.getLibelle(), t.getMontant(),
                    t.getType(), t.getCategorie(), "TRANSACTION", null, null));
            }
        }
        liste.sort(Comparator.comparing(MouvementDto::getDate));
        return liste;
    }
}
