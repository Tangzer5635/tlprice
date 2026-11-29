package fr.tlprice.services;

import fr.tlprice.comptes.ComptesService;
import fr.tlprice.dto.PointHistoriqueDto;
import fr.tlprice.dto.SoldeProjeteDto;
import fr.tlprice.entities.Compte;
import fr.tlprice.entities.HistoriqueSolde;
import fr.tlprice.entities.Utilisateur;
import fr.tlprice.repositories.HistoriqueSoldeRepository;
import fr.tlprice.repositories.UtilisateurRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Memoire du solde jour par jour, compte par compte.
 *
 * La capture se declenche chaque soir et a chaque fois que le solde bouge
 * (synchro bancaire, solde manuel). Le point du jour est ecrase plutot que
 * duplique : plusieurs synchros dans la journee ne laissent qu une ligne.
 */
@Service
public class HistoriqueSoldeService {

    private static final Logger log = LoggerFactory.getLogger(HistoriqueSoldeService.class);
    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");

    /** Horizon de la projection archivee, en jours. */
    private static final int HORIZON = 30;
    /** Au-dela, on purge : deux ans de points suffisent largement. */
    private static final int RETENTION_JOURS = 730;

    private final HistoriqueSoldeRepository historique;
    private final UtilisateurRepository utilisateurs;
    private final ComptesService comptes;
    private final SoldeService solde;

    public HistoriqueSoldeService(HistoriqueSoldeRepository historique, UtilisateurRepository utilisateurs,
                                  ComptesService comptes, SoldeService solde) {
        this.historique = historique;
        this.utilisateurs = utilisateurs;
        this.comptes = comptes;
        this.solde = solde;
    }

    // ==================== Capture ====================

    /**
     * Enregistre le point du jour de chaque compte actif. Silencieux en cas
     * d echec : une capture ratee ne fait jamais echouer la synchro.
     */
    @Transactional
    public void capturer(Utilisateur utilisateur) {
        LocalDate aujourdhui = LocalDate.now(PARIS);
        for (Compte c : comptes.actifs(utilisateur)) {
            try {
                SoldeProjeteDto projection = solde.calculerSoldeProjete(
                    utilisateur, aujourdhui.plusDays(HORIZON), null, c.getId());
                HistoriqueSolde point = historique.findByCompteIdAndDate(c.getId(), aujourdhui).orElseGet(() -> {
                    HistoriqueSolde h = new HistoriqueSolde();
                    h.setUtilisateur(utilisateur);
                    h.setCompteId(c.getId());
                    h.setDate(aujourdhui);
                    return h;
                });
                point.setSoldeReel(c.getSolde());
                point.setSoldeProjete(projection.getSoldeProjete());
                point.setDateProjection(aujourdhui.plusDays(HORIZON));
                point.setFraicheurJours((int) ChronoUnit.DAYS.between(c.getDateMaj(), aujourdhui));
                historique.save(point);
            } catch (Exception e) {
                log.warn("Capture d historique echouee pour le compte {} : {}", c.getId(), e.getMessage());
            }
        }
    }

    /** Filet de securite : un point par jour et par compte, meme sans synchro. */
    @Scheduled(cron = "0 45 23 * * *", zone = "Europe/Paris")
    public void capturerQuotidiennement() {
        utilisateurs.findAll().forEach(this::capturer);
        purger();
    }

    @Transactional
    public void purger() {
        historique.deleteByDateBefore(LocalDate.now(PARIS).minusDays(RETENTION_JOURS));
    }

    // ==================== Lecture ====================

    /**
     * Les points des derniers jours, pour un compte ou additionnes sur tous
     * les comptes actifs (compteId null).
     */
    @Transactional(readOnly = true)
    public List<PointHistoriqueDto> lire(Utilisateur utilisateur, int jours, Long compteId) {
        LocalDate depuis = LocalDate.now(PARIS).minusDays(Math.min(jours, RETENTION_JOURS));
        List<Long> ids = compteId != null
            ? List.of(comptes.obtenir(utilisateur, compteId).getId())
            : comptes.actifs(utilisateur).stream().map(Compte::getId).toList();

        // Une date n est retenue pour « Tous » que si chaque compte y a un point :
        // sinon la somme ferait un creux artificiel le jour ou un compte manque.
        Map<LocalDate, List<HistoriqueSolde>> parDate = new TreeMap<>();
        for (HistoriqueSolde h : historique.findByCompteIdInAndDateGreaterThanEqualOrderByDateAsc(ids, depuis)) {
            parDate.computeIfAbsent(h.getDate(), d -> new ArrayList<>()).add(h);
        }
        List<PointHistoriqueDto> points = new ArrayList<>();
        parDate.forEach((date, liste) -> {
            if (liste.size() < ids.size()) return;
            BigDecimal total = liste.stream().map(HistoriqueSolde::getSoldeReel).reduce(BigDecimal.ZERO, BigDecimal::add);
            int fraicheur = liste.stream().mapToInt(HistoriqueSolde::getFraicheurJours).max().orElse(0);
            points.add(new PointHistoriqueDto(date, total, fraicheur));
        });
        return points;
    }
}
