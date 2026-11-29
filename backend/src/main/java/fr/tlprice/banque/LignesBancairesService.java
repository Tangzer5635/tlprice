package fr.tlprice.banque;

import com.fasterxml.jackson.databind.JsonNode;
import fr.tlprice.comptes.ComptesService;
import fr.tlprice.dto.TransactionBancaireDto;
import fr.tlprice.entities.*;
import fr.tlprice.repositories.CompteRepository;
import fr.tlprice.repositories.LigneBancaireRepository;
import fr.tlprice.repositories.OperationRecurrenteRepository;
import fr.tlprice.repositories.TransactionRepository;
import fr.tlprice.services.AbonnementsConnus;
import fr.tlprice.services.NormalisationLibelle;
import fr.tlprice.services.RegleRenommageService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Transactions bancaires gardees en cache (table ligne_bancaire).
 *
 * rafraichir() est le seul point qui interroge la banque ; tout le reste de
 * l application (import, rapprochement, detection d abonnements) lit le
 * cache.
 */
@Service
public class LignesBancairesService {

    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    /** Historique maximum accessible via Enable Banking. */
    public static final int JOURS_MAX = 90;

    private final ConnexionBancaireService connexions;
    private final EnableBankingClient client;
    private final LigneBancaireRepository lignes;
    private final TransactionRepository transactions;
    private final OperationRecurrenteRepository operations;
    private final RegleRenommageService regles;
    private final CompteRepository comptes;
    private final ComptesService comptesService;

    public LignesBancairesService(ConnexionBancaireService connexions, EnableBankingClient client,
                                  LigneBancaireRepository lignes, TransactionRepository transactions,
                                  OperationRecurrenteRepository operations, RegleRenommageService regles,
                                  CompteRepository comptes, ComptesService comptesService) {
        this.connexions = connexions;
        this.client = client;
        this.lignes = lignes;
        this.transactions = transactions;
        this.operations = operations;
        this.regles = regles;
        this.comptes = comptes;
        this.comptesService = comptesService;
    }

    // ==================== Rafraichissement ====================

    /**
     * Recupere les transactions des derniers jours aupres de la banque et
     * met le cache a jour. Les liens deja etablis sont conserves.
     *
     * @return nombre de nouvelles lignes
     */
    @Transactional
    public int rafraichir(Utilisateur utilisateur, int jours) {
        // Date du jour vue par la banque (UTC) : juste apres minuit a Paris,
        // demander « jusqu a aujourd hui » heure de Paris serait une date
        // future pour elle, et certaines banques refusent alors la requete.
        LocalDate jusqua = LocalDate.now(java.time.ZoneOffset.UTC);
        LocalDate depuis = jusqua.minusDays(Math.min(jours, JOURS_MAX));
        int nouvelles = 0;
        RuntimeException derniere = null;
        for (ConnexionBancaire cx : connexions.connexionsValides(utilisateur)) {
            for (Compte compte : comptes.findByConnexionId(cx.getId())) {
                if (compte.getUidBancaire() == null || !compte.isActif()) continue;
                try {
                    nouvelles += enregistrer(compte,
                        convertir(utilisateur, client.transactions(utilisateur, compte.getUidBancaire(), depuis, jusqua)));
                } catch (RuntimeException e) {
                    derniere = e;
                }
            }
        }
        if (nouvelles == 0 && derniere != null) throw derniere;
        return nouvelles;
    }

