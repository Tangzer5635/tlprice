package fr.tlprice.controllers;

import fr.tlprice.dto.AbonnementDetecteDto;
import fr.tlprice.services.DetectionAbonnementService;
import fr.tlprice.services.UtilisateurCourantService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Detection des abonnements dans l historique bancaire. */
@RestController
@RequestMapping("/api/abonnements")
public class AbonnementController {

    private final DetectionAbonnementService detectionService;
    private final UtilisateurCourantService utilisateurCourant;

    public AbonnementController(DetectionAbonnementService detectionService,
                                UtilisateurCourantService utilisateurCourant) {
        this.detectionService = detectionService;
        this.utilisateurCourant = utilisateurCourant;
    }

    /** Analyse l historique et ajoute au calendrier les abonnements nouveaux. */
    @PostMapping("/detecter")
    public List<AbonnementDetecteDto> detecter() {
        return detectionService.ajouterNouveaux(utilisateurCourant.recuperer());
    }
}
