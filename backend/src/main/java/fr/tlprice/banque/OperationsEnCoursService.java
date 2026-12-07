package fr.tlprice.banque;

import fr.tlprice.comptes.ComptesService;
import fr.tlprice.entities.*;
import fr.tlprice.notifications.NotificationPaiementService;
import fr.tlprice.repositories.CompteRepository;
import fr.tlprice.repositories.LigneBancaireRepository;
import fr.tlprice.repositories.TransactionRepository;
import fr.tlprice.services.AbonnementsConnus;
import fr.tlprice.services.RegleRenommageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Operations « en cours » de la banque : un paiement par carte est connu de
 * la banque des l autorisation, mais n est comptabilise que quelques jours
 * plus tard (3 jours chez CMB). Sans elles, un achat en ligne (que le
 * Raccourci Apple Pay ne voit pas) n apparaitrait qu a la comptabilisation.
 *
 * Chaque operation en cours devient une depense en attente (origine
 * BANQUE_EN_COURS), exactement comme un paiement Apple Pay : comptee dans
 * ce qu il reste, notifiee, puis rapprochee de la ligne comptabilisee quand
 * elle arrive. Si le solde fourni par la banque inclut deja les operations
 * en cours, la depense est notee « debitee » tout de suite pour ne pas etre
 * comptee deux fois.
 */
@Service
public class OperationsEnCoursService {

    private static final Logger log = LoggerFactory.getLogger(OperationsEnCoursService.class);
    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    public static final String ORIGINE = "BANQUE_EN_COURS";
    /** Fenetre demandee a la banque. */
    static final int JOURS = 10;
    /** Une depense en cours disparue de la banque et jamais retrouvee est oubliee apres ce delai. */
    static final int JOURS_OUBLI = 10;
    /** Ecart toleré entre la date Apple Pay et la date de l operation en cours. */
    static final int ECART_APPLE_PAY = 3;

    private final ConnexionBancaireService connexions;
    private final EnableBankingClient client;
    private final CompteRepository comptes;
    private final TransactionRepository transactions;
    private final LigneBancaireRepository lignes;
    private final RegleRenommageService regles;
    private final ComptesService comptesService;
    private final NotificationPaiementService notifications;

    public OperationsEnCoursService(ConnexionBancaireService connexions, EnableBankingClient client,
                                    CompteRepository comptes, TransactionRepository transactions,
                                    LigneBancaireRepository lignes, RegleRenommageService regles,
                                    ComptesService comptesService, NotificationPaiementService notifications) {
        this.connexions = connexions;
        this.client = client;
        this.comptes = comptes;
        this.transactions = transactions;
        this.lignes = lignes;
        this.regles = regles;
        this.comptesService = comptesService;
        this.notifications = notifications;
    }

    /** @return les depenses en cours nouvellement enregistrees (deja notifiees) */
    @Transactional
    public List<Transaction> traiter(Utilisateur utilisateur) {
        LocalDate jusqua = LocalDate.now(ZoneOffset.UTC);
        LocalDate depuis = jusqua.minusDays(JOURS);
        long principalId = comptesService.principal(utilisateur).getId();
        List<Transaction> toutes = new ArrayList<>(transactions.findByUtilisateurOrderByDateOperationDesc(utilisateur));
        Set<String> connues = new HashSet<>();
        for (Transaction t : toutes) if (t.getReferenceBanque() != null) connues.add(t.getReferenceBanque());

        List<Transaction> nouvelles = new ArrayList<>();
        for (ConnexionBancaire cx : connexions.connexionsValides(utilisateur)) {
            for (Compte compte : comptes.findByConnexionId(cx.getId())) {
                if (compte.getUidBancaire() == null || !compte.isActif()) continue;
                List<LigneBancaire> enCours;
                try {
                    enCours = LignesBancairesService.convertir(utilisateur,
                        client.transactions(utilisateur, compte.getUidBancaire(), depuis, jusqua, "PDNG"));
                } catch (RuntimeException e) {
                    log.info("Operations en cours indisponibles pour le compte {} ({}) : {}",
                        compte.getId(), cx.getNomBanque(), e.getMessage());
                    continue;
                }
                long debits = enCours.stream().filter(l -> l.getType() == TypeOperation.DEBIT).count();
                if (debits > 0) {
                    log.info("Compte {} ({}) : {} operation(s) en cours, solde {} les inclut",
                        compte.getId(), cx.getNomBanque(), debits, compte.isSoldeInclutEnCours() ? "" : "ne");
                }
                Set<String> presentes = new HashSet<>();
                for (LigneBancaire l : enCours) {
                    if (l.getType() != TypeOperation.DEBIT) continue;
                    String ref = "pdng:" + l.getReference();
                    if (ref.length() > 200) ref = ref.substring(0, 200);
                    presentes.add(ref);
                    if (connues.contains(ref)) continue;
                    connues.add(ref);

                    Optional<Transaction> applePay = toutes.stream()
                        .filter(t -> t.getReferenceBanque() == null && "APPLE_PAY".equals(t.getOrigine()))
                        .filter(t -> ComptesService.effectif(t.getCompteId(), principalId) == compte.getId())
                        .filter(t -> t.getMontant().compareTo(l.getMontant()) == 0)
                        .filter(t -> Math.abs(ChronoUnit.DAYS.between(t.getDateOperation(), l.getDateOperation()))
                            <= ECART_APPLE_PAY)
                        .findFirst();
                    if (applePay.isPresent()) {
                        // Deja vue au moment du paiement : on la marque seulement.
                        Transaction t = applePay.get();
                        t.setReferenceBanque(ref);
                        if (compte.isSoldeInclutEnCours() && !t.isDebiteeEnBanque()) {
                            t.setDebiteeEnBanque(true);
                            t.setDebiteeLe(l.getDateOperation());
                        }
                        transactions.save(t);
                        continue;
                    }
                    Transaction t = creer(utilisateur, compte, l, ref);
                    toutes.add(t);
                    nouvelles.add(t);
                }
                if (!compte.isSoldeInclutEnCours()) oublier(toutes, compte, principalId, presentes);
            }
        }
        lierComptabilisees(utilisateur, toutes, principalId);
        if (!nouvelles.isEmpty()) {
            log.info("{} depense(s) en cours enregistree(s)", nouvelles.size());
            notifications.notifierEnCours(utilisateur, nouvelles);
        }
        return nouvelles;
    }

