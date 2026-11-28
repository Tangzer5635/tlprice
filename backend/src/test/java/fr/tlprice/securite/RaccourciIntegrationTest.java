package fr.tlprice.securite;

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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Le point d entree du Raccourci iPhone est public (pas de session) : il ne
 * doit accepter QUE la cle personnelle, et cette cle ne doit rien ouvrir
 * d autre.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@TestPropertySource(properties = {
    "spring.datasource.url=jdbc:h2:mem:raccourci;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "tlprice.cle-chiffrement=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
    "tlprice.sauvegarde.repertoire=target/sauvegardes-test"
})
class RaccourciIntegrationTest {

    private static final String EMAIL = "applepay@exemple.fr";
    private static final String MDP = "motdepasse-solide";
    private static final String PAIEMENT = "{\"montant\":\"12,50 €\",\"marchand\":\"Boulangerie Paul\"}";

    private static String cle;
    private static MockHttpSession session;

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    @Test
    @Order(1)
    void creerCompteEtCle() throws Exception {
        mvc.perform(post("/api/auth/inscription").with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + EMAIL + "\",\"motDePasse\":\"" + MDP + "\"}"))
            .andExpect(status().isOk());
        MvcResult login = mvc.perform(post("/api/auth/login").with(csrf())
                .param("username", EMAIL).param("password", MDP))
            .andExpect(status().isOk()).andReturn();
        session = (MockHttpSession) login.getRequest().getSession(false);

        MvcResult r = mvc.perform(post("/api/raccourci/cle").session(session).with(csrf()))
            .andExpect(status().isOk()).andReturn();
        cle = json.readTree(r.getResponse().getContentAsString()).get("cle").asText();
        assertThat(cle).startsWith("tlp_").hasSizeGreaterThan(40);

        mvc.perform(get("/api/raccourci/cle").session(session))
            .andExpect(jsonPath("$.active").value(true))
            .andExpect(jsonPath("$.apercu").value(cle.substring(0, 10)));
    }

    @Test
    @Order(2)
    void sansCleOuAvecUneFausseCle() throws Exception {
        mvc.perform(post("/api/raccourci/paiement")
                .contentType(MediaType.APPLICATION_JSON).content(PAIEMENT))
            .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/raccourci/paiement").header("Authorization", "Bearer tlp_faux")
                .contentType(MediaType.APPLICATION_JSON).content(PAIEMENT))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @Order(3)
    void paiementCreeUneDepenseEnAttente() throws Exception {
        mvc.perform(post("/api/raccourci/paiement").header("Authorization", "Bearer " + cle)
                .contentType(MediaType.APPLICATION_JSON).content(PAIEMENT))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.libelle").value("Boulangerie Paul"))
            // Ce qu il reste, une fois la depense comptee (compte vide : -12,50).
            .andExpect(jsonPath("$.resteAujourdhui").value(-12.50))
            .andExpect(jsonPath("$.resteFinDeMois").exists())
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Il te reste")));

        // Le meme paiement renvoye aussitot (double declenchement iOS) n est pas compte deux fois.
        mvc.perform(post("/api/raccourci/paiement").header("Authorization", "Bearer " + cle)
                .contentType(MediaType.APPLICATION_JSON).content(PAIEMENT))
            .andExpect(status().isCreated());

        mvc.perform(get("/api/transactions").session(session))
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].montant").value(12.50))
            .andExpect(jsonPath("$[0].type").value("DEBIT"))
            .andExpect(jsonPath("$[0].debiteeEnBanque").value(false))
            .andExpect(jsonPath("$[0].origine").value("APPLE_PAY"));
    }

    @Test
    @Order(31)
    void cleCopieeMaladroitementAcceptee() throws Exception {
        // « Bearer » tape en double, guillemets : la cle est retrouvee quand meme.
        mvc.perform(post("/api/raccourci/paiement").header("Authorization", "Bearer Bearer \"" + cle + "\"")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"montant\":\"3,20\",\"marchand\":\"Cafe\"}"))
            .andExpect(status().isCreated());
        // Repli sans en-tete : la cle dans le corps JSON.
        mvc.perform(post("/api/raccourci/paiement")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"montant\":\"4,10\",\"marchand\":\"Kiosque\",\"cle\":\"" + cle + "\"}"))
            .andExpect(status().isCreated());
        mvc.perform(post("/api/raccourci/paiement").header("Authorization", "Bearer tlp_inconnueinconnueinconnue")
                .contentType(MediaType.APPLICATION_JSON).content(PAIEMENT))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Cle inconnue")));
    }

    @Test
    @Order(40)
    void laCleNOuvreRienDAutre() throws Exception {
        mvc.perform(get("/api/transactions").header("Authorization", "Bearer " + cle))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @Order(50)
    void cleRevoqueeRefusee() throws Exception {
        mvc.perform(delete("/api/raccourci/cle").session(session).with(csrf()))
            .andExpect(status().isOk());
        mvc.perform(post("/api/raccourci/paiement").header("Authorization", "Bearer " + cle)
                .contentType(MediaType.APPLICATION_JSON).content(PAIEMENT))
            .andExpect(status().isUnauthorized());
    }
}
