package fr.tlprice.banque;

import com.fasterxml.jackson.databind.JsonNode;
import fr.tlprice.entities.Compte;
import fr.tlprice.entities.ConnexionBancaire;
import fr.tlprice.entities.Utilisateur;
import fr.tlprice.services.SoldeService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/** Recupere le solde aupres de la banque et met a jour le compte local. */
@Service
public class SoldeBancaireService {

    private final ConnexionBancaireService connexions;
    private final EnableBankingClient client;
    private final SoldeService soldeService;

    public SoldeBancaireService(ConnexionBancaireService connexions, EnableBankingClient client,
                                SoldeService soldeService) {
        this.connexions = connexions;
        this.client = client;
        this.soldeService = soldeService;
    }

    public Compte actualiser(Utilisateur utilisateur) {
        ConnexionBancaire connexion = connexions.connexionValide(utilisateur);
        JsonNode reponse = client.soldes(utilisateur, connexion.getAccountUid());
        if (reponse == null || reponse.get("balances") == null) {
            throw new IllegalStateException("Reponse inattendue d Enable Banking : " + reponse);
        }
        BigDecimal solde = choisirSolde(reponse.get("balances"));
        if (solde == null) {
            throw new IllegalStateException("Aucun solde exploitable renvoye par la banque.");
        }
        return soldeService.mettreAJourSolde(utilisateur, solde);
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
