package fr.tlprice.banque;

import com.fasterxml.jackson.databind.JsonNode;
import fr.tlprice.dto.BanqueDto;
import fr.tlprice.dto.StatutBanqueDto;
import fr.tlprice.entities.Compte;
import fr.tlprice.entities.ConfigBancaire;
import fr.tlprice.entities.ConnexionBancaire;
import fr.tlprice.entities.EtatAutorisation;
import fr.tlprice.entities.Utilisateur;
import fr.tlprice.repositories.CompteRepository;
import fr.tlprice.repositories.ConfigBancaireRepository;
import fr.tlprice.repositories.ConnexionBancaireRepository;
import fr.tlprice.repositories.EtatAutorisationRepository;
import fr.tlprice.services.ChiffrementService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;

/**
 * Mise en place et etat de la connexion a la banque : identifiants Enable
 * Banking, choix de la banque, autorisation DSP2 (aller-retour chez la
 * banque) et consentement de 90 jours.
 */
@Service
public class ConnexionBancaireService {

    private final ConfigBancaireRepository configRepository;
    private final CompteRepository compteRepository;
    private final ConnexionBancaireRepository connexionRepository;
    private final EtatAutorisationRepository etatRepository;
    private final ChiffrementService chiffrement;
    private final EnableBankingClient client;
    private final String redirectUrl;

    public ConnexionBancaireService(ConfigBancaireRepository configRepository,
                                    CompteRepository compteRepository,
                                    ConnexionBancaireRepository connexionRepository,
                                    EtatAutorisationRepository etatRepository,
                                    ChiffrementService chiffrement,
                                    EnableBankingClient client,
                                    @Value("${tlprice.redirect-url}") String redirectUrl) {
        this.configRepository = configRepository;
        this.compteRepository = compteRepository;
        this.connexionRepository = connexionRepository;
        this.etatRepository = etatRepository;
        this.chiffrement = chiffrement;
        this.client = client;
        this.redirectUrl = redirectUrl;
    }

    // ==================== Identifiants et banque ====================

    /** Valide et enregistre l Application ID + la cle privee (chiffree). */
    @Transactional
    public void enregistrerConfig(Utilisateur utilisateur, String applicationId, String pemClePrivee) {
        EnableBankingClient.parserClePrivee(pemClePrivee); // refus immediat si illisible
        ConfigBancaire config = configRepository.findByUtilisateur(utilisateur).orElseGet(() -> {
            ConfigBancaire c = new ConfigBancaire();
            c.setUtilisateur(utilisateur);
            return c;
        });
        config.setApplicationId(applicationId.trim());
        config.setClePriveeChiffree(chiffrement.chiffrer(pemClePrivee));
        configRepository.save(config);
        client.oublierCle(utilisateur);
    }

    @Transactional
    public void choisirBanque(Utilisateur utilisateur, String nom, String pays) {
        ConfigBancaire config = configObligatoire(utilisateur);
        config.setNomBanque(nom);
        config.setPaysBanque(pays);
        configRepository.save(config);
    }

    @Transactional(readOnly = true)
    public List<BanqueDto> listerBanques(Utilisateur utilisateur, String pays) {
        configObligatoire(utilisateur);
        JsonNode reponse = client.banques(utilisateur, pays);
        List<BanqueDto> banques = new ArrayList<>();
        if (reponse != null && reponse.get("aspsps") != null) {
            for (JsonNode b : reponse.get("aspsps")) {
                banques.add(new BanqueDto(b.path("name").asText(), b.path("country").asText(),
                    b.path("logo").asText(null)));
            }
        }
        banques.sort(Comparator.comparing(BanqueDto::getNom, String.CASE_INSENSITIVE_ORDER));
        return banques;
    }

    @Transactional(readOnly = true)
    public StatutBanqueDto recupererStatut(Utilisateur utilisateur) {
        Optional<ConfigBancaire> config = configRepository.findByUtilisateur(utilisateur);
        OffsetDateTime maintenant = OffsetDateTime.now(ZoneOffset.UTC);
        List<StatutBanqueDto.Connexion> liste = connexionRepository.findByUtilisateur(utilisateur).stream()
            .map(c -> new StatutBanqueDto.Connexion(c.getId(), c.getNomBanque(), c.getPaysBanque(),
                c.getValidUntil(), c.getValidUntil().isAfter(maintenant),
                compteRepository.findByConnexionId(c.getId()).size()))
            .toList();
        OffsetDateTime plusProche = liste.stream().filter(StatutBanqueDto.Connexion::valide)
            .map(StatutBanqueDto.Connexion::validUntil).min(OffsetDateTime::compareTo).orElse(null);
        return new StatutBanqueDto(
            config.isPresent(),
            config.map(ConfigBancaire::getApplicationId).orElse(null),
            config.map(ConfigBancaire::getNomBanque).orElse(null),
            config.map(ConfigBancaire::getPaysBanque).orElse(null),
            liste.stream().anyMatch(StatutBanqueDto.Connexion::valide),
            plusProche,
            liste);
    }

