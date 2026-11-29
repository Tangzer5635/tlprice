package fr.tlprice.services;

import fr.tlprice.comptes.ComptesService;
import fr.tlprice.dto.JourCalendrierDto;
import fr.tlprice.dto.MouvementDto;
import fr.tlprice.dto.ParametresDto;
import fr.tlprice.dto.SoldeProjeteDto;
import fr.tlprice.entities.*;
import fr.tlprice.repositories.CompteRepository;
import fr.tlprice.repositories.ParametresRepository;
import fr.tlprice.repositories.ScenarioRepository;
import fr.tlprice.repositories.TransactionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * solde projete (a la date D), pour un compte =
 *      solde reel (banque, ou saisi pour un compte manuel)
 *    + credits des echeances de ce compte entre dateMaj+1 et D
 *    - debits des echeances de ce compte entre dateMaj+1 et D
 *    +/- depenses de ce compte pas encore debitees en banque
 *
 * La vue « Tous » additionne les projections de chaque compte actif.
 */
@Service
public class SoldeService {

    private final CompteRepository compteRepository;
    private final ComptesService comptes;
    private final TransactionRepository transactionRepository;
    private final EcheanceService echeanceService;
    private final ParametresRepository parametresRepository;
    private final ScenarioRepository scenarioRepository;

    public SoldeService(CompteRepository compteRepository, ComptesService comptes,
                        ScenarioRepository scenarioRepository, TransactionRepository transactionRepository,
                        EcheanceService echeanceService, ParametresRepository parametresRepository) {
        this.compteRepository = compteRepository;
        this.comptes = comptes;
        this.scenarioRepository = scenarioRepository;
        this.transactionRepository = transactionRepository;
        this.echeanceService = echeanceService;
        this.parametresRepository = parametresRepository;
    }

    // ==================== Comptes ====================

    /** Le compte principal (cree s il n existe pas). */
    @Transactional
    public Compte recupererCompte(Utilisateur utilisateur) {
        return comptes.principal(utilisateur);
    }

    @Transactional
    public Compte mettreAJourSolde(Compte compte, BigDecimal nouveauSolde) {
        compte.setSolde(nouveauSolde);
        compte.setDateMaj(LocalDate.now());
        return compteRepository.save(compte);
    }

    // ==================== Projection ====================

    /** Projection du compte principal. */
    @Transactional
    public SoldeProjeteDto calculerSoldeProjete(Utilisateur utilisateur, LocalDate dateProjection) {
        return calculerSoldeProjete(utilisateur, dateProjection, null, comptes.principal(utilisateur).getId());
    }

    /**
     * @param scenarioId hypothese a appliquer (jamais persistee), ou null
     * @param compteId   compte a projeter, ou null pour tous les comptes actifs
     */
    @Transactional(readOnly = true)
    public SoldeProjeteDto calculerSoldeProjete(Utilisateur utilisateur, LocalDate dateProjection,
                                                Long scenarioId, Long compteId) {
        long principalId = comptes.principal(utilisateur).getId();
        List<Compte> vises = compteId != null
            ? List.of(comptes.obtenir(utilisateur, compteId))
            : comptes.actifs(utilisateur);

        // Les echeances de tous les comptes, generees une fois puis reparties.
        LocalDate plusTot = vises.stream().map(c -> c.getDateMaj().plusDays(1))
            .min(LocalDate::compareTo).orElse(dateProjection);
        List<MouvementDto> echeances = plusTot.isAfter(dateProjection)
            ? List.of() : echeanceService.genererEcheances(utilisateur, plusTot, dateProjection);
        List<Transaction> enAttente = transactionRepository.findByUtilisateurAndDebiteeEnBanqueFalse(utilisateur);

        BigDecimal soldeReel = BigDecimal.ZERO;
        LocalDate dateMaj = null;
        List<MouvementDto> mouvements = new ArrayList<>();
        for (Compte c : vises) {
            LocalDate debut = c.getDateMaj().plusDays(1);
            soldeReel = soldeReel.add(c.getSolde());
            if (dateMaj == null || c.getDateMaj().isBefore(dateMaj)) dateMaj = c.getDateMaj();

            for (MouvementDto e : echeances) {
                if (e.getDate().isBefore(debut)) continue;
                if (ComptesService.effectif(e.getCompteId(), principalId) != c.getId()) continue;
                mouvements.add(avecCompte(e, c.getId()));
            }
            for (Transaction t : enAttente) {
                if (t.getDateOperation().isAfter(dateProjection)) continue;
                if (ComptesService.effectif(t.getCompteId(), principalId) != c.getId()) continue;
                mouvements.add(new MouvementDto(t.getDateOperation(), t.getLibelle(), t.getMontant(), t.getType(),
                    t.getCategorie(), "TRANSACTION", null, null, t.getId(), c.getId()));
            }
        }
        if (dateMaj == null) dateMaj = LocalDate.now();

        // Hypotheses du scenario, appliquees a la vue affichee.
        if (scenarioId != null) {
            Scenario scenario = scenarioRepository.findByIdAndUtilisateur(scenarioId, utilisateur)
                .orElseThrow(() -> new IllegalStateException("Scenario introuvable."));
            for (LigneScenario l : scenario.getLignes()) {
                if (l.getDate().isAfter(dateProjection) || !l.getDate().isAfter(dateMaj)) continue;
                mouvements.add(new MouvementDto(l.getDate(), l.getLibelle(), l.getMontant(), l.getType(),
                    l.getCategorie(), "SCENARIO", null, null));
            }
        }

        mouvements.sort(Comparator.comparing(MouvementDto::getDate));
        BigDecimal debits = BigDecimal.ZERO, credits = BigDecimal.ZERO;
        for (MouvementDto m : mouvements) {
            if (m.getType() == TypeOperation.DEBIT) debits = debits.add(m.getMontant());
            else credits = credits.add(m.getMontant());
        }
        return new SoldeProjeteDto(soldeReel, dateMaj, dateProjection, debits, credits,
            soldeReel.add(credits).subtract(debits), mouvements);
    }

