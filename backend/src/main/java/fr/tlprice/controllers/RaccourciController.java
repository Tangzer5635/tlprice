package fr.tlprice.controllers;

import fr.tlprice.entities.Transaction;
import fr.tlprice.notifications.NotificationPaiementService;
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
    private final NotificationPaiementService notificationPaiement;
    private final fr.tlprice.comptes.ComptesService comptes;

    public RaccourciController(RaccourciService raccourciService,
                               UtilisateurCourantService utilisateurCourant,
                               NotificationPaiementService notificationPaiement,
                               fr.tlprice.comptes.ComptesService comptes) {
        this.raccourciService = raccourciService;
        this.utilisateurCourant = utilisateurCourant;
        this.notificationPaiement = notificationPaiement;
        this.comptes = comptes;
    }

    /**
     * « Dis Siri, combien il me reste ? » : le Raccourci (ou un widget) lit
     * ce qu il reste aujourd hui et a la fin du mois, compte par compte.
     * Meme cle que pour les paiements. message = phrase prete a etre lue.
     */
    @GetMapping("/reste")
    public ResponseEntity<Map<String, Object>> reste(
            @RequestHeader(value = "Authorization", required = false) String autorisation,
            @RequestParam(value = "cle", required = false) String cleParametre) {
        String cle = extraireCle(autorisation);
        if (cle == null) cle = extraireCle(cleParametre);
        var utilisateur = cle == null ? java.util.Optional.<fr.tlprice.entities.Utilisateur>empty()
            : raccourciService.authentifier(cle);
        if (utilisateur.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message",
                "Cle absente ou revoquee : recopie la cle tlp_... depuis Reglages."));
        }
        var u = utilisateur.get();
        java.util.List<Map<String, Object>> parCompte = new java.util.ArrayList<>();
        java.math.BigDecimal total = java.math.BigDecimal.ZERO, totalFin = java.math.BigDecimal.ZERO;
        StringBuilder phrase = new StringBuilder();
        var actifs = comptes.actifs(u).stream()
            .sorted(java.util.Comparator.comparing((fr.tlprice.entities.Compte c) -> !c.isPrincipal()))
            .toList();
        for (var c : actifs) {
            var r = notificationPaiement.calculerReste(u, c.getId());
            total = total.add(r.aujourdhui());
            totalFin = totalFin.add(r.finDeMois());
            Map<String, Object> ligne = new LinkedHashMap<>();
            ligne.put("compte", c.getNom());
            ligne.put("aujourdhui", r.aujourdhui());
            ligne.put("finDeMois", r.finDeMois());
            parCompte.add(ligne);
            if (phrase.isEmpty()) {
                phrase.append(actifs.size() > 1 ? c.getNom() + " : " : "Il te reste ")
                    .append(fr.tlprice.notifications.Formats.euros(r.aujourdhui()))
                    .append(", ").append(fr.tlprice.notifications.Formats.euros(r.finDeMois()))
                    .append(" à la fin du mois.");
            } else {
                phrase.append(" ").append(c.getNom()).append(" : ")
                    .append(fr.tlprice.notifications.Formats.euros(r.aujourdhui())).append(".");
            }
        }
        if (actifs.size() > 1) {
            phrase.append(" Total : ").append(fr.tlprice.notifications.Formats.euros(total)).append(".");
        }
        Map<String, Object> reponse = new LinkedHashMap<>();
        reponse.put("message", phrase.toString());
        reponse.put("aujourdhui", total);
        reponse.put("finDeMois", totalFin);
        reponse.put("comptes", parCompte);
        return ResponseEntity.ok(reponse);
    }

    @PostMapping("/paiement")
    public ResponseEntity<Map<String, Object>> paiement(
            @RequestHeader(value = "Authorization", required = false) String autorisation,
            @RequestBody(required = false) String brut) {
        // Lu a la main : un corps illisible doit laisser une trace, pas un 400 muet.
        Map<String, Object> corps = lireCorps(brut);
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
        RaccourciService.Resultat resultat;
        try {
            resultat = raccourciService.enregistrerPaiement(utilisateur.get(), corps);
        } catch (IllegalArgumentException e) {
            log.warn("Paiement Apple Pay illisible : {} (champs recus : {})", e.getMessage(), corps.keySet());
            notificationPaiement.paiementIllisible(utilisateur.get());
            throw e;
        }
        Transaction t = resultat.transaction();

        // Notification sur les appareils abonnes, une seule fois par paiement
        // (un double envoi du Raccourci ne redeclenche pas de notification).
        NotificationPaiementService.Reste reste = resultat.nouveau()
            ? notificationPaiement.notifier(utilisateur.get(), t)
            : null;

        // Reponse courte : le Raccourci peut aussi l afficher.
        Map<String, Object> reponse = new LinkedHashMap<>();
        reponse.put("id", t.getId());
        reponse.put("libelle", t.getLibelle());
        reponse.put("montant", t.getMontant());
        String message = t.getLibelle() + " : " + t.getMontant().toPlainString().replace('.', ',')
            + " EUR ajoute au calendrier";
        if (reste != null) {
            reponse.put("resteAujourdhui", reste.aujourdhui());
            reponse.put("resteFinDeMois", reste.finDeMois());
            message += ". " + reste.texte();
        }
        reponse.put("message", message);
        return ResponseEntity.status(HttpStatus.CREATED).body(reponse);
    }

    private static final com.fasterxml.jackson.databind.ObjectMapper JSON =
        new com.fasterxml.jackson.databind.ObjectMapper();

    /** Le JSON recu, ou une table vide (journalisee) s il est absent ou illisible. */
    static Map<String, Object> lireCorps(String brut) {
        if (brut != null && !brut.isBlank()) {
            try {
                Map<String, Object> lu = JSON.readValue(brut,
                    new com.fasterxml.jackson.core.type.TypeReference<LinkedHashMap<String, Object>>() {});
                if (lu != null) return lu;
            } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
                log.warn("Raccourci : corps JSON illisible ({} caracteres)", brut.length());
                return Map.of();
            }
        }
        log.warn("Raccourci : corps vide");
        return Map.of();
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
        raccourciService.dernierPaiement(utilisateurCourant.recuperer()).ifPresent(d -> r.put("dernierPaiement", d));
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
