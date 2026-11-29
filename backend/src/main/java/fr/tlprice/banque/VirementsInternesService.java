package fr.tlprice.banque;

import fr.tlprice.entities.LigneBancaire;
import fr.tlprice.entities.TypeOperation;
import fr.tlprice.entities.Utilisateur;
import fr.tlprice.repositories.LigneBancaireRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Virements entre ses propres comptes (CMB -> Revolut) : la sortie d un compte
 * et l entree sur l autre sont reperees et liees entre elles. Elles quittent
 * alors l import (rien a y creer) et la detection d abonnements.
 */
@Service
public class VirementsInternesService {

    private static final Logger log = LoggerFactory.getLogger(VirementsInternesService.class);
    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    /** Un virement peut mettre quelques jours a arriver. */
    static final int ECART_MAX_JOURS = 3;
    private static final int FENETRE_JOURS = 45;

    private final LigneBancaireRepository lignes;

    public VirementsInternesService(LigneBancaireRepository lignes) {
        this.lignes = lignes;
    }

    @Transactional
    public int detecter(Utilisateur utilisateur) {
        List<LigneBancaire> libres = lignes.findByUtilisateurAndLienIsNullAndIgnoreeFalseAndDateOperationGreaterThanEqual(
            utilisateur, LocalDate.now(PARIS).minusDays(FENETRE_JOURS));
        List<LigneBancaire[]> paires = apparier(libres);
        for (LigneBancaire[] p : paires) {
            p[0].setLien(LigneBancaire.Lien.VIREMENT_INTERNE);
            p[0].setLienId(p[1].getId());
            p[1].setLien(LigneBancaire.Lien.VIREMENT_INTERNE);
            p[1].setLienId(p[0].getId());
            lignes.save(p[0]);
            lignes.save(p[1]);
        }
        if (!paires.isEmpty()) log.info("{} virement(s) entre comptes repere(s)", paires.size());
        return paires.size();
    }

    /**
     * Associe chaque sortie a l entree de meme montant sur un AUTRE compte,
     * la plus proche en date (au plus ECART_MAX_JOURS, jamais avant la sortie
     * de plus d un jour). Une ligne ne sert qu une fois.
     */
    static List<LigneBancaire[]> apparier(List<LigneBancaire> libres) {
        List<LigneBancaire> debits = libres.stream().filter(l -> l.getType() == TypeOperation.DEBIT)
            .sorted(Comparator.comparing(LigneBancaire::getDateOperation)).toList();
        List<LigneBancaire> credits = libres.stream().filter(l -> l.getType() == TypeOperation.CREDIT).toList();
        Set<LigneBancaire> pris = new HashSet<>();
        List<LigneBancaire[]> paires = new ArrayList<>();
        for (LigneBancaire d : debits) {
            credits.stream()
                .filter(c -> !pris.contains(c))
                .filter(c -> !c.getCompteId().equals(d.getCompteId()))
                .filter(c -> c.getMontant().compareTo(d.getMontant()) == 0)
                .filter(c -> {
                    long ecart = ChronoUnit.DAYS.between(d.getDateOperation(), c.getDateOperation());
                    return ecart >= -1 && ecart <= ECART_MAX_JOURS;
                })
                .min(Comparator.comparingLong(c ->
                    Math.abs(ChronoUnit.DAYS.between(d.getDateOperation(), c.getDateOperation()))))
                .ifPresent(c -> {
                    pris.add(c);
                    paires.add(new LigneBancaire[]{d, c});
                });
        }
        return paires;
    }
}
