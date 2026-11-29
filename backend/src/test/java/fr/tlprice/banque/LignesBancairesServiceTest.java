package fr.tlprice.banque;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import fr.tlprice.entities.LigneBancaire;
import fr.tlprice.entities.TypeOperation;
import fr.tlprice.entities.Utilisateur;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LignesBancairesServiceTest {

    private static List<JsonNode> json(String... transactions) throws Exception {
        ObjectMapper m = new ObjectMapper();
        List<JsonNode> r = new ArrayList<>();
        for (String t : transactions) r.add(m.readTree(t));
        return r;
    }

    @Test
    @DisplayName("Une transaction Enable Banking devient une ligne en cache")
    void conversion() throws Exception {
        List<LigneBancaire> l = LignesBancairesService.convertir(new Utilisateur(), json(
            "{\"entry_reference\":\"ABC123\",\"booking_date\":\"2026-11-20\","
                + "\"transaction_amount\":{\"amount\":\"-12.50\",\"currency\":\"EUR\"},"
                + "\"credit_debit_indicator\":\"DBIT\",\"remittance_information\":[\"CB BOULANGERIE\",\"PARIS\"]}",
            "{\"entry_reference\":\"XYZ\",\"booking_date\":\"2026-11-25\","
                + "\"transaction_amount\":{\"amount\":\"1850.00\"},\"credit_debit_indicator\":\"CRDT\","
                + "\"debtor\":{\"name\":\"ACME SAS\"}}"));

        assertThat(l).hasSize(2);
        assertThat(l.get(0).getReference()).isEqualTo("ABC123");
        assertThat(l.get(0).getMontant()).isEqualByComparingTo(new BigDecimal("12.50"));
        assertThat(l.get(0).getType()).isEqualTo(TypeOperation.DEBIT);
        assertThat(l.get(0).getLibelle()).isEqualTo("CB BOULANGERIE PARIS");
        assertThat(l.get(0).getDateOperation()).isEqualTo(LocalDate.parse("2026-11-20"));
        assertThat(l.get(1).getType()).isEqualTo(TypeOperation.CREDIT);
        assertThat(l.get(1).getLibelle()).isEqualTo("ACME SAS");
    }

    @Test
    @DisplayName("Sans identifiant bancaire, deux achats identiques gardent des references distinctes et stables")
    void referenceDeSecours() throws Exception {
        String cafe = "{\"booking_date\":\"2026-11-20\",\"transaction_amount\":{\"amount\":\"-2.10\"},"
            + "\"credit_debit_indicator\":\"DBIT\",\"remittance_information\":[\"CB CAFE\"]}";
        List<LigneBancaire> premier = LignesBancairesService.convertir(new Utilisateur(), json(cafe, cafe));
        List<LigneBancaire> second = LignesBancairesService.convertir(new Utilisateur(), json(cafe, cafe));

        assertThat(premier.get(0).getReference()).isNotEqualTo(premier.get(1).getReference());
        // Recharger le meme releve redonne les memes references : pas de doublon en cache.
        assertThat(second.get(0).getReference()).isEqualTo(premier.get(0).getReference());
        assertThat(second.get(1).getReference()).isEqualTo(premier.get(1).getReference());
    }
}
