package fr.tlprice.controllers;

import fr.tlprice.banque.ConnexionBancaireService;
import fr.tlprice.banque.LignesBancairesService;
import fr.tlprice.banque.SynchronisationService;
import fr.tlprice.dto.BanqueDto;
import fr.tlprice.dto.StatutBanqueDto;
import fr.tlprice.dto.TransactionBancaireDto;
import fr.tlprice.entities.Compte;
import fr.tlprice.entities.LigneBancaire;
import fr.tlprice.services.UtilisateurCourantService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Connexion a la banque, synchronisation et transactions de l import. */
@RestController
@RequestMapping("/api/banque")
public class BanqueController {

    private static final Logger log = LoggerFactory.getLogger(BanqueController.class);

    private final ConnexionBancaireService connexion;
    private final LignesBancairesService lignes;
    private final SynchronisationService synchronisation;
    private final UtilisateurCourantService utilisateurCourant;

    public BanqueController(ConnexionBancaireService connexion, LignesBancairesService lignes,
                            SynchronisationService synchronisation,
                            UtilisateurCourantService utilisateurCourant) {
        this.connexion = connexion;
        this.lignes = lignes;
        this.synchronisation = synchronisation;
        this.utilisateurCourant = utilisateurCourant;
    }

    // ==================== Connexion ====================

    @GetMapping("/statut")
    public StatutBanqueDto statut() {
        return connexion.recupererStatut(utilisateurCourant.recuperer());
    }

    /** URL de retour a declarer dans l application Enable Banking de l utilisateur. */
    @GetMapping("/redirect-url")
    public Map<String, Object> redirectUrl() {
        String url = connexion.redirectUrlConfiguree();
        Map<String, Object> corps = new HashMap<>();
        corps.put("url", url == null ? "" : url);
        corps.put("locale", ConnexionBancaireService.urlLocale(url));
        corps.put("absente", url == null || url.isBlank());
        return corps;
    }

    /** Enregistre l Application ID + la cle privee .pem. */
    @PostMapping("/config")
    public StatutBanqueDto enregistrerConfig(@RequestParam("applicationId") String applicationId,
                                             @RequestParam("clePrivee") MultipartFile clePrivee) throws Exception {
        if (applicationId == null || applicationId.isBlank()) {
            throw new IllegalArgumentException("Application ID manquant");
        }
        if (clePrivee == null || clePrivee.isEmpty()) {
            throw new IllegalArgumentException("Fichier de cle privee manquant");
        }
        var utilisateur = utilisateurCourant.recuperer();
        connexion.enregistrerConfig(utilisateur, applicationId,
            new String(clePrivee.getBytes(), StandardCharsets.UTF_8));
        return connexion.recupererStatut(utilisateur);
    }

    @GetMapping("/banques")
    public List<BanqueDto> banques(@RequestParam(defaultValue = "FR") String pays) {
        return connexion.listerBanques(utilisateurCourant.recuperer(), pays.toUpperCase());
    }

    @PostMapping("/choisir")
    public StatutBanqueDto choisir(@RequestBody Map<String, String> corps) {
        if (corps.get("nom") == null || corps.get("pays") == null) {
            throw new IllegalArgumentException("Nom ou pays de la banque manquant");
        }
        var utilisateur = utilisateurCourant.recuperer();
        connexion.choisirBanque(utilisateur, corps.get("nom"), corps.get("pays"));
        return connexion.recupererStatut(utilisateur);
    }

    /** URL de la page d authentification de la banque. */
    @GetMapping("/connexion")
    public Map<String, String> demarrer() {
        return Map.of("url", connexion.demarrerAutorisation(utilisateurCourant.recuperer()));
    }

    /** Retour de la banque (code + state). Charge aussitot tout l historique. */
    @PostMapping("/callback")
    public StatutBanqueDto callback(@RequestBody Map<String, String> corps) {
        String code = corps.get("code");
        String state = corps.get("state");
        if (code == null || code.isBlank()) throw new IllegalStateException("Code d autorisation manquant");
        if (state == null || state.isBlank()) throw new IllegalStateException("State manquant");
        var utilisateur = utilisateurCourant.recuperer();
        connexion.finaliserConnexion(utilisateur, code, state);
        try {
            synchronisation.synchroniser(utilisateur, LignesBancairesService.JOURS_MAX);
        } catch (Exception e) {
            log.warn("Premiere synchronisation echouee : {}", e.getMessage());
        }
        return connexion.recupererStatut(utilisateur);
    }

    /** Retire une banque : ses comptes restent, en comptes manuels. */
    @DeleteMapping("/connexions/{id}")
    public StatutBanqueDto deconnecter(@PathVariable Long id) {
        var utilisateur = utilisateurCourant.recuperer();
        connexion.deconnecter(utilisateur, id);
        return connexion.recupererStatut(utilisateur);
    }

    // ==================== Synchronisation ====================

    /** Solde, transactions recentes, rapprochement, abonnements, historique. */
    @PostMapping("/synchroniser")
    public List<Compte> synchroniser() {
        return synchronisation.synchroniser(utilisateurCourant.recuperer());
    }

    // ==================== Transactions (import) ====================

    /** Transactions en cache : instantane, sans appel a la banque. */
    @GetMapping("/transactions")
    public List<TransactionBancaireDto> transactions(@RequestParam(defaultValue = "30") int jours) {
        return lignes.lister(utilisateurCourant.recuperer(), jours);
    }

    /** Recharge tout l historique depuis la banque (fait aussi chaque jour a midi). */
    @PostMapping("/transactions/actualiser")
    public Map<String, Integer> actualiser() {
        var utilisateur = utilisateurCourant.recuperer();
        synchronisation.synchroniser(utilisateur, LignesBancairesService.JOURS_MAX);
        return Map.of("lignes", lignes.lignes(utilisateur, LignesBancairesService.JOURS_MAX).size());
    }

    @PatchMapping("/transactions/{id}/ignoree")
    public Map<String, Boolean> ignorer(@PathVariable Long id, @RequestBody Map<String, Boolean> corps) {
        boolean ignoree = Boolean.TRUE.equals(corps.get("ignoree"));
        lignes.ignorer(utilisateurCourant.recuperer(), id, ignoree);
        return Map.of("ignoree", ignoree);
    }

    /** Lie une ligne a l operation ou a la depense creee depuis elle dans l import. */
    @PostMapping("/transactions/{id}/lien")
    public Map<String, Boolean> lier(@PathVariable Long id, @RequestBody Map<String, Object> corps) {
        LigneBancaire.Lien lien = LigneBancaire.Lien.valueOf(String.valueOf(corps.get("type")));
        Long cible = corps.get("cibleId") == null ? null : Long.valueOf(corps.get("cibleId").toString());
        lignes.lier(utilisateurCourant.recuperer(), id, lien, cible);
        return Map.of("lie", true);
    }
}
