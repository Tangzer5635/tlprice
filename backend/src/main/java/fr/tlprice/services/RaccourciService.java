package fr.tlprice.services;

import fr.tlprice.entities.*;
import fr.tlprice.repositories.CleRaccourciRepository;
import fr.tlprice.repositories.TransactionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;

/**
 * Paiements Apple Pay declares par le Raccourci iPhone.
 *
 * A chaque paiement sans contact, l automatisation « Transaction » de l app
 * Raccourcis envoie le montant et le commercant ici. La depense est creee
 * aussitot comme « pas encore debitee » : le solde projete et le calendrier
 * en tiennent compte trois jours avant que la banque ne l affiche.
 */
@Service
public class RaccourciService {

    private static final Logger log = LoggerFactory.getLogger(RaccourciService.class);
    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    private static final String PREFIXE = "tlp_";
    public static final String ORIGINE_APPLE_PAY = "APPLE_PAY";
    /** Un meme paiement recu deux fois dans ce delai n est compte qu une fois. */
    private static final Duration FENETRE_DOUBLON = Duration.ofMinutes(3);

    private final SecureRandom aleatoire = new SecureRandom();
    private final CleRaccourciRepository cleRepository;
    private final TransactionRepository transactionRepository;
    private final RegleRenommageService reglesService;
    private final fr.tlprice.comptes.ComptesService comptes;

    public RaccourciService(CleRaccourciRepository cleRepository,
                            TransactionRepository transactionRepository,
                            RegleRenommageService reglesService,
                            fr.tlprice.comptes.ComptesService comptes) {
        this.cleRepository = cleRepository;
        this.transactionRepository = transactionRepository;
        this.reglesService = reglesService;
        this.comptes = comptes;
    }

    // ==================== Cle personnelle ====================

    /** Cree (ou remplace) la cle. Elle n est renvoyee qu ici, en clair, une seule fois. */
    @Transactional
    public String genererCle(Utilisateur utilisateur) {
        byte[] octets = new byte[32];
        aleatoire.nextBytes(octets);
        String cle = PREFIXE + Base64.getUrlEncoder().withoutPadding().encodeToString(octets);

        CleRaccourci entite = cleRepository.findByUtilisateur(utilisateur).orElseGet(CleRaccourci::new);
        entite.setUtilisateur(utilisateur);
        entite.setEmpreinte(empreinte(cle));
        entite.setApercu(cle.substring(0, 10));
        entite.setDateCreation(Instant.now());
        entite.setDerniereUtilisation(null);
        cleRepository.save(entite);
        return cle;
    }

    @Transactional(readOnly = true)
    public Optional<CleRaccourci> statut(Utilisateur utilisateur) {
        return cleRepository.findByUtilisateur(utilisateur);
    }

    @Transactional
    public void revoquer(Utilisateur utilisateur) {
        cleRepository.findByUtilisateur(utilisateur).ifPresent(cleRepository::delete);
    }

    /** Retrouve le proprietaire d une cle presentee par le Raccourci. */
    @Transactional
    public Optional<Utilisateur> authentifier(String cle) {
        if (cle == null || !cle.startsWith(PREFIXE) || cle.length() > 100) return Optional.empty();
        return cleRepository.findByEmpreinte(empreinte(cle)).map(c -> {
            c.setDerniereUtilisation(Instant.now());
            return c.getUtilisateur();
        });
    }

    static String empreinte(String cle) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(cle.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(h);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Quand le dernier paiement Apple Pay est arrive (les lectures Siri ne comptent pas). */
    @Transactional(readOnly = true)
    public Optional<Instant> dernierPaiement(Utilisateur utilisateur) {
        return transactionRepository
            .findFirstByUtilisateurAndOrigineOrderByRecuLeDesc(utilisateur, ORIGINE_APPLE_PAY)
            .map(Transaction::getRecuLe);
    }

    // ==================== Paiement ====================

    /**
     * Cree la depense en attente. Le nom du commercant passe par les regles
     * de renommage apprises a l import : « CARREFOUR CITY » devient « Courses »
     * avec sa categorie si une regle existe.
     */
    /** La depense, et false si c etait un double envoi deja enregistre. */
    public record Resultat(Transaction transaction, boolean nouveau) {}

    @Transactional
    public Resultat enregistrerPaiement(Utilisateur utilisateur, Map<String, Object> corps) {
        BigDecimal montant = PaiementsApplePay.lireMontant(corps.get("montant"))
            .orElseThrow(() -> new IllegalArgumentException(
                "Montant illisible : " + corps.get("montant")));

        String marchand = texte(corps.get("marchand"));
        if (marchand == null) marchand = "Paiement Apple Pay";
        if (marchand.length() > 200) marchand = marchand.substring(0, 200);

        LocalDate date = LocalDate.now(PARIS);
        Instant maintenant = Instant.now();

        // L automatisation iOS se declenche parfois deux fois pour un meme paiement.
        final String nomRecu = marchand;
        Optional<Transaction> doublon = transactionRepository
            .findByUtilisateurAndDebiteeEnBanqueFalse(utilisateur).stream()
            .filter(t -> ORIGINE_APPLE_PAY.equals(t.getOrigine()))
            .filter(t -> t.getRecuLe() != null
                && Duration.between(t.getRecuLe(), maintenant).compareTo(FENETRE_DOUBLON) < 0)
            .filter(t -> t.getMontant().compareTo(montant) == 0
                && nomRecu.equalsIgnoreCase(t.getLibelleOrigine()))
            .findFirst();
        if (doublon.isPresent()) {
            log.info("Paiement Apple Pay en double ignore ({} {})", montant, marchand);
            return new Resultat(doublon.get(), false);
        }

        Transaction t = new Transaction();
        t.setUtilisateur(utilisateur);
        t.setMontant(montant);
        t.setType(TypeOperation.DEBIT);
        t.setDateOperation(date);
        t.setDebiteeEnBanque(false);
        t.setOrigine(ORIGINE_APPLE_PAY);
        t.setLibelleOrigine(marchand);
        t.setRecuLe(maintenant);
        // Le Raccourci peut envoyer le nom de la carte Wallet : carte Revolut -> compte Revolut.
        t.setCompteId(comptes.compteDeCarte(utilisateur, texte(corps.get("carte"))).getId());

        Optional<RegleRenommage> regle = reglesService.appliquer(utilisateur, marchand);
        t.setLibelle(regle.map(RegleRenommage::getLibelleFinal).orElse(marchand));
        final String nomMarchand = marchand;
        t.setCategorie(regle.map(RegleRenommage::getCategorie).orElseGet(() ->
            AbonnementsConnus.deviner(nomMarchand)
                .map(AbonnementsConnus::categorie).orElse(Categorie.AUTRE)));

        Transaction enregistree = transactionRepository.save(t);
        log.info("Paiement Apple Pay enregistre : {} {}", montant, t.getLibelle());
        return new Resultat(enregistree, true);
    }

    private static String texte(Object valeur) {
        if (valeur == null) return null;
        String s = valeur.toString().strip();
        return s.isEmpty() ? null : s;
    }
}
