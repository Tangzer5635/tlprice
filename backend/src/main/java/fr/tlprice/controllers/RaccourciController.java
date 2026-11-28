package fr.tlprice.controllers;

import fr.tlprice.entities.Transaction;
import fr.tlprice.services.RaccourciService;
import fr.tlprice.services.UtilisateurCourantService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    private static final Logger log = LoggerFactory.getLogger(RaccourciController.class);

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
        // Saisie sur un telephone, la valeur de l en-tete arrive souvent abimee :
        // « Bearer Bearer tlp_... », espace oublie, guillemets... On cherche
        // simplement la cle dedans. Repli : un champ "cle" dans le corps JSON.
        String cle = extraireCle(autorisation);
        if (cle == null && corps.get("cle") != null) cle = extraireCle(corps.get("cle").toString());

        if (cle == null) {
            String raison = autorisation == null
                ? "Aucune cle recue : ajoute l en-tete Authorization (ou un champ cle dans le JSON)."
                : "Cle mal formee : la valeur doit contenir la cle tlp_... copiee depuis Reglages.";
            log.info("Raccourci refuse : {}", autorisation == null ? "pas d en-tete" : "format");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", raison));
        }
        var utilisateur = raccourciService.authentifier(cle);
        if (utilisateur.isEmpty()) {
            String apercu = cle.substring(0, Math.min(10, cle.length()));
            log.info("Raccourci refuse : cle inconnue {}...", apercu);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message",
                "Cle inconnue (" + apercu + "...) : elle a ete remplacee ou revoquee. "
                    + "Recopie la cle actuelle depuis Reglages."));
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

    private static final java.util.regex.Pattern MOTIF_CLE =
        java.util.regex.Pattern.compile("tlp_[A-Za-z0-9_-]{20,}");

    /** Premiere cle tlp_... trouvee dans le texte, ou null. */
    static String extraireCle(String texte) {
        if (texte == null) return null;
        var m = MOTIF_CLE.matcher(texte);
        return m.find() ? m.group() : null;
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
