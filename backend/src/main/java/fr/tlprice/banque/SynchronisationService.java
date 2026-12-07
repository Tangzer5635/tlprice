package fr.tlprice.banque;

import fr.tlprice.entities.Compte;
import fr.tlprice.entities.ConnexionBancaire;
import fr.tlprice.entities.Parametres;
import fr.tlprice.entities.Utilisateur;
import fr.tlprice.rapprochement.RapprochementService;
import fr.tlprice.repositories.ConnexionBancaireRepository;
import fr.tlprice.repositories.ParametresRepository;
import fr.tlprice.services.DetectionAbonnementService;
import fr.tlprice.services.HistoriqueSoldeService;
import fr.tlprice.services.PushService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalTime;
import java.util.List;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

/**
 * Le cycle complet de mise a jour depuis la banque, dans le bon ordre :
 *
 *  1. le solde ;
 *  2. les transactions recentes (cache) ;
 *  3. le rapprochement : ce qui vient d etre debite quitte l attente, en
 *     meme temps que le solde — jamais compte deux fois ;
 *  4. la detection des nouveaux abonnements ;
 *  5. le point du jour dans l historique du solde.
 *
 * Lance a la demande (tirer pour rafraichir), avant chaque recap, et chaque
 * jour a midi pour recharger tout l historique de l import.
 */
@Service
public class SynchronisationService {

    private static final Logger log = LoggerFactory.getLogger(SynchronisationService.class);
    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    /** A chaque synchro, quelques semaines suffisent pour le rapprochement. */
    private static final int JOURS_SYNCHRO = 21;
    /** On previent une semaine avant l expiration du consentement de 90 jours. */
    private static final int JOURS_AVANT_EXPIRATION = 7;

    private final SoldeBancaireService solde;
    private final LignesBancairesService lignes;
    private final RapprochementService rapprochement;
    private final DetectionAbonnementService abonnements;
    private final HistoriqueSoldeService historique;
    private final ParametresRepository parametres;
    private final ConnexionBancaireRepository connexions;
    private final PushService push;
    private final VirementsInternesService virementsInternes;
    private final fr.tlprice.notifications.NotificationPaiementService notificationPaiement;
    private final OperationsEnCoursService enCours;

    public SynchronisationService(SoldeBancaireService solde, LignesBancairesService lignes,
                                  RapprochementService rapprochement, DetectionAbonnementService abonnements,
                                  HistoriqueSoldeService historique, ParametresRepository parametres,
                                  ConnexionBancaireRepository connexions, PushService push,
                                  VirementsInternesService virementsInternes,
                                  fr.tlprice.notifications.NotificationPaiementService notificationPaiement,
                                  OperationsEnCoursService enCours) {
        this.solde = solde;
        this.lignes = lignes;
        this.rapprochement = rapprochement;
        this.abonnements = abonnements;
        this.historique = historique;
        this.parametres = parametres;
        this.connexions = connexions;
        this.push = push;
        this.virementsInternes = virementsInternes;
        this.notificationPaiement = notificationPaiement;
        this.enCours = enCours;
    }

    /**
     * Le solde fait foi : s il echoue, la synchro echoue. Les etapes
     * suivantes sont des bonus et n empechent jamais de rendre le solde.
     */
    public List<Compte> synchroniser(Utilisateur utilisateur, int jours) {
        java.time.Instant debut = java.time.Instant.now();
        List<Compte> compte = solde.actualiser(utilisateur);
        etape("transactions", utilisateur, () -> lignes.rafraichir(utilisateur, jours));
        etape("rapprochement", utilisateur, () -> rapprochement.rapprocher(utilisateur));
        etape("virements internes", utilisateur, () -> virementsInternes.detecter(utilisateur));
        etape("operations en cours", utilisateur, () -> enCours.traiter(utilisateur));
        etape("notifications", utilisateur,
            () -> notificationPaiement.notifierLignes(utilisateur, lignes.nouvellesLibres(utilisateur, debut)));
        etape("abonnements", utilisateur, () -> notifierAbonnements(utilisateur));
        etape("historique", utilisateur, () -> historique.capturer(utilisateur));
        return compte;
    }

    public List<Compte> synchroniser(Utilisateur utilisateur) {
        return synchroniser(utilisateur, JOURS_SYNCHRO);
    }

    // ==================== Planification ====================

    /**
     * Toutes les heures de 6 h a 22 h (midi a son rechargement complet) :
     * synchro courte, pour etre prevenu vite des depenses passees hors Apple
     * Pay en magasin (achats en ligne, Revolut...). Au-dela des quatre acces
     * par jour que la DSP2 garantit sans toi, une banque peut refuser : la
     * synchro est alors simplement journalisee et retentee l heure suivante.
     */
    @Scheduled(cron = "0 0 6-11,13-22 * * *", zone = "Europe/Paris")
    public void synchroniserChaqueHeure() {
        for (Utilisateur u : utilisateursConnectes()) {
            try {
                synchroniser(u);
            } catch (Exception e) {
                log.warn("Synchro planifiee echouee pour {} : {}", u.getEmail(), e.getMessage());
            }
        }
    }

