package fr.tlprice.rapprochement;

import fr.tlprice.banque.LignesBancairesService;
import fr.tlprice.comptes.ComptesService;
import fr.tlprice.dto.MouvementDto;
import fr.tlprice.entities.*;
import fr.tlprice.repositories.LigneBancaireRepository;
import fr.tlprice.repositories.OperationRecurrenteRepository;
import fr.tlprice.repositories.TransactionRepository;
import fr.tlprice.services.EcheanceService;
import fr.tlprice.services.NormalisationLibelle;
import fr.tlprice.services.PushService;
import fr.tlprice.services.RegleRenommageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/**
 * Applique le moteur de rapprochement apres chaque mise a jour des lignes
 * bancaires. Entierement automatique :
 *
 *  - une depense en attente (Apple Pay ou import) retrouvee dans les debits
 *    passe « debitee » : elle n est plus comptee en plus du solde banque ;
 *  - une echeance retrouvee est liee a sa ligne bancaire ;
 *  - si le libelle designe clairement l operation mais que le montant a
 *    change (abonnement augmente), l operation est mise a jour et une
 *    notification previent.
 */
@Service
public class RapprochementService {

    private static final Logger log = LoggerFactory.getLogger(RapprochementService.class);
    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    /** Fenetre analysee a chaque passage. */
    static final int JOURS_ANALYSE = 45;
    /** Seules les echeances recentes peuvent modifier le montant d une operation. */
    static final int JOURS_MISE_A_JOUR = 10;

    private final LignesBancairesService lignesBancaires;
    private final LigneBancaireRepository lignes;
    private final TransactionRepository transactions;
    private final OperationRecurrenteRepository operations;
    private final EcheanceService echeances;
    private final RegleRenommageService regles;
    private final PushService push;
    private final ComptesService comptes;

    public RapprochementService(LignesBancairesService lignesBancaires, LigneBancaireRepository lignes,
                                TransactionRepository transactions, OperationRecurrenteRepository operations,
                                EcheanceService echeances, RegleRenommageService regles, PushService push,
                                ComptesService comptes) {
        this.lignesBancaires = lignesBancaires;
        this.lignes = lignes;
        this.transactions = transactions;
        this.operations = operations;
        this.echeances = echeances;
        this.regles = regles;
        this.push = push;
        this.comptes = comptes;
    }

    public record Bilan(int depensesDebitees, int echeancesLiees, int operationsMisesAJour) {}

