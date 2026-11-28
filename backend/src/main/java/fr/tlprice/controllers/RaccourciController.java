package fr.tlprice.controllers;

import fr.tlprice.entities.Transaction;
import fr.tlprice.services.RaccourciService;
import fr.tlprice.services.UtilisateurCourantService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Raccourci iPhone « Apple Pay -> tlprice ».
 *
 * POST /api/raccourci/paiement : appele par le Raccourci, authentifie par la
 *   cle personnelle (en-tete Authorization: Bearer tlp_...). Pas de session,
 *   pas de CSRF : la cle tient lieu des deux.
 * GET/POST/DELETE /api/raccourci/cle : gestion de la cle depuis l app
 *   (session classique).
 */
@RestController
@RequestMapping("/api/raccourci")
public class RaccourciController {

    private final RaccourciService raccourciService;
    private final UtilisateurCourantService utilisateurCourant;

    public RaccourciController(RaccourciService raccourciService,
                               UtilisateurCourantService utilisateurCourant) {
        this.raccourciService = raccourciService;
        this.utilisateurCourant = utilisateurCourant;
    }

    @PostMapping("/paiement")
    public ResponseEntity<Map<String, Object>> paiement(
            @RequestHeader(value = "Authorization", required = false) String autorisation,
            @RequestBody Map<String, Object> corps) {
        String cle = autorisation != null && autorisation.regionMatches(true, 0, "Bearer ", 0, 7)
            ? autorisation.substring(7).strip()
            : null;
        var utilisateur = raccourciService.authentifier(cle);
        if (utilisateur.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Map.of("message", "Cle tlprice invalide ou revoquee."));
        }
        Transaction t = raccourciService.enregistrerPaiement(utilisateur.get(), corps);
        // Reponse courte : le Raccourci peut l afficher en notification.
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
            "id", t.getId(),
            "libelle", t.getLibelle(),
            "montant", t.getMontant(),
            "message", t.getLibelle() + " : " + t.getMontant().toPlainString().replace('.', ',')
                + " EUR ajoute a tlprice"));
    }

    @GetMapping("/cle")
    public Map<String, Object> statut() {
        Map<String, Object> r = new LinkedHashMap<>();
        raccourciService.statut(utilisateurCourant.recuperer()).ifPresentOrElse(c -> {
            r.put("active", true);
            r.put("apercu", c.getApercu());
            r.put("dateCreation", c.getDateCreation());
            r.put("derniereUtilisation", c.getDerniereUtilisation());
        }, () -> r.put("active", false));
        return r;
    }

    /** Cree ou remplace la cle. Elle n est montree qu une fois. */
    @PostMapping("/cle")
    public Map<String, String> generer() {
        return Map.of("cle", raccourciService.genererCle(utilisateurCourant.recuperer()));
    }

    @DeleteMapping("/cle")
    public Map<String, Boolean> revoquer() {
        raccourciService.revoquer(utilisateurCourant.recuperer());
        return Map.of("revoquee", true);
    }
}
