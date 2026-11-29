package fr.tlprice.services;

import fr.tlprice.dto.AbonnementDetecteDto;
import fr.tlprice.entities.AbonnementDetecte;
import fr.tlprice.entities.Frequence;
import fr.tlprice.entities.OperationRecurrente;
import fr.tlprice.entities.Utilisateur;
import fr.tlprice.repositories.AbonnementDetecteRepository;
import fr.tlprice.repositories.OperationRecurrenteRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Transforme les abonnements reperes dans l historique bancaire en
 * operations recurrentes, pour qu ils apparaissent dans le calendrier et
 * la projection sans rien saisir.
 *
 * Chaque motif n est traite qu une fois : si l utilisateur supprime une
 * operation ajoutee automatiquement, elle ne revient pas.
 */
@Service
public class DetectionAbonnementService {

    private static final Logger log = LoggerFactory.getLogger(DetectionAbonnementService.class);
    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    /** L historique accessible via Enable Banking ne remonte pas plus loin. */
    private static final int JOURS_HISTORIQUE = 90;

    private final fr.tlprice.banque.LignesBancairesService lignesBancaires;
    private final OperationRecurrenteRepository operationRepository;
    private final AbonnementDetecteRepository detecteRepository;

    public DetectionAbonnementService(fr.tlprice.banque.LignesBancairesService lignesBancaires,
                                      OperationRecurrenteRepository operationRepository,
                                      AbonnementDetecteRepository detecteRepository) {
        this.lignesBancaires = lignesBancaires;
        this.operationRepository = operationRepository;
        this.detecteRepository = detecteRepository;
    }

    /** Abonnements reperes qui ne sont ni deja traites ni deja saisis a la main. */
    public List<AbonnementDetecteDto> nouveaux(Utilisateur utilisateur) {
        var transactions = lignesBancaires.lister(utilisateur, JOURS_HISTORIQUE).stream()
            .filter(t -> !t.isVirementInterne()).toList();
        var candidats = DetectionAbonnements.detecter(transactions, LocalDate.now(PARIS),
            trace -> log.debug("Detection : {}", trace));
        log.info("Detection : {} transaction(s) du {} au {}, {} abonnement(s) repere(s)",
            transactions.size(),
            transactions.stream().map(t -> t.getDate()).min(String::compareTo).orElse("-"),
            transactions.stream().map(t -> t.getDate()).max(String::compareTo).orElse("-"),
            candidats.size());

        Set<String> dejaTraites = detecteRepository.findByUtilisateur(utilisateur).stream()
            .map(AbonnementDetecte::getMotif)
            .collect(Collectors.toSet());
        List<OperationRecurrente> existantes = operationRepository.findByUtilisateurAndActiveTrue(utilisateur);

        return candidats.stream()
            .filter(c -> !dejaTraites.contains(c.motif()))
            .filter(c -> existantes.stream().noneMatch(o -> correspond(o, c)))
            .toList();
    }

    /**
     * Ajoute au calendrier tous les nouveaux abonnements reperes.
     * Renvoie ceux qui viennent d etre ajoutes, avec l id de l operation creee.
     */
    public List<AbonnementDetecteDto> ajouterNouveaux(Utilisateur utilisateur) {
        List<AbonnementDetecteDto> ajoutes = new ArrayList<>();
        for (AbonnementDetecteDto c : nouveaux(utilisateur)) {
            OperationRecurrente op = new OperationRecurrente();
            op.setUtilisateur(utilisateur);
            op.setLibelle(c.libelle());
            op.setMontant(c.montant());
            op.setType(c.type());
            op.setFrequence(c.frequence());
            op.setJourDuMois(c.jourDuMois());
            op.setCategorie(c.categorie());
            op.setDateDebut(c.prochaineDate());
            op.setActive(true);
            op.setCompteId(c.compteId());
            op = operationRepository.save(op);
            memoriser(utilisateur, c.motif(), op.getId());
            ajoutes.add(c.avecOperation(op.getId()));
        }
        if (!ajoutes.isEmpty()) {
            log.info("{} abonnement(s) ajoute(s) automatiquement pour {}",
                ajoutes.size(), utilisateur.getEmail());
        }
        return ajoutes;
    }

    private void memoriser(Utilisateur utilisateur, String motif, Long operationId) {
        AbonnementDetecte d = new AbonnementDetecte();
        d.setUtilisateur(utilisateur);
        d.setMotif(motif);
        d.setOperationId(operationId);
        d.setDateDetection(LocalDate.now(PARIS));
        detecteRepository.save(d);
    }

    /**
     * Une operation deja saisie couvre-t-elle cet abonnement ? Oui si son nom
     * reprend celui de la banque, ou si elle a le meme sens, la meme frequence,
     * un montant a 5 % pres et (en mensuel) un jour a 3 jours pres.
     */
    static boolean correspond(OperationRecurrente o, AbonnementDetecteDto c) {
        if (o.getType() != c.type()) return false;

        String tokensBanque = DetectionAbonnements.tokensDuMotif(c.motif());
        String motifOperation = NormalisationLibelle.motifDe(o.getLibelle());
        if (o.getLibelle().equalsIgnoreCase(c.libelle())
            || (!motifOperation.isBlank()
                && NormalisationLibelle.matche(motifOperation, tokensBanque))) {
            return true;
        }

        if (o.getFrequence() != c.frequence()) return false;
        BigDecimal min = o.getMontant().min(c.montant());
        BigDecimal max = o.getMontant().max(c.montant());
        if (min.signum() <= 0
            || max.divide(min, 4, RoundingMode.HALF_UP).compareTo(new BigDecimal("1.05")) > 0) {
            return false;
        }
        if (c.frequence() == Frequence.MENSUELLE) {
            if (o.getJourDuMois() == null || c.jourDuMois() == null) return false;
            int ecart = Math.abs(o.getJourDuMois() - c.jourDuMois());
            return Math.min(ecart, 31 - ecart) <= 3;
        }
        return true;
    }
}
