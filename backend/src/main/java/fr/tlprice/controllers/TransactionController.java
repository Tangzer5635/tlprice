package fr.tlprice.controllers;

import fr.tlprice.entities.LigneBancaire;
import fr.tlprice.entities.Transaction;
import fr.tlprice.entities.Utilisateur;
import fr.tlprice.repositories.LigneBancaireRepository;
import fr.tlprice.repositories.TransactionRepository;
import fr.tlprice.services.UtilisateurCourantService;
import jakarta.validation.Valid;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Depenses et rentrees ponctuelles : creees depuis l import ou par le
 * Raccourci Apple Pay, visibles dans le solde et le calendrier.
 */
@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

    private final TransactionRepository repository;
    private final LigneBancaireRepository lignes;
    private final UtilisateurCourantService utilisateurCourant;

    public TransactionController(TransactionRepository repository, LigneBancaireRepository lignes,
                                 UtilisateurCourantService utilisateurCourant) {
        this.repository = repository;
        this.lignes = lignes;
        this.utilisateurCourant = utilisateurCourant;
    }

    @GetMapping
    public List<Transaction> lister() {
        return repository.findByUtilisateurOrderByDateOperationDesc(utilisateurCourant.recuperer());
    }

    @PostMapping
    public Transaction creer(@RequestBody @Valid Transaction transaction) {
        transaction.setId(null);
        transaction.setUtilisateur(utilisateurCourant.recuperer());
        return repository.save(transaction);
    }

    @DeleteMapping("/{id}")
    @Transactional
    public Map<String, Boolean> supprimer(@PathVariable Long id) {
        Utilisateur utilisateur = utilisateurCourant.recuperer();
        Transaction transaction = repository.findByIdAndUtilisateur(id, utilisateur)
            .orElseThrow(() -> new IllegalStateException("Transaction introuvable"));
        lignes.delier(utilisateur, LigneBancaire.Lien.PONCTUELLE, id);
        repository.delete(transaction);
        return Map.of("supprime", true);
    }

    /** Renomme uniquement le libelle. */
    @PatchMapping("/{id}/libelle")
    public Transaction renommer(@PathVariable Long id,
                                @RequestBody Map<String, String> corps) {
        String nouveau = corps.get("libelle");
        if (nouveau == null || nouveau.isBlank()) {
            throw new IllegalArgumentException("Libelle manquant");
        }
        Transaction tr = repository.findByIdAndUtilisateur(id, utilisateurCourant.recuperer())
            .orElseThrow(() -> new IllegalStateException("Transaction introuvable"));
        tr.setLibelle(nouveau.trim());
        return repository.save(tr);
    }
}