    /** Met le cache d un compte a jour ; les liens deja etablis sont conserves. */
    private int enregistrer(Compte compte, List<LigneBancaire> recues) {
        if (recues.isEmpty()) return 0;
        Map<String, LigneBancaire> existantes = lignes
            .findByCompteIdAndReferenceIn(compte.getId(), recues.stream().map(LigneBancaire::getReference).toList())
            .stream().collect(Collectors.toMap(LigneBancaire::getReference, Function.identity()));
        int nouvelles = 0;
        for (LigneBancaire recue : recues) {
            LigneBancaire cible = existantes.get(recue.getReference());
            if (cible == null) {
                recue.setCompteId(compte.getId());
                lignes.save(recue);
                nouvelles++;
            } else {
                // La banque peut corriger un libelle ou une date de valeur.
                cible.setLibelle(recue.getLibelle());
                cible.setMontant(recue.getMontant());
                cible.setDateOperation(recue.getDateOperation());
                lignes.save(cible);
            }
        }
        return nouvelles;
    }

    /** Transforme la reponse de la banque en lignes, avec une reference stable. */
    static List<LigneBancaire> convertir(Utilisateur utilisateur, List<JsonNode> brutes) {
        List<LigneBancaire> resultat = new ArrayList<>();
        Map<String, Integer> occurrences = new HashMap<>();
        Instant maintenant = Instant.now();
        for (JsonNode t : brutes) {
            String montantTexte = t.path("transaction_amount").path("amount").asText(null);
            String date = t.path("booking_date").asText(
                t.path("value_date").asText(t.path("transaction_date").asText("")));
            if (montantTexte == null || date.isBlank()) continue;

            LigneBancaire l = new LigneBancaire();
            l.setUtilisateur(utilisateur);
            l.setMontant(new BigDecimal(montantTexte).abs());
            l.setType("CRDT".equals(t.path("credit_debit_indicator").asText(""))
                ? TypeOperation.CREDIT : TypeOperation.DEBIT);
            l.setDateOperation(LocalDate.parse(date.substring(0, 10)));
            String libelle = extraireLibelle(t);
            l.setLibelle(libelle.length() > 500 ? libelle.substring(0, 500) : libelle);
            l.setRecueLe(maintenant);

            String reference = t.path("entry_reference").asText(t.path("transaction_id").asText(""));
            if (reference.isBlank()) {
                // Sans identifiant bancaire : empreinte du contenu, numerotee pour
                // distinguer deux achats identiques le meme jour.
                String base = empreinte(date + "|" + l.getMontant() + "|" + l.getType() + "|" + libelle);
                int n = occurrences.merge(base, 1, Integer::sum);
                reference = "h:" + base + "#" + n;
            }
            l.setReference(reference.length() > 200 ? reference.substring(0, 200) : reference);
            resultat.add(l);
        }
        return resultat;
    }

    static String extraireLibelle(JsonNode t) {
        JsonNode remise = t.get("remittance_information");
        if (remise != null && remise.isArray() && !remise.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (JsonNode ligne : remise) {
                if (sb.length() > 0) sb.append(' ');
                sb.append(ligne.asText(""));
            }
            String r = sb.toString().trim();
            if (!r.isEmpty()) return r;
        }
        String creancier = t.path("creditor").path("name").asText(null);
        if (creancier != null && !creancier.isBlank()) return creancier;
        String debiteur = t.path("debtor").path("name").asText(null);
        if (debiteur != null && !debiteur.isBlank()) return debiteur;
        return "Sans libelle";
    }

