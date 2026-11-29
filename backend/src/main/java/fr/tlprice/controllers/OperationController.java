package fr.tlprice.controllers;

import fr.tlprice.entities.ExceptionEcheance;
import fr.tlprice.entities.OperationRecurrente;
import fr.tlprice.entities.Utilisateur;

import java.math.BigDecimal;
import java.time.LocalDate;
import fr.tlprice.repositories.OperationRecurrenteRepository;
import fr.tlprice.services.OperationService;
import fr.tlprice.services.UtilisateurCourantService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/operations")
public class OperationController {

    private final OperationRecurrenteRepository repository;
    private final UtilisateurCourantService utilisateurCourant;
    private final OperationService operationService;
    private final fr.tlprice.comptes.ComptesService comptes;

    public OperationController(OperationRecurrenteRepository repository,
                               UtilisateurCourantService utilisateurCourant,
                               OperationService operationService,
                               fr.tlprice.comptes.ComptesService comptes) {
        this.repository = repository;
        this.utilisateurCourant = utilisateurCourant;
        this.operationService = operationService;
        this.comptes = comptes;
    }

    @GetMapping
    public List<OperationRecurrente> lister() {
        return repository.findByUtilisateurOrderByLibelleAsc(utilisateurCourant.recuperer());
    }

    public record Virement(String libelle, BigDecimal montant, fr.tlprice.entities.Frequence frequence,
                           Integer jourDuMois, fr.tlprice.entities.Categorie categorie,
                           LocalDate dateDebut, LocalDate dateFin, Long depuis, Long vers) {}

    /** Virement regulier entre deux de ses comptes : un debit et un credit lies. */
    @PostMapping("/virement")
    public List<OperationRecurrente> creerVirement(@RequestBody Virement v) {
        var utilisateur = utilisateurCourant.recuperer();
        Long depuis = comptes.resoudre(utilisateur, v.depuis()).getId();
        Long vers = comptes.resoudre(utilisateur, v.vers()).getId();
        if (depuis.equals(vers)) throw new IllegalArgumentException("Choisis deux comptes differents.");
        if (v.montant() == null || v.montant().signum() <= 0) throw new IllegalArgumentException("Montant invalide.");
        if (v.libelle() == null || v.libelle().isBlank()) throw new IllegalArgumentException("Libelle manquant.");
        if (v.frequence() == null || v.dateDebut() == null) throw new IllegalArgumentException("Frequence et date requises.");

        OperationRecurrente debit = moitie(utilisateur, v, fr.tlprice.entities.TypeOperation.DEBIT, depuis);
        OperationRecurrente credit = moitie(utilisateur, v, fr.tlprice.entities.TypeOperation.CREDIT, vers);
        debit = repository.save(debit);
        credit = repository.save(credit);
        debit.setVirementPartenaireId(credit.getId());
        credit.setVirementPartenaireId(debit.getId());
        return List.of(repository.save(debit), repository.save(credit));
    }

    private static OperationRecurrente moitie(Utilisateur u, Virement v, fr.tlprice.entities.TypeOperation type, Long compteId) {
        OperationRecurrente op = new OperationRecurrente();
        op.setUtilisateur(u);
        op.setLibelle(v.libelle().trim());
        op.setMontant(v.montant());
        op.setType(type);
        op.setFrequence(v.frequence());
        op.setJourDuMois(v.frequence() == fr.tlprice.entities.Frequence.MENSUELLE ? v.jourDuMois() : null);
        op.setCategorie(v.categorie() != null ? v.categorie() : fr.tlprice.entities.Categorie.EPARGNE);
        op.setDateDebut(v.dateDebut());
        op.setDateFin(v.dateFin());
        op.setActive(true);
        op.setCompteId(compteId);
        return op;
    }

    @PostMapping
    public OperationRecurrente creer(@RequestBody @Valid OperationRecurrente operation) {
        var utilisateur = utilisateurCourant.recuperer();
        operation.setId(null);
        operation.setVirementPartenaireId(null);
        operation.setUtilisateur(utilisateur);
        operation.setCompteId(comptes.resoudre(utilisateur, operation.getCompteId()).getId());
        return repository.save(operation);
    }

    @PutMapping("/{id}")
    public OperationRecurrente modifier(@PathVariable Long id,
                                        @RequestBody @Valid OperationRecurrente modif) {
        Utilisateur utilisateur = utilisateurCourant.recuperer();
        OperationRecurrente operation = repository.findByIdAndUtilisateur(id, utilisateur)
            .orElseThrow(() -> new IllegalStateException("Operation introuvable"));
        operation.setLibelle(modif.getLibelle());
        operation.setMontant(modif.getMontant());
        operation.setType(modif.getType());
        operation.setFrequence(modif.getFrequence());
        operation.setJourDuMois(modif.getJourDuMois());
        operation.setCategorie(modif.getCategorie());
        operation.setDateDebut(modif.getDateDebut());
        operation.setDateFin(modif.getDateFin());
        operation.setActive(modif.isActive());
        operation.setCompteId(comptes.resoudre(utilisateur, modif.getCompteId()).getId());
        // Virement : l autre moitie suit (meme montant, memes dates), sens oppose, son propre compte.
        if (operation.getVirementPartenaireId() != null) {
            repository.findByIdAndUtilisateur(operation.getVirementPartenaireId(), utilisateur).ifPresent(p -> {
                p.setLibelle(operation.getLibelle());
                p.setMontant(operation.getMontant());
                p.setType(operation.getType() == fr.tlprice.entities.TypeOperation.DEBIT
                    ? fr.tlprice.entities.TypeOperation.CREDIT : fr.tlprice.entities.TypeOperation.DEBIT);
                p.setFrequence(operation.getFrequence());
                p.setJourDuMois(operation.getJourDuMois());
                p.setCategorie(operation.getCategorie());
                p.setDateDebut(operation.getDateDebut());
                p.setDateFin(operation.getDateFin());
                p.setActive(operation.isActive());
                repository.save(p);
            });
        }
        return repository.save(operation);
    }

    /** Ce que la suppression emportera, pour prevenir avant d agir. */
    @GetMapping("/{id}/impact")
    public Map<String, Object> impact(@PathVariable Long id) {
        return operationService.impactSuppression(utilisateurCourant.recuperer(), id);
    }

    /**
     * Supprime l operation et ses dependances. Passe par le service : deux
     * tables la referencent par cle etrangere, la suppression directe echoue.
     */
    @DeleteMapping("/{id}")
    public Map<String, Object> supprimer(@PathVariable Long id) {
        return operationService.supprimer(utilisateurCourant.recuperer(), id);
    }

    /** Renomme uniquement le libelle d une operation existante. */
    @PatchMapping("/{id}/libelle")
    public OperationRecurrente renommer(@PathVariable Long id,
                                        @RequestBody Map<String, String> corps) {
        String nouveau = corps.get("libelle");
        if (nouveau == null || nouveau.isBlank()) {
            throw new IllegalArgumentException("Libelle manquant");
        }
        OperationRecurrente op = repository.findByIdAndUtilisateur(id, utilisateurCourant.recuperer())
            .orElseThrow(() -> new IllegalStateException("Operation introuvable"));
        op.setLibelle(nouveau.trim());
        return repository.save(op);
    }

}
