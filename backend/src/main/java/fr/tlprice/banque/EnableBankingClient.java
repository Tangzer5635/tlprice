package fr.tlprice.banque;

import com.fasterxml.jackson.databind.JsonNode;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import fr.tlprice.entities.ConfigBancaire;
import fr.tlprice.entities.Utilisateur;
import fr.tlprice.repositories.ConfigBancaireRepository;
import fr.tlprice.services.ChiffrementService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Acces HTTP a l API Enable Banking, et rien d autre : signature des
 * requetes et appels bruts. Aucune regle metier ici.
 *
 * Chaque utilisateur a sa propre application Enable Banking (Application ID
 * + cle privee) : chaque appel est signe avec LES identifiants de CET
 * utilisateur, par un JWT RS256.
 *
 * Transactionnel en lecture : la cle privee chiffree est stockee en « large
 * object » PostgreSQL, qui ne se lit qu a l interieur d une transaction.
 */
@Component
@Transactional(readOnly = true)
public class EnableBankingClient {

    /** Garde-fou contre une banque qui renverrait sans fin une continuation_key. */
    private static final int PAGES_MAX = 30;

    private final ConfigBancaireRepository configRepository;
    private final ChiffrementService chiffrement;
    private final RestClient http;

    /** Cles privees deja dechiffrees et parsees, par id utilisateur. */
    private final Map<Long, PrivateKey> cacheCles = new ConcurrentHashMap<>();

    public EnableBankingClient(ConfigBancaireRepository configRepository,
                               ChiffrementService chiffrement,
                               @Value("${tlprice.enablebanking.base-url}") String baseUrl) {
        this.configRepository = configRepository;
        this.chiffrement = chiffrement;
        this.http = RestClient.builder().baseUrl(baseUrl).build();
    }

    /** Liste brute des banques d un pays. */
    public JsonNode banques(Utilisateur utilisateur, String pays) {
        return http.get().uri("/aspsps?country={pays}", pays)
            .header("Authorization", jeton(utilisateur))
            .retrieve().body(JsonNode.class);
    }

    /** Demarre une autorisation : renvoie la reponse contenant l URL de la banque. */
    public JsonNode demarrerAutorisation(Utilisateur utilisateur, Map<String, Object> corps) {
        return http.post().uri("/auth")
            .header("Authorization", jeton(utilisateur))
            .body(corps).retrieve().body(JsonNode.class);
    }

    /** Echange le code de retour de la banque contre une session. */
    public JsonNode creerSession(Utilisateur utilisateur, String code) {
        return http.post().uri("/sessions")
            .header("Authorization", jeton(utilisateur))
            .body(Map.of("code", code)).retrieve().body(JsonNode.class);
    }

    /** Details d un compte : nom, produit, IBAN, type (courant / epargne). */
    public JsonNode detailsCompte(Utilisateur utilisateur, String compteUid) {
        return http.get().uri("/accounts/{uid}/details", compteUid)
            .header("Authorization", jeton(utilisateur))
            .retrieve().body(JsonNode.class);
    }

    /** Soldes du compte (plusieurs types : ITAV, XPCD, CLBD...). */
    public JsonNode soldes(Utilisateur utilisateur, String compteUid) {
        return http.get().uri("/accounts/{uid}/balances", compteUid)
            .header("Authorization", jeton(utilisateur))
            .retrieve().body(JsonNode.class);
    }

    /**
     * Transactions comptabilisees (BOOK) entre deux dates. Enable Banking
     * pagine par centaines : on suit continuation_key jusqu au bout.
     */
    public List<JsonNode> transactions(Utilisateur utilisateur, String compteUid,
                                       LocalDate depuis, LocalDate jusqua) {
        return transactions(utilisateur, compteUid, depuis, jusqua, "BOOK");
    }

    /** @param statut BOOK (comptabilisees) ou PDNG (en cours) */
    public List<JsonNode> transactions(Utilisateur utilisateur, String compteUid,
                                       LocalDate depuis, LocalDate jusqua, String statut) {
        List<JsonNode> toutes = new ArrayList<>();
        String continuation = null;
        for (int page = 0; page < PAGES_MAX; page++) {
            final String cle = continuation;
            JsonNode reponse = http.get()
                .uri(u -> {
                    u.path("/accounts/{uid}/transactions")
                        .queryParam("date_from", depuis.toString())
                        .queryParam("date_to", jusqua.toString())
                        .queryParam("transaction_status", statut);
                    if (cle != null) u.queryParam("continuation_key", cle);
                    return u.build(compteUid);
                })
                .header("Authorization", jeton(utilisateur))
                .retrieve().body(JsonNode.class);
            if (reponse == null) break;
            if (reponse.get("transactions") != null) reponse.get("transactions").forEach(toutes::add);
            continuation = reponse.path("continuation_key").asText(null);
            if (continuation == null || continuation.isBlank()) break;
        }
        return toutes;
    }

    /** A appeler quand l utilisateur change sa cle privee. */
    public void oublierCle(Utilisateur utilisateur) {
        cacheCles.remove(utilisateur.getId());
    }

    // ==================== Signature ====================

    private String jeton(Utilisateur utilisateur) {
        ConfigBancaire config = configRepository.findByUtilisateur(utilisateur)
            .orElseThrow(() -> new IllegalStateException(
                "Configure d abord tes identifiants Enable Banking "
                + "(Application ID + cle privee) dans l onglet Banque."));
        try {
            PrivateKey cle = cacheCles.computeIfAbsent(utilisateur.getId(),
                id -> parserClePrivee(chiffrement.dechiffrer(config.getClePriveeChiffree())));
            Date maintenant = new Date();
            JWSHeader entete = new JWSHeader.Builder(JWSAlgorithm.RS256)
                .type(JOSEObjectType.JWT).keyID(config.getApplicationId()).build();
            JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer("enablebanking.com").audience("api.enablebanking.com")
                .issueTime(maintenant)
                .expirationTime(new Date(maintenant.getTime() + 3600_000L))
                .build();
            SignedJWT jwt = new SignedJWT(entete, claims);
            jwt.sign(new RSASSASigner(cle));
            return "Bearer " + jwt.serialize();
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Signature du JWT Enable Banking impossible", e);
        }
    }

    /** Lit une cle privee PKCS#8 au format PEM ; message clair sinon. */
    public static PrivateKey parserClePrivee(String pem) {
        if (pem.contains("BEGIN RSA PRIVATE KEY")) {
            throw new IllegalStateException(
                "Cle au format PKCS#1 non supporte. Convertis-la avec : "
                + "openssl pkcs8 -topk8 -nocrypt -in cle.pem -out cle-pkcs8.pem");
        }
        try {
            String contenu = pem.replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "").replaceAll("\\s", "");
            return KeyFactory.getInstance("RSA")
                .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(contenu)));
        } catch (Exception e) {
            throw new IllegalStateException(
                "Cle privee illisible. Verifie que c est bien le fichier .pem "
                + "telecharge lors de la creation de ton application Enable Banking.", e);
        }
    }
}
