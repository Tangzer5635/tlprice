package fr.tlprice.securite;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Plusieurs comptes : projection par compte, vue « Tous », Apple Pay selon la carte. */
@SpringBootTest
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@TestPropertySource(properties = {
    "spring.datasource.url=jdbc:h2:mem:multicomptes;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "tlprice.cle-chiffrement=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
    "tlprice.sauvegarde.repertoire=target/sauvegardes-test"
})
class MultiComptesIntegrationTest {

    private static MockHttpSession session;
    private static long principal;
    private static long livret;
    private static long revolut;

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private JsonNode lire(MvcResult r) throws Exception {
        return json.readTree(r.getResponse().getContentAsString());
    }

    private JsonNode projection(String compte) throws Exception {
        String date = LocalDate.now(java.time.ZoneId.of("Europe/Paris")).plusDays(40).toString();
        return lire(mvc.perform(get("/api/solde/projete?date=" + date + (compte == null ? "" : "&compte=" + compte))
            .session(session)).andExpect(status().isOk()).andReturn());
    }

    @Test
    @Order(1)
    void troisComptes() throws Exception {
        mvc.perform(post("/api/auth/inscription").with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"multi@exemple.fr\",\"motDePasse\":\"motdepasse-solide\"}")).andExpect(status().isOk());
        session = (MockHttpSession) mvc.perform(post("/api/auth/login").with(csrf())
            .param("username", "multi@exemple.fr").param("password", "motdepasse-solide"))
            .andExpect(status().isOk()).andReturn().getRequest().getSession(false);

        JsonNode liste = lire(mvc.perform(get("/api/comptes").session(session)).andReturn());
        assertThat(liste).hasSize(1);
        assertThat(liste.get(0).get("principal").asBoolean()).isTrue();
        principal = liste.get(0).get("id").asLong();

