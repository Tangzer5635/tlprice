package fr.tlprice.controllers;

import fr.tlprice.dto.SoldeProjeteDto;
import fr.tlprice.entities.Compte;
import fr.tlprice.services.HistoriqueSoldeService;
import fr.tlprice.services.SoldeService;
import fr.tlprice.services.UtilisateurCourantService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/solde")
public class SoldeController {

    private final SoldeService soldeService;
    private final HistoriqueSoldeService historique;
    private final UtilisateurCourantService utilisateurCourant;

    public SoldeController(SoldeService soldeService,
                           HistoriqueSoldeService historique,
                           UtilisateurCourantService utilisateurCourant) {
        this.soldeService = soldeService;
        this.historique = historique;
        this.utilisateurCourant = utilisateurCourant;
    }

    @GetMapping
    public Compte recuperer() {
        return soldeService.recupererCompte(utilisateurCourant.recuperer());
    }

    /**
     * @param scenario hypothese a superposer, ou absent pour la projection reelle
     */
    @GetMapping("/projete")
    public SoldeProjeteDto projete(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Long scenario,
            @RequestParam(required = false) Long compte) {
        return soldeService.calculerSoldeProjete(
            utilisateurCourant.recuperer(), date, scenario, compte);
    }

}