    private Transaction creer(Utilisateur utilisateur, Compte compte, LigneBancaire l, String ref) {
        Transaction t = new Transaction();
        t.setUtilisateur(utilisateur);
        t.setMontant(l.getMontant());
        t.setType(TypeOperation.DEBIT);
        t.setDateOperation(l.getDateOperation());
        t.setCompteId(compte.getId());
        t.setOrigine(ORIGINE);
        t.setReferenceBanque(ref);
        t.setRecuLe(Instant.now());
        String brut = l.getLibelle();
        t.setLibelleOrigine(brut.length() > 255 ? brut.substring(0, 255) : brut);
        Optional<RegleRenommage> regle = regles.appliquer(utilisateur, brut);
        String libelle = regle.map(RegleRenommage::getLibelleFinal).orElse(brut);
        t.setLibelle(libelle.length() > 255 ? libelle.substring(0, 255) : libelle);
        t.setCategorie(regle.map(RegleRenommage::getCategorie).orElseGet(() ->
            AbonnementsConnus.deviner(brut).map(AbonnementsConnus::categorie).orElse(Categorie.AUTRE)));
        if (compte.isSoldeInclutEnCours()) {
            t.setDebiteeEnBanque(true);
            t.setDebiteeLe(l.getDateOperation());
        }
        return transactions.save(t);
    }

    /**
     * Une operation en cours disparue de la banque est en general devenue une
     * ligne comptabilisee (et le rapprochement l a deja liee). Celle qui n a
     * jamais ete retrouvee (autorisation annulee) est oubliee apres un delai,
     * pour ne pas laisser de trou si la banque met du temps a comptabiliser.
     */
    private void oublier(List<Transaction> toutes, Compte compte, long principalId, Set<String> presentes) {
        LocalDate limite = LocalDate.now(PARIS).minusDays(JOURS_OUBLI);
        for (Iterator<Transaction> it = toutes.iterator(); it.hasNext(); ) {
            Transaction t = it.next();
            if (!ORIGINE.equals(t.getOrigine()) || t.isDebiteeEnBanque()) continue;
            if (ComptesService.effectif(t.getCompteId(), principalId) != compte.getId()) continue;
            if (presentes.contains(t.getReferenceBanque()) || !t.getDateOperation().isBefore(limite)) continue;
            log.info("Depense en cours oubliee (jamais comptabilisee) : {} {}", t.getMontant(), t.getLibelle());
            transactions.delete(t);
            it.remove();
        }
    }

    /**
     * Solde incluant les operations en cours : la depense est deja « debitee »,
     * le rapprochement ne la cherche plus. On lie ici la ligne comptabilisee
     * qui arrive ensuite, pour qu elle ne soit ni renotifiee ni proposee a l import.
     */
    private void lierComptabilisees(Utilisateur utilisateur, List<Transaction> toutes, long principalId) {
        List<Transaction> sansLigne = toutes.stream()
            .filter(t -> t.getReferenceBanque() != null && t.isDebiteeEnBanque())
            .filter(t -> !t.getDateOperation().isBefore(LocalDate.now(PARIS).minusDays(30)))
            .filter(t -> lignes.countByUtilisateurAndLienAndLienId(utilisateur, LigneBancaire.Lien.PONCTUELLE, t.getId()) == 0)
            .toList();
        if (sansLigne.isEmpty()) return;
        List<LigneBancaire> libres = new ArrayList<>(lignes
            .findByUtilisateurAndLienIsNullAndIgnoreeFalseAndDateOperationGreaterThanEqual(
                utilisateur, LocalDate.now(PARIS).minusDays(30)));
        for (Transaction t : sansLigne) {
            long compteId = ComptesService.effectif(t.getCompteId(), principalId);
            Optional<LigneBancaire> ligne = libres.stream()
                .filter(l -> l.getCompteId() == compteId && l.getType() == TypeOperation.DEBIT)
                .filter(l -> l.getMontant().compareTo(t.getMontant()) == 0)
                .filter(l -> {
                    long ecart = ChronoUnit.DAYS.between(t.getDateOperation(), l.getDateOperation());
                    return ecart >= -1 && ecart <= 7;
                })
                .findFirst();
            if (ligne.isEmpty()) continue;
            LigneBancaire l = ligne.get();
            l.setLien(LigneBancaire.Lien.PONCTUELLE);
            l.setLienId(t.getId());
            lignes.save(l);
            libres.remove(l);
        }
    }
}