    /** Les connexions dont le consentement de 90 jours court encore. */
    @Transactional(readOnly = true)
    public List<ConnexionBancaire> connexionsValides(Utilisateur utilisateur) {
        OffsetDateTime maintenant = OffsetDateTime.now(ZoneOffset.UTC);
        return connexionRepository.findByUtilisateur(utilisateur).stream()
            .filter(c -> c.getValidUntil().isAfter(maintenant)).toList();
    }

    /** Retire une banque : ses comptes deviennent manuels, leur historique est garde. */
    @Transactional
    public void deconnecter(Utilisateur utilisateur, Long connexionId) {
        ConnexionBancaire c = connexionRepository.findByIdAndUtilisateur(connexionId, utilisateur)
            .orElseThrow(() -> new IllegalStateException("Connexion introuvable"));
        for (Compte compte : compteRepository.findByConnexionId(c.getId())) {
            compte.setConnexionId(null);
            compte.setUidBancaire(null);
            compteRepository.save(compte);
        }
        connexionRepository.delete(c);
    }

    // ==================== Autorisation DSP2 ====================

    /** Renvoie l URL de la page d authentification de la banque. */
    @Transactional
    public String demarrerAutorisation(Utilisateur utilisateur) {
        ConfigBancaire config = configObligatoire(utilisateur);
        if (config.getNomBanque() == null || config.getPaysBanque() == null) {
            throw new IllegalStateException("Choisis d abord ta banque dans la liste.");
        }
        // Verifie AVANT d envoyer l utilisateur chez sa banque : une fois
        // authentifie, il est trop tard pour corriger l URL de retour.
        String retour = verifierRedirectUrl();

        etatRepository.deleteByDateCreationBefore(OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(15));
        EtatAutorisation etat = new EtatAutorisation();
        etat.setState(UUID.randomUUID().toString());
        etat.setUtilisateur(utilisateur);
        etat.setDateCreation(OffsetDateTime.now(ZoneOffset.UTC));
        etatRepository.save(etat);

        Map<String, Object> corps = new HashMap<>();
        corps.put("access", Map.of("valid_until",
            OffsetDateTime.now(ZoneOffset.UTC).plusDays(90).toString()));
        corps.put("aspsp", Map.of("name", config.getNomBanque(), "country", config.getPaysBanque()));
        corps.put("state", etat.getState());
        corps.put("redirect_url", retour);
        corps.put("psu_type", "personal");

        JsonNode reponse = client.demarrerAutorisation(utilisateur, corps);
        if (reponse == null || reponse.get("url") == null) {
            throw new IllegalStateException("Reponse inattendue d Enable Banking : " + reponse);
        }
        return reponse.get("url").asText();
    }

    /** Echange le code recu au retour de la banque contre une session (90 jours). */
    @Transactional
    public void finaliserConnexion(Utilisateur utilisateur, String code, String state) {
        EtatAutorisation etat = etatRepository.findById(state)
            .orElseThrow(() -> new IllegalStateException(
                "Autorisation inconnue ou expiree. Relance la connexion a ta banque."));
        if (!etat.getUtilisateur().getId().equals(utilisateur.getId())) {
            throw new IllegalStateException("Cette autorisation ne correspond pas a ton compte.");
        }
        etatRepository.delete(etat);
        configObligatoire(utilisateur);

        JsonNode reponse = client.creerSession(utilisateur, code);
        if (reponse == null || reponse.get("session_id") == null) {
            throw new IllegalStateException("Creation de session echouee : " + reponse);
        }
        JsonNode comptes = reponse.get("accounts");
        if (comptes == null || !comptes.isArray() || comptes.isEmpty()) {
            throw new IllegalStateException(
                "Aucun compte accessible. As-tu bien fait l etape "
                + "\"Activate by linking accounts\" dans TON Control Panel Enable Banking ? "
                + "En mode restreint, seuls les comptes lies a ton application sont visibles.");
        }

        // Diagnostic : quels comptes la banque a partages (types seulement, pas d IBAN).
        java.util.List<String> types = new java.util.ArrayList<>();
        comptes.forEach(c -> types.add(c.path("cash_account_type").asText("?") + "/" + c.path("product").asText("")));
        org.slf4j.LoggerFactory.getLogger(ConnexionBancaireService.class)
            .info("Session bancaire : {} compte(s) partage(s) : {}", comptes.size(), types);

        OffsetDateTime validite = OffsetDateTime.now(ZoneOffset.UTC).plusDays(90);
        JsonNode acces = reponse.get("access");
        if (acces != null && acces.get("valid_until") != null) {
            validite = OffsetDateTime.parse(acces.get("valid_until").asText());
        }

        ConfigBancaire config = configObligatoire(utilisateur);
        // Une connexion par banque : se reconnecter a la meme banque la renouvelle.
        ConnexionBancaire connexion = connexionRepository
            .findFirstByUtilisateurAndNomBanque(utilisateur, config.getNomBanque())
            .orElseGet(() -> {
                ConnexionBancaire c = new ConnexionBancaire();
                c.setUtilisateur(utilisateur);
                c.setNomBanque(config.getNomBanque());
                c.setPaysBanque(config.getPaysBanque());
                return c;
            });
        connexion.setSessionId(reponse.get("session_id").asText());
        connexion.setValidUntil(validite);
        connexion.setDateConnexion(OffsetDateTime.now(ZoneOffset.UTC));
        connexion = connexionRepository.save(connexion);

        for (JsonNode compte : comptes) {
            rattacherCompte(utilisateur, connexion, compte);
        }
    }

