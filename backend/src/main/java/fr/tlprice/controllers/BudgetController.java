package fr.tlprice.controllers;

import fr.tlprice.entities.Categorie;
import fr.tlprice.services.BudgetService;
import fr.tlprice.services.UtilisateurCourantService;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Budgets mensuels par categorie : suivi du mois en cours et reglage. */
@RestController
@RequestMapping("/api/budgets")
public class BudgetController {

    private final BudgetService budgets;
    private final UtilisateurCourantService utilisateurCourant;

    public BudgetController(BudgetService budgets, UtilisateurCourantService utilisateurCourant) {
        this.budgets = budgets;
        this.utilisateurCourant = utilisateurCourant;
    }

    @GetMapping
    public List<BudgetService.Suivi> suivi() {
        return budgets.suivi(utilisateurCourant.recuperer());
    }

    /** montant absent ou 0 : le budget est retire. */
    @PutMapping("/{categorie}")
    public List<BudgetService.Suivi> definir(@PathVariable Categorie categorie,
                                             @RequestBody Map<String, BigDecimal> corps) {
        var u = utilisateurCourant.recuperer();
        budgets.definir(u, categorie, corps.get("montant"));
        return budgets.suivi(u);
    }
}