    /** Chaque jour a midi : tout l historique de l import est recharge. */
    @Scheduled(cron = "0 0 12 * * *", zone = "Europe/Paris")
    public void rechargementDeMidi() {
        for (Utilisateur u : utilisateursConnectes()) {
            try {
                synchroniser(u, LignesBancairesService.JOURS_MAX);
                log.info("Rechargement de midi fait pour {}", u.getEmail());
            } catch (Exception e) {
                log.warn("Rechargement de midi echoue pour {} : {}", u.getEmail(), e.getMessage());
            }
        }
    }

    /**
     * Toutes les heures a la demie : synchro des utilisateurs dont un recap
     * (push ou e-mail) part a l heure suivante, pour qu il annonce un chiffre
     * frais plutot que celui de la derniere ouverture de l app.
     */
    @Scheduled(cron = "0 30 * * * *", zone = "Europe/Paris")
    public void synchroniserAvantRecap() {
        int heureSuivante = (LocalTime.now(PARIS).getHour() + 1) % 24;
        for (Parametres p : parametres.findAll()) {
            boolean envoiPrevu = (p.isPushActif() && p.getHeureRecapPush() == heureSuivante)
                || (p.isAlertesEmail() && p.getHeureRecap() == heureSuivante);
            if (!envoiPrevu) continue;
            Utilisateur u = p.getUtilisateur();
            if (!utilisateursConnectes().contains(u)) continue;
            try {
                synchroniser(u);
            } catch (Exception e) {
                log.warn("Synchronisation avant recap echouee pour {} : {}", u.getEmail(), e.getMessage());
                push.envoyer(u, "Synchronisation impossible",
                    "Le solde n a pas pu etre rafraichi. Le montant affiche date de la "
                        + "derniere synchro reussie.", "/");
            }
        }
    }

    // ==================== Details ====================

    /**
     * Les utilisateurs qui ont au moins une banque au consentement valide.
     * Chaque connexion est verifiee au passage (alerte d expiration).
     */
    private java.util.Set<Utilisateur> utilisateursConnectes() {
        java.util.Set<Utilisateur> resultat = new java.util.LinkedHashSet<>();
        for (ConnexionBancaire c : connexions.findAll()) {
            if (consentementValide(c.getUtilisateur(), c)) resultat.add(c.getUtilisateur());
        }
        return resultat;
    }

    private void notifierAbonnements(Utilisateur utilisateur) {
        var ajoutes = abonnements.ajouterNouveaux(utilisateur);
        if (ajoutes.isEmpty()) return;
        String noms = String.join(", ", ajoutes.stream().map(a -> a.libelle()).limit(3).toList())
            + (ajoutes.size() > 3 ? "..." : "");
        push.envoyer(utilisateur,
            ajoutes.size() == 1 ? "Nouvel abonnement detecte" : ajoutes.size() + " abonnements detectes",
            noms + " : ajoute(s) au calendrier.", "/calendrier");
    }

    /**
     * L expiration du consentement de 90 jours est la panne la plus sournoise :
     * le solde se fige sans rien dire. On previent une semaine avant, et le
     * jour ou c est trop tard.
     */
    private boolean consentementValide(Utilisateur utilisateur, ConnexionBancaire connexion) {
        OffsetDateTime maintenant = OffsetDateTime.now(ZoneOffset.UTC);
        if (connexion.getValidUntil().isBefore(maintenant)) {
            if (LocalTime.now(PARIS).getHour() == 12) {
                push.envoyer(utilisateur, "Connexion " + connexion.getNomBanque() + " expiree",
                    "Le consentement de 90 jours est arrive a terme. Reconnecte ta banque "
                        + "pour que le solde reprenne sa mise a jour.", "/banque");
            }
            return false;
        }
        long joursRestants = ChronoUnit.DAYS.between(maintenant, connexion.getValidUntil());
        if (joursRestants == JOURS_AVANT_EXPIRATION && LocalTime.now(PARIS).getHour() == 12) {
            push.envoyer(utilisateur, "Connexion " + connexion.getNomBanque() + " a renouveler",
                "Ton consentement expire dans " + JOURS_AVANT_EXPIRATION
                    + " jours. Reglages > Reconnecter ma banque.", "/parametres");
        }
        return true;
    }

    private void etape(String nom, Utilisateur utilisateur, Runnable action) {
        try {
            action.run();
        } catch (Exception e) {
            log.warn("Synchro {} : etape {} echouee : {}", utilisateur.getEmail(), nom, e.getMessage());
        }
    }
}