        livret = lire(mvc.perform(post("/api/comptes").session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"nom\":\"Livret A\",\"type\":\"EPARGNE\",\"solde\":1000}"))
            .andExpect(status().isOk()).andReturn()).get("id").asLong();
        revolut = lire(mvc.perform(post("/api/comptes").session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"nom\":\"Revolut\",\"type\":\"COURANT\",\"solde\":200}"))
            .andExpect(status().isOk()).andReturn()).get("id").asLong();
        mvc.perform(put("/api/comptes/" + revolut).session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"motsCarte\":\"revolut\"}")).andExpect(status().isOk());
    }

    @Test
    @Order(2)
    void chaqueCompteSaProjection() throws Exception {
        String demain = LocalDate.now(java.time.ZoneId.of("Europe/Paris")).plusDays(1).toString();
        mvc.perform(post("/api/operations").session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"libelle\":\"Versement livret\",\"montant\":50,\"type\":\"CREDIT\",\"frequence\":\"ANNUELLE\","
                + "\"categorie\":\"EPARGNE\",\"dateDebut\":\"" + demain + "\",\"active\":true,\"compteId\":" + livret + "}"))
            .andExpect(status().isOk());

        assertThat(projection(String.valueOf(livret)).get("soldeProjete").decimalValue()).isEqualByComparingTo("1050");
        assertThat(projection(String.valueOf(principal)).get("soldeProjete").decimalValue()).isEqualByComparingTo("0");
        assertThat(projection(String.valueOf(revolut)).get("soldeProjete").decimalValue()).isEqualByComparingTo("200");
        // Tous : 0 + 1050 + 200
        assertThat(projection(null).get("soldeProjete").decimalValue()).isEqualByComparingTo("1250");
    }

    @Test
    @Order(3)
    void applePaySelonLaCarte() throws Exception {
        String cle = lire(mvc.perform(post("/api/raccourci/cle").session(session).with(csrf())).andReturn()).get("cle").asText();
        mvc.perform(post("/api/raccourci/paiement").header("Authorization", "Bearer " + cle)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"montant\":\"20,00\",\"marchand\":\"Cafe\",\"carte\":\"Revolut Metal\"}"))
            .andExpect(status().isCreated());
        mvc.perform(post("/api/raccourci/paiement").header("Authorization", "Bearer " + cle)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"montant\":\"5,00\",\"marchand\":\"Boulangerie\",\"carte\":\"Visa Classic\"}"))
            .andExpect(status().isCreated());

        assertThat(projection(String.valueOf(revolut)).get("soldeProjete").decimalValue()).isEqualByComparingTo("180");
        assertThat(projection(String.valueOf(principal)).get("soldeProjete").decimalValue()).isEqualByComparingTo("-5");
    }

    @Test
    @Order(4)
    void supprimerUnCompteManuelGardeSesOperations() throws Exception {
        mvc.perform(delete("/api/comptes/" + livret).session(session).with(csrf())).andExpect(status().isOk());
        JsonNode ops = lire(mvc.perform(get("/api/operations").session(session)).andReturn());
        assertThat(ops).hasSize(1);
        assertThat(ops.get(0).get("compteId").asLong()).isEqualTo(principal);
        // Le compte principal ne peut pas etre supprime.
        mvc.perform(delete("/api/comptes/" + principal).session(session).with(csrf()))
            .andExpect(status().is4xxClientError());
    }

    @Test
    @Order(5)
    void unVirementCreeLeDebitEtLeCreditLies() throws Exception {
        var avantCourant = projection(String.valueOf(principal)).get("soldeProjete").decimalValue();
        var avantRevolut = projection(String.valueOf(revolut)).get("soldeProjete").decimalValue();
        var avantTous = projection(null).get("soldeProjete").decimalValue();

        String demain = LocalDate.now(java.time.ZoneId.of("Europe/Paris")).plusDays(1).toString();
        JsonNode paire = lire(mvc.perform(post("/api/operations/virement").session(session).with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"libelle\":\"Vers Revolut\",\"montant\":30,\"frequence\":\"ANNUELLE\",\"dateDebut\":\"" + demain
                + "\",\"depuis\":" + principal + ",\"vers\":" + revolut + "}"))
            .andExpect(status().isOk()).andReturn());
        assertThat(paire).hasSize(2);
        long debit = paire.get(0).get("id").asLong();

        assertThat(projection(String.valueOf(principal)).get("soldeProjete").decimalValue())
            .isEqualByComparingTo(avantCourant.subtract(new java.math.BigDecimal("30")));
        assertThat(projection(String.valueOf(revolut)).get("soldeProjete").decimalValue())
            .isEqualByComparingTo(avantRevolut.add(new java.math.BigDecimal("30")));
        // Tous : un virement interne ne change rien.
        assertThat(projection(null).get("soldeProjete").decimalValue()).isEqualByComparingTo(avantTous);

        // Modifier le montant d une moitie modifie l autre.
        JsonNode op = paire.get(0);
        ((com.fasterxml.jackson.databind.node.ObjectNode) op).put("montant", 40);
        mvc.perform(put("/api/operations/" + debit).session(session).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(op.toString())).andExpect(status().isOk());
        assertThat(projection(String.valueOf(revolut)).get("soldeProjete").decimalValue())
            .isEqualByComparingTo(avantRevolut.add(new java.math.BigDecimal("40")));

        // Supprimer l une supprime les deux.
        mvc.perform(delete("/api/operations/" + debit).session(session).with(csrf())).andExpect(status().isOk());
        assertThat(projection(String.valueOf(revolut)).get("soldeProjete").decimalValue()).isEqualByComparingTo(avantRevolut);
        assertThat(projection(String.valueOf(principal)).get("soldeProjete").decimalValue()).isEqualByComparingTo(avantCourant);
    }

    @Test
    @Order(6)
    void siriLitCeQuIlReste() throws Exception {
        mvc.perform(get("/api/raccourci/reste")).andExpect(status().isUnauthorized());
        String cle = lire(mvc.perform(post("/api/raccourci/cle").session(session).with(csrf())).andReturn()).get("cle").asText();
        JsonNode r = lire(mvc.perform(get("/api/raccourci/reste").header("Authorization", "Bearer " + cle))
            .andExpect(status().isOk()).andReturn());
        assertThat(r.get("comptes")).hasSize(2);
        assertThat(r.get("message").asText()).contains("Compte courant").contains("Revolut").contains("Total");
    }

    @Test
    @Order(7)
    void budgetSuitLesDepensesDuMois() throws Exception {
        JsonNode suivi = lire(mvc.perform(put("/api/budgets/AUTRE").session(session).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content("{\"montant\":100}"))
            .andExpect(status().isOk()).andReturn());
        assertThat(suivi).hasSize(1);
        // Les deux paiements Apple Pay du test 3 (20 + 5), categorie Autre, pas encore a la banque.
        assertThat(suivi.get(0).get("depense").decimalValue()).isEqualByComparingTo("25");
        assertThat(suivi.get(0).get("budget").decimalValue()).isEqualByComparingTo("100");
        // 0 : le budget est retire.
        JsonNode vide = lire(mvc.perform(put("/api/budgets/AUTRE").session(session).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content("{\"montant\":0}")).andReturn());
        assertThat(vide).isEmpty();
    }

    @Test
    @Order(8)
    void unPaiementIllisibleEstRefuseProprement() throws Exception {
        String cle = lire(mvc.perform(post("/api/raccourci/cle").session(session).with(csrf())).andReturn()).get("cle").asText();
        for (String corps : new String[]{"pas du json", "{\"montant\":\"\"}", "null"}) {
            mvc.perform(post("/api/raccourci/paiement").header("Authorization", "Bearer " + cle)
                .contentType(MediaType.APPLICATION_JSON).content(corps)).andExpect(status().isBadRequest());
        }
        JsonNode statut = lire(mvc.perform(get("/api/raccourci/cle").session(session)).andReturn());
        assertThat(statut.hasNonNull("dernierPaiement")).isTrue();
    }
}