    @Transactional
    public Bilan rapprocher(Utilisateur utilisateur) {
        LocalDate aujourdhui = LocalDate.now(PARIS);
        List<LigneBancaire> recentes = lignesBancaires.lignes(utilisateur, LignesBancairesService.JOURS_MAX);
        List<LigneBancaire> libres = recentes.stream()
            .filter(l -> l.getLien() == null
                && !l.getDateOperation().isBefore(aujourdhui.minusDays(JOURS_ANALYSE)))
            .toList();
        Set<LigneBancaire> consommees = new HashSet<>();
        long principalId = comptes.principal(utilisateur).getId();

        // 1. Depenses en attente, chacune contre les debits de SON compte
        List<Transaction> enAttente = transactions.findByUtilisateurAndDebiteeEnBanqueFalse(utilisateur);
        Map<Long, LigneBancaire> depenses = new HashMap<>();
        for (Long compteId : comptesDes(libres)) {
            depenses.putAll(MoteurRapprochement.apparierDepenses(
                enAttente.stream().filter(t -> ComptesService.effectif(t.getCompteId(), principalId) == compteId).toList(),
                libres.stream().filter(l -> l.getCompteId().equals(compteId)).toList(),
                consommees));
        }
        for (Transaction t : enAttente) {
            LigneBancaire l = depenses.get(t.getId());
            if (l == null) continue;
            t.setDebiteeEnBanque(true);
            t.setDebiteeLe(l.getDateOperation());
            transactions.save(t);
            lier(l, LigneBancaire.Lien.PONCTUELLE, t.getId(), null);
        }

        // 2. Echeances des operations recurrentes, hors celles deja liees
        Set<String> dejaLiees = new HashSet<>();
        for (LigneBancaire l : recentes) {
            if (l.getLien() == LigneBancaire.Lien.ECHEANCE) {
                dejaLiees.add(MoteurRapprochement.cle(l.getLienId(), l.getLienDate()));
            }
        }
        List<MouvementDto> attendues = echeances
            .genererEcheances(utilisateur, aujourdhui.minusDays(JOURS_ANALYSE), aujourdhui).stream()
            .filter(e -> e.getOperationId() != null
                && !dejaLiees.contains(MoteurRapprochement.cle(e.getOperationId(), e.getDate())))
            .toList();

        List<RegleRenommage> reglesApprises = regles.lister(utilisateur);
        List<MoteurRapprochement.Appariement> appariements = new ArrayList<>();
        for (Long compteId : comptesDes(libres)) {
            appariements.addAll(MoteurRapprochement.apparierEcheances(
                attendues.stream().filter(e -> ComptesService.effectif(e.getCompteId(), principalId) == compteId).toList(),
                libres.stream().filter(l -> l.getCompteId().equals(compteId)).toList(),
                consommees,
                l -> reglesApprises.stream()
                    .filter(r -> NormalisationLibelle.matche(r.getMotif(), l.getLibelle()))
                    .map(RegleRenommage::getLibelleFinal).findFirst().orElse(null)));
        }

        int misesAJour = 0;
        int liees = 0;
        for (var a : appariements) {
            // Montant different sans libelle reconnu : trop incertain pour lier.
            if (a.confiance() == MoteurRapprochement.Confiance.PROBABLE && a.montantDifferent()) continue;
            lier(a.ligne(), LigneBancaire.Lien.ECHEANCE, a.echeance().getOperationId(), a.echeance().getDate());
            liees++;
            if (a.confiance() == MoteurRapprochement.Confiance.CERTAIN && a.montantDifferent()
                && !a.echeance().getDate().isBefore(aujourdhui.minusDays(JOURS_MISE_A_JOUR))
                && mettreAJourMontant(utilisateur, a)) {
                misesAJour++;
            }
        }

        Bilan bilan = new Bilan(depenses.size(), liees, misesAJour);
        if (depenses.size() + liees > 0) {
            log.info("Rapprochement {} : {} depense(s) debitee(s), {} echeance(s) liee(s), {} montant(s) mis a jour",
                utilisateur.getEmail(), bilan.depensesDebitees(), bilan.echeancesLiees(), misesAJour);
        }
        return bilan;
    }

    /**
     * L abonnement a change de prix : la projection doit suivre le dernier
     * montant reellement preleve. On previent pour que ce ne soit pas une
     * surprise.
     */
    private boolean mettreAJourMontant(Utilisateur utilisateur, MoteurRapprochement.Appariement a) {
        Optional<OperationRecurrente> op = operations.findByIdAndUtilisateur(a.echeance().getOperationId(), utilisateur);
        if (op.isEmpty()) return false;
        OperationRecurrente operation = op.get();
        BigDecimal ancien = operation.getMontant();
        BigDecimal nouveau = a.ligne().getMontant();
        if (ancien.compareTo(nouveau) == 0) return false;
        operation.setMontant(nouveau);
        operations.save(operation);
        push.envoyer(utilisateur, operation.getLibelle() + " a change de montant",
            euros(ancien) + " → " + euros(nouveau) + ". Le calendrier est mis a jour.", "/operations");
        return true;
    }

    private static Set<Long> comptesDes(List<LigneBancaire> lignes) {
        Set<Long> ids = new LinkedHashSet<>();
        lignes.forEach(l -> ids.add(l.getCompteId()));
        return ids;
    }

    private void lier(LigneBancaire l, LigneBancaire.Lien lien, Long id, LocalDate date) {
        l.setLien(lien);
        l.setLienId(id);
        l.setLienDate(date);
        lignes.save(l);
    }

    private static String euros(BigDecimal m) {
        return String.format(Locale.FRENCH, "%,.2f €", m).replace(' ', ' ');
    }
}
