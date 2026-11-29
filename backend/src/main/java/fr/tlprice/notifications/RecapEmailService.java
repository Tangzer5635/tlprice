package fr.tlprice.notifications;

import fr.tlprice.dto.SoldeProjeteDto;
import fr.tlprice.entities.ConfigSmtp;
import fr.tlprice.entities.Parametres;
import fr.tlprice.entities.Utilisateur;
import fr.tlprice.repositories.ParametresRepository;
import fr.tlprice.services.SmtpUtilisateurService;
import fr.tlprice.services.SoldeService;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;

/**
 * Recap quotidien par e-mail, a l heure choisie par chaque utilisateur
 * (Europe/Paris). SMTP de l utilisateur s il en a configure un, sinon
 * celui du serveur.
 */
@Service
public class RecapEmailService {

    private static final Logger log = LoggerFactory.getLogger(RecapEmailService.class);
    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");

    private final ParametresRepository parametres;
    private final SoldeService solde;
    private final SmtpUtilisateurService smtp;
    private final JavaMailSender senderGlobal;
    private final String expediteurGlobal;
    private final String motDePasseGlobal;

    public RecapEmailService(ParametresRepository parametres, SoldeService solde, SmtpUtilisateurService smtp,
                             @Autowired(required = false) JavaMailSender senderGlobal,
                             @Value("${tlprice.mail.from:}") String expediteurGlobal,
                             @Value("${spring.mail.password:}") String motDePasseGlobal) {
        this.parametres = parametres;
        this.solde = solde;
        this.smtp = smtp;
        this.senderGlobal = senderGlobal;
        this.expediteurGlobal = expediteurGlobal;
        this.motDePasseGlobal = motDePasseGlobal;
    }

    public boolean disponible(Utilisateur utilisateur) {
        return smtp.chercher(utilisateur).isPresent()
            || (senderGlobal != null && expediteurGlobal != null && !expediteurGlobal.isBlank()
                && motDePasseGlobal != null && !motDePasseGlobal.isBlank());
    }

    /** Bouton « envoyer un test » des reglages : renvoie un message lisible. */
    public String envoyerTest(Utilisateur utilisateur) {
        if (!disponible(utilisateur)) return "Configure d abord ton SMTP dans les reglages.";
        String destinataire = destinataire(solde.parametres(utilisateur), utilisateur);
        try {
            envoyer(utilisateur, destinataire);
            return "Recap envoye a " + destinataire;
        } catch (MailAuthenticationException e) {
            log.error("Auth SMTP echouee", e);
            return "Authentification SMTP refusee. Verifie ton nom d utilisateur et ton mot de passe. "
                + "Pour Gmail il faut un mot de passe d application (16 caracteres).";
        } catch (Exception e) {
            log.error("Echec envoi mail a {}", destinataire, e);
            return "Envoi echoue : " + e.getMessage();
        }
    }

    /** Chaque heure pile : envoie aux utilisateurs dont c est l heure, une fois par jour. */
    @Scheduled(cron = "0 0 * * * *", zone = "Europe/Paris")
    public void envoisDeLHeure() {
        int heure = LocalTime.now(PARIS).getHour();
        LocalDate aujourdhui = LocalDate.now(PARIS);
        for (Parametres p : parametres.findByAlertesEmailTrue()) {
            if (p.getHeureRecap() != heure || aujourdhui.equals(p.getDernierRecap())) continue;
            Utilisateur u = p.getUtilisateur();
            if (!disponible(u)) continue;
            String destinataire = destinataire(p, u);
            try {
                envoyer(u, destinataire);
                p.setDernierRecap(aujourdhui);
                parametres.save(p);
            } catch (Exception e) {
                log.warn("Echec recap pour {} : {}", destinataire, e.getMessage());
            }
        }
    }

    private static String destinataire(Parametres p, Utilisateur u) {
        return p.getEmail() != null && !p.getEmail().isBlank() ? p.getEmail() : u.getEmail();
    }

    private void envoyer(Utilisateur utilisateur, String destinataire) throws Exception {
        Optional<ConfigSmtp> configPerso = smtp.chercher(utilisateur);
        JavaMailSender sender;
        String expediteur;
        if (configPerso.isPresent()) {
            ConfigSmtp c = configPerso.get();
            sender = smtp.construireSender(c);
            expediteur = c.getExpediteur() != null && !c.getExpediteur().isBlank()
                ? c.getExpediteur() : c.getUsername();
        } else {
            sender = senderGlobal;
            expediteur = expediteurGlobal;
        }

        LocalDate aujourdhui = LocalDate.now(PARIS);
        SoldeProjeteDto projection = solde.calculerSoldeProjete(utilisateur, aujourdhui.plusDays(7));

        MimeMessage mime = sender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(mime, false, "UTF-8");
        helper.setFrom(expediteur);
        helper.setTo(destinataire);
        helper.setSubject("tlprice · " + Formats.euros(projection.getSoldeProjete()) + " projetes a 7 jours");
        helper.setText(GabaritRecapEmail.construire(projection, aujourdhui), true);
        sender.send(mime);
    }
}