    /**
     * Cree ou met a jour le compte tlprice correspondant a un compte partage
     * par la banque. On le reconnait a son IBAN, puis a son identifiant ;
     * a defaut, le premier compte courant deja relie a cette banque (cas du
     * compte unique d avant le multi-comptes). Un nom choisi par
     * l utilisateur n est jamais ecrase.
     */
    private void rattacherCompte(Utilisateur utilisateur, ConnexionBancaire connexion, JsonNode json) {
        String uid = json.path("uid").asText();
        String masque = masquer(json.path("account_id").path("iban").asText(null));
        Compte.Type type = switch (json.path("cash_account_type").asText("")) {
            case "SVGS" -> Compte.Type.EPARGNE;
            case "CACC", "TRAN", "CASH" -> Compte.Type.COURANT;
            default -> Compte.Type.AUTRE;
        };

        List<Compte> existants = compteRepository.findByUtilisateurOrderByOrdreAscIdAsc(utilisateur);
        Long connexionId = connexion.getId();
        Compte compte = existants.stream()
            .filter(c -> masque != null && masque.equals(c.getIbanMasque())).findFirst()
            .or(() -> existants.stream().filter(c -> uid.equals(c.getUidBancaire())).findFirst())
            .or(() -> existants.stream()
                .filter(c -> c.getIbanMasque() == null && connexionId.equals(c.getConnexionId())
                    && c.getType() == Compte.Type.COURANT && type == Compte.Type.COURANT)
                .findFirst())
            .orElseGet(() -> {
                Compte c = new Compte();
                c.setUtilisateur(utilisateur);
                c.setNom(nomCompte(json, type, masque));
                c.setType(type);
                c.setOrdre(existants.size());
                c.setPrincipal(existants.isEmpty());
                return c;
            });
        compte.setUidBancaire(uid);
        compte.setConnexionId(connexionId);
        compte.setBanque(connexion.getNomBanque());
        if (masque != null) compte.setIbanMasque(masque);
        compteRepository.save(compte);
    }

    static String nomCompte(JsonNode json, Compte.Type type, String masque) {
        for (String champ : new String[]{"name", "product", "details"}) {
            String v = json.path(champ).asText("");
            if (!v.isBlank()) return v.length() > 120 ? v.substring(0, 120) : v;
        }
        String base = type == Compte.Type.EPARGNE ? "Epargne" : "Compte courant";
        return masque != null ? base + " " + masque.substring(masque.length() - 4) : base;
    }

    /** « FR7615589569020438942524060 » -> « FR76 •••• 4060 ». */
    public static String masquer(String iban) {
        if (iban == null) return null;
        String i = iban.replace(" ", "");
        if (i.length() < 8) return null;
        return i.substring(0, 4) + " •••• " + i.substring(i.length() - 4);
    }

    // ==================== URL de retour ====================

    /**
     * L URL de retour doit etre celle du serveur, jamais celle du poste de
     * developpement : sinon la banque renverrait le telephone vers une page
     * morte apres authentification, sans que le serveur ne voie rien.
     */
    public String verifierRedirectUrl() {
        if (redirectUrl == null || redirectUrl.isBlank()) {
            throw new IllegalStateException(
                "L URL de renvoi bancaire n est pas configuree. Ajoute TLPRICE_REDIRECT_URL "
                + "dans le .env du serveur (ex : https://tondomaine.fr/banque/callback).");
        }
        if (urlLocale(redirectUrl)) {
            throw new IllegalStateException(
                "L URL de renvoi bancaire pointe vers " + redirectUrl + ", qui n est joignable "
                + "que depuis le poste de developpement. Corrige TLPRICE_REDIRECT_URL sur le serveur.");
        }
        return redirectUrl;
    }

    public static boolean urlLocale(String url) {
        if (url == null) return false;
        String u = url.toLowerCase();
        return u.contains("//localhost") || u.contains("//127.0.0.1")
            || u.contains("//0.0.0.0") || u.contains("//[::1]");
    }

    public String redirectUrlConfiguree() {
        return redirectUrl;
    }

    private ConfigBancaire configObligatoire(Utilisateur utilisateur) {
        return configRepository.findByUtilisateur(utilisateur)
            .orElseThrow(() -> new IllegalStateException(
                "Configure d abord tes identifiants Enable Banking "
                + "(Application ID + cle privee) dans l onglet Banque."));
    }
}