    private static MouvementDto avecCompte(MouvementDto m, Long compteId) {
        return new MouvementDto(m.getDate(), m.getLibelle(), m.getMontant(), m.getType(), m.getCategorie(),
            m.getOrigine(), m.getOperationId(), m.getMontantOriginal(), m.getTransactionId(), compteId, m.isVirement());
    }

    /**
     * Calendrier mensuel : pour chaque jour du mois, ses mouvements et le
     * solde projete en fin de journee.
     *
     * @param compteId compte affiche, ou null pour tous les comptes actifs
     */
    @Transactional(readOnly = true)
    public List<JourCalendrierDto> calendrierMensuel(Utilisateur utilisateur, YearMonth mois, Long compteId) {
        LocalDate debut = mois.atDay(1);
        LocalDate fin = mois.atEndOfMonth();
        SoldeProjeteDto projection = calculerSoldeProjete(utilisateur, fin, null, compteId);

        BigDecimal solde = projection.getSoldeReel();
        List<MouvementDto> tous = projection.getMouvements();
        int i = 0;
        while (i < tous.size() && tous.get(i).getDate().isBefore(debut)) {
            solde = appliquer(solde, tous.get(i));
            i++;
        }
        List<JourCalendrierDto> jours = new ArrayList<>();
        for (LocalDate d = debut; !d.isAfter(fin); d = d.plusDays(1)) {
            List<MouvementDto> jour = new ArrayList<>();
            while (i < tous.size() && tous.get(i).getDate().equals(d)) {
                solde = appliquer(solde, tous.get(i));
                jour.add(tous.get(i));
                i++;
            }
            jours.add(new JourCalendrierDto(d, jour, solde));
        }
        return jours;
    }

    private static BigDecimal appliquer(BigDecimal solde, MouvementDto m) {
        return m.getType() == TypeOperation.CREDIT ? solde.add(m.getMontant()) : solde.subtract(m.getMontant());
    }

    // ==================== Parametres ====================

    /** Recupere ou cree les parametres de l utilisateur. */
    @Transactional
    public Parametres parametres(Utilisateur utilisateur) {
        return parametresRepository.findByUtilisateur(utilisateur).orElseGet(() -> {
            Parametres p = new Parametres();
            p.setUtilisateur(utilisateur);
            p.setEmail(utilisateur.getEmail());
            return parametresRepository.save(p);
        });
    }

    @Transactional
    public Parametres majParametres(Utilisateur utilisateur, ParametresDto dto) {
        Parametres p = parametres(utilisateur);
        p.setEmail(dto.getEmail() == null || dto.getEmail().isBlank()
            ? utilisateur.getEmail() : dto.getEmail().toLowerCase().trim());
        p.setAlertesEmail(dto.isAlertesEmail());
        p.setHeureRecap(dto.getHeureRecap());
        p.setPushActif(dto.isPushActif());
        p.setHeureRecapPush(dto.getHeureRecapPush());
        p.setPushSiVide(dto.isPushSiVide());
        return parametresRepository.save(p);
    }
}
