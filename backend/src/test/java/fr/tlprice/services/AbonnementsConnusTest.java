package fr.tlprice.services;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AbonnementsConnusTest {

    @Test
    @DisplayName("Les marchands connus sont reconnus malgre le bruit du libelle")
    void marchandsConnus() {
        assertThat(AbonnementsConnus.deviner("PAIEMENT CB 0511 NETFLIX.COM AMSTERDAM CARTE 4974")).contains("Netflix");
        assertThat(AbonnementsConnus.deviner("PRLV SEPA FREE MOBILE FMXKQZ ECH/080926")).contains("Free");
        assertThat(AbonnementsConnus.deviner("PAIEMENT PSC 1210 APPLE.COM/BILL ITUNES.COM")).contains("Apple");
        assertThat(AbonnementsConnus.deviner("PRLV SEPA E.D.F. CLIENTS PARTICULIERS")).isPresent();
        assertThat(AbonnementsConnus.deviner("CB BASIC-FIT RENNES 2710")).contains("Basic-Fit");
    }

    @Test
    @DisplayName("Un prelevement inconnu est propose sous le nom du creancier")
    void prelevementInconnu() {
        assertThat(AbonnementsConnus.deviner("PRLV SEPA SCI DES TILLEULS")).contains("Sci Tilleuls");
    }

    @Test
    @DisplayName("Un achat ordinaire n est pas un abonnement")
    void achatOrdinaire() {
        assertThat(AbonnementsConnus.deviner("PAIEMENT CB 2610 CARREFOUR MARKET RENNES")).isEmpty();
        assertThat(AbonnementsConnus.deviner("VIR INST M DUPONT REMBOURSEMENT")).isEmpty();
        assertThat(AbonnementsConnus.deviner("RETRAIT DAB 2610 RENNES")).isEmpty();
    }
}
