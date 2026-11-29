package fr.tlprice.services;

import fr.tlprice.entities.LigneBancaire;
import fr.tlprice.entities.OperationRecurrente;
import fr.tlprice.entities.Utilisateur;
import fr.tlprice.repositories.ExceptionEcheanceRepository;
import fr.tlprice.repositories.LigneBancaireRepository;
import fr.tlprice.repositories.OperationRecurrenteRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Cycle de vie des operations recurrentes, surtout la suppression : des
 * ajustements d echeances et des lignes bancaires peuvent y etre rattaches.
 */
@Service
public class OperationService {

    private static final Logger log = LoggerFactory.getLogger(OperationService.class);

    private final OperationRecurrenteRepository operations;
    private final ExceptionEcheanceRepository exceptions;
    private final LigneBancaireRepository lignes;

    public OperationService(OperationRecurrenteRepository operations, ExceptionEcheanceRepository exceptions,
                            LigneBancaireRepository lignes) {
        this.operations = operations;
        this.exceptions = exceptions;
        this.lignes = lignes;
    }

    /** Ce que la suppression emportera, pour prevenir avant d agir. */
    @Transactional(readOnly = true)
    public Map<String, Object> impactSuppression(Utilisateur utilisateur, Long id) {
        OperationRecurrente operation = obligatoire(utilisateur, id);
        Map<String, Object> impact = new LinkedHashMap<>();
        impact.put("libelle", operation.getLibelle());
        impact.put("ajustements", exceptions.countByOperation(operation));
        impact.put("prelevementsRetrouves",
            lignes.countByUtilisateurAndLienAndLienId(utilisateur, LigneBancaire.Lien.ECHEANCE, id));
        return impact;
    }

    @Transactional
    public Map<String, Object> supprimer(Utilisateur utilisateur, Long id) {
        OperationRecurrente operation = obligatoire(utilisateur, id);
        // Un virement part en entier : sans son debit, le credit n aurait plus de sens.
        Long partenaire = operation.getVirementPartenaireId();
        if (partenaire != null) {
            operation.setVirementPartenaireId(null);
            operations.findByIdAndUtilisateur(partenaire, utilisateur).ifPresent(p -> {
                p.setVirementPartenaireId(null);
                operations.saveAndFlush(p);
                supprimerSeule(utilisateur, p);
            });
        }
        return supprimerSeule(utilisateur, operation);
    }

    private Map<String, Object> supprimerSeule(Utilisateur utilisateur, OperationRecurrente operation) {
        Long id = operation.getId();
        long ajustements = exceptions.countByOperation(operation);
        exceptions.deleteByOperation(operation);
        int delies = lignes.delier(utilisateur, LigneBancaire.Lien.ECHEANCE, id);
        operations.delete(operation);
        log.info("Operation {} supprimee ({} ajustement(s), {} prelevement(s) delie(s))",
            operation.getLibelle(), ajustements, delies);
        return Map.of("supprime", true, "ajustements", ajustements, "prelevementsRetrouves", delies);
    }

    private OperationRecurrente obligatoire(Utilisateur utilisateur, Long id) {
        return operations.findByIdAndUtilisateur(id, utilisateur)
            .orElseThrow(() -> new IllegalStateException("Operation introuvable"));
    }
}
