package fr.tlprice.controllers;

import fr.tlprice.dto.ConfigSmtpDto;
import fr.tlprice.dto.ConfigSmtpEntreeDto;
import fr.tlprice.dto.ParametresDto;
import fr.tlprice.entities.Parametres;
import fr.tlprice.notifications.RecapEmailService;
import fr.tlprice.services.SmtpUtilisateurService;
import fr.tlprice.services.SoldeService;
import fr.tlprice.services.UtilisateurCourantService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/parametres")
public class ParametresController {

    private final SoldeService soldeService;
    private final RecapEmailService recapEmail;
    private final SmtpUtilisateurService smtp;
    private final UtilisateurCourantService utilisateurCourant;

    public ParametresController(SoldeService soldeService,
                                RecapEmailService recapEmail,
                                SmtpUtilisateurService smtp,
                                UtilisateurCourantService utilisateurCourant) {
        this.soldeService = soldeService;
        this.recapEmail = recapEmail;
        this.smtp = smtp;
        this.utilisateurCourant = utilisateurCourant;
    }

    @GetMapping
    public Parametres recuperer() {
        return soldeService.parametres(utilisateurCourant.recuperer());
    }

    @PutMapping
    public Parametres modifier(@RequestBody @Valid ParametresDto dto) {
        return soldeService.majParametres(utilisateurCourant.recuperer(), dto);
    }

    @PostMapping("/test-email")
    public Map<String, String> testerEmail() {
        return Map.of("statut", recapEmail.envoyerTest(utilisateurCourant.recuperer()));
    }

    @GetMapping("/mail-disponible")
    public Map<String, Boolean> mailDisponible() {
        return Map.of("disponible",
            recapEmail.disponible(utilisateurCourant.recuperer()));
    }

    // ------------ Configuration SMTP par utilisateur ------------

    @GetMapping("/smtp")
    public ConfigSmtpDto lireSmtp() {
        return smtp.lire(utilisateurCourant.recuperer());
    }

    @PutMapping("/smtp")
    public ConfigSmtpDto enregistrerSmtp(@RequestBody @jakarta.validation.Valid ConfigSmtpEntreeDto dto) {
        return smtp.enregistrer(utilisateurCourant.recuperer(), dto);
    }

    @DeleteMapping("/smtp")
    public Map<String, Boolean> supprimerSmtp() {
        smtp.supprimer(utilisateurCourant.recuperer());
        return Map.of("supprime", true);
    }
}