    private static String empreinte(String texte) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-1").digest(texte.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(h, 0, 12);
        } catch (Exception e) {
            return Integer.toHexString(texte.hashCode());
        }
    }

    // ==================== Lecture ====================

    @Transactional(readOnly = true)
    public List<LigneBancaire> lignes(Utilisateur utilisateur, int jours) {
        return lignes.findByUtilisateurAndDateOperationGreaterThanEqualOrderByDateOperationDesc(
            utilisateur, LocalDate.now(PARIS).minusDays(Math.min(jours, JOURS_MAX)));
    }

    /** Lignes enrichies pour l ecran Import (et la detection d abonnements). */
    @Transactional(readOnly = true)
    public List<TransactionBancaireDto> lister(Utilisateur utilisateur, int jours) {
        List<Transaction> ponctuelles = transactions.findByUtilisateurOrderByDateOperationDesc(utilisateur);
        List<OperationRecurrente> actives = operations.findByUtilisateurAndActiveTrue(utilisateur);
        List<RegleRenommage> reglesApprises = regles.lister(utilisateur);
        long principalId = comptesService.principal(utilisateur).getId();

        List<TransactionBancaireDto> resultat = new ArrayList<>();
        for (LigneBancaire l : lignes(utilisateur, jours)) {
            RegleRenommage regle = reglesApprises.stream()
                .filter(r -> NormalisationLibelle.matche(r.getMotif(), l.getLibelle()))
                .findFirst().orElse(null);
            boolean interne = l.getLien() == LigneBancaire.Lien.VIREMENT_INTERNE;
            String nomAbonnement = l.getType() == TypeOperation.DEBIT && !interne
                ? AbonnementsConnus.deviner(l.getLibelle()).orElse(null) : null;
            resultat.add(new TransactionBancaireDto(
                l.getId(), l.getReference(), l.getDateOperation().toString(), l.getLibelle(),
                regle != null ? regle.getLibelleFinal() : null,
                regle != null ? regle.getCategorie()
                    : nomAbonnement != null ? AbonnementsConnus.categorie(nomAbonnement) : null,
                regle != null ? regle.getId() : null,
                l.getLien() != null || equivalentExiste(l, ponctuelles, actives, principalId),
                l.isIgnoree(), l.getMontant(), l.getType().name(), nomAbonnement, l.getCompteId(), interne));
        }
        return resultat;
    }

    /**
     * Pour les lignes anterieures au moteur de rapprochement : une depense
     * du meme jour et du meme montant, ou une mensualite tombant ce jour-la,
     * signale que la ligne est deja connue.
     */
    private static boolean equivalentExiste(LigneBancaire l, List<Transaction> ponctuelles,
                                            List<OperationRecurrente> actives, long principalId) {
        boolean ponctuelle = ponctuelles.stream().anyMatch(p ->
            ComptesService.effectif(p.getCompteId(), principalId) == l.getCompteId()
                && p.getDateOperation().equals(l.getDateOperation()) && p.getType() == l.getType()
                && p.getMontant().compareTo(l.getMontant()) == 0);
        return ponctuelle || actives.stream().anyMatch(o ->
            ComptesService.effectif(o.getCompteId(), principalId) == l.getCompteId()
                && o.getType() == l.getType() && o.getMontant().compareTo(l.getMontant()) == 0
                && o.getFrequence() == Frequence.MENSUELLE && o.getJourDuMois() != null
                && o.getJourDuMois() == l.getDateOperation().getDayOfMonth());
    }

    /** Lignes recues depuis l instant donne et restees libres apres rapprochement. */
    @Transactional(readOnly = true)
    public List<LigneBancaire> nouvellesLibres(Utilisateur utilisateur, java.time.Instant depuis) {
        return lignes.findByUtilisateurAndRecueLeGreaterThanEqualAndLienIsNullAndIgnoreeFalse(utilisateur, depuis);
    }

    // ==================== Actions de l import ====================

    @Transactional
    public void ignorer(Utilisateur utilisateur, Long id, boolean ignoree) {
        LigneBancaire l = lignes.findByIdAndUtilisateur(id, utilisateur)
            .orElseThrow(() -> new IllegalStateException("Ligne bancaire introuvable"));
        l.setIgnoree(ignoree);
        lignes.save(l);
    }

    /** Lie une ligne a ce qui a ete cree a partir d elle depuis l import. */
    @Transactional
    public void lier(Utilisateur utilisateur, Long id, LigneBancaire.Lien lien, Long cibleId) {
        if (id == null) return;
        lignes.findByIdAndUtilisateur(id, utilisateur).ifPresent(l -> {
            l.setLien(lien);
            l.setLienId(cibleId);
            lignes.save(l);
        });
    }
}
