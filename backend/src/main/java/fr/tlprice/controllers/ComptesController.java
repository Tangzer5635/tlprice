package fr.tlprice.controllers;

import fr.tlprice.comptes.ComptesService;
import fr.tlprice.entities.Compte;
import fr.tlprice.services.HistoriqueSoldeService;
import fr.tlprice.services.UtilisateurCourantService;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Les comptes : liste, comptes manuels, nom, type, compte principal, carte Apple Pay. */
@RestController
@RequestMapping("/api/comptes")
public class ComptesController {

    private final ComptesService comptes;
    private final HistoriqueSoldeService historique;
    private final UtilisateurCourantService utilisateurCourant;

    public ComptesController(ComptesService comptes, HistoriqueSoldeService historique,
                             UtilisateurCourantService utilisateurCourant) {
        this.comptes = comptes;
        this.historique = historique;
        this.utilisateurCourant = utilisateurCourant;
    }

    /** Tous les comptes, masques compris (l ecran Reglages les montre). */
    @GetMapping
    public List<Compte> lister() {
        var u = utilisateurCourant.recuperer();
        comptes.principal(u);
        return comptes.lister(u);
    }

    public record NouveauCompte(String nom, Compte.Type type, BigDecimal solde) {}

    /** Compte manuel : un livret que la banque ne partage pas, par exemple. */
    @PostMapping
    public Compte creer(@RequestBody NouveauCompte corps) {
        var u = utilisateurCourant.recuperer();
        Compte c = comptes.creerManuel(u, corps.nom(), corps.type(), corps.solde());
        historique.capturer(u);
        return c;
    }

    @PutMapping("/{id}")
    public Compte modifier(@PathVariable Long id, @RequestBody ComptesService.ModificationCompte corps) {
        var u = utilisateurCourant.recuperer();
        Compte c = comptes.modifier(u, id, corps);
        if (corps.solde() != null) historique.capturer(u);
        return c;
    }

    @DeleteMapping("/{id}")
    public Map<String, Boolean> supprimer(@PathVariable Long id) {
        comptes.supprimer(utilisateurCourant.recuperer(), id);
        return Map.of("supprime", true);
    }
}
