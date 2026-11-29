package fr.tlprice.banque;

import com.fasterxml.jackson.databind.JsonNode;
import fr.tlprice.entities.Compte;
import fr.tlprice.entities.ConnexionBancaire;
import fr.tlprice.entities.Utilisateur;
import fr.tlprice.repositories.CompteRepository;
import fr.tlprice.services.SoldeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** Recupere le solde de chaque compte bancaire et met a jour les comptes locaux. */
@Service
public class SoldeBancaireService {

    private static final Logger log = LoggerFactory.getLogger(SoldeBancaireService.class);

    private final ConnexionBancaireService connexions;
    private final EnableBankingClient client;
    private final CompteRepository comptes;
    private final SoldeService soldeService;

    public SoldeBancaireService(ConnexionBancaireService connexions, EnableBankingClient client,
                                CompteRepository comptes, SoldeService soldeService) {
        this.connexions = connexions;
        this.client = client;
        this.comptes = comptes;
        this.soldeService = soldeService;
    }

    /**
     * Met a jour tous les comptes des banques connectees. Echoue seulement si
     * aucun solde n a pu etre lu : une banque en panne n empeche pas l autre.
     *
     * @return les comptes mis a jour
     */
    public List<Compte> actualiser(Utilisateur utilisateur) {
        List<ConnexionBancaire> valides = connexions.connexionsValides(utilisateur);
        if (valides.isEmpty()) {
            throw new IllegalStateException("Aucune banque connectee (ou consentement expire). Connecte ta banque.");
        }
        List<Compte> misAJour = new ArrayList<>();
        String derniereErreur = null;
        for (ConnexionBancaire cx : valides) {
            for (Compte compte : comptes.findByConnexionId(cx.getId())) {
                if (compte.getUidBancaire() == null || !compte.isActif()) continue;
                try {
                    completerDetails(utilisateur, compte);
                    JsonNode reponse = client.soldes(utilisateur, compte.getUidBancaire());
                    BigDecimal solde = reponse == null ? null : choisirSolde(reponse.path("balances"));
                    if (solde == null) throw new IllegalStateException("aucun solde exploitable");
                    misAJour.add(soldeService.mettreAJourSolde(compte, solde));
                } catch (Exception e) {
                    derniereErreur = cx.getNomBanque() + " : " + e.getMessage();
                    log.warn("Solde du compte {} non lu ({})", compte.getId(), derniereErreur);
                }
            }
        }
        if (misAJour.isEmpty() && derniereErreur != null) {
            throw new IllegalStateException("Synchronisation impossible — " + derniereErreur);
        }
        return misAJour;
    }

    /** Premiere fois : on recupere l IBAN (masque) pour reconnaitre le compte plus tard. */
    private void completerDetails(Utilisateur utilisateur, Compte compte) {
        if (compte.getIbanMasque() != null) return;
        try {
            JsonNode d = client.detailsCompte(utilisateur, compte.getUidBancaire());
            String masque = ConnexionBancaireService.masquer(d.path("account_id").path("iban").asText(null));
            if (masque != null) {
                compte.setIbanMasque(masque);
                comptes.save(compte);
            }
        } catch (Exception e) {
            log.debug("Details du compte {} indisponibles : {}", compte.getId(), e.getMessage());
        }
    }

    /** Preference : disponible (ITAV) > attendu (XPCD) > comptabilise (CLBD) > premier venu. */
    static BigDecimal choisirSolde(JsonNode soldes) {
        BigDecimal itav = null, xpcd = null, clbd = null, premier = null;
        for (JsonNode b : soldes) {
            String montant = b.path("balance_amount").path("amount").asText(null);
            if (montant == null) continue;
            BigDecimal valeur = new BigDecimal(montant);
            if (premier == null) premier = valeur;
            switch (b.path("balance_type").asText("")) {
                case "ITAV" -> itav = valeur;
                case "XPCD" -> xpcd = valeur;
                case "CLBD" -> clbd = valeur;
                default -> { }
            }
        }
        if (itav != null) return itav;
        if (xpcd != null) return xpcd;
        return clbd != null ? clbd : premier;
    }
}
