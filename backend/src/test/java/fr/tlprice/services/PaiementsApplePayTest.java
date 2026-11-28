package fr.tlprice.services;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class PaiementsApplePayTest {

    @Test
    @DisplayName("Le montant est lu quel que soit le format envoye par iOS")
    void lireMontant() {
        assertThat(PaiementsApplePay.lireMontant("12,50 €")).contains(new BigDecimal("12.50"));
        assertThat(PaiementsApplePay.lireMontant("€12.50")).contains(new BigDecimal("12.50"));
        assertThat(PaiementsApplePay.lireMontant("1 234,56 €")).contains(new BigDecimal("1234.56"));
        assertThat(PaiementsApplePay.lireMontant("1 234,56 €")).contains(new BigDecimal("1234.56"));
        assertThat(PaiementsApplePay.lireMontant("1,234.56")).contains(new BigDecimal("1234.56"));
        assertThat(PaiementsApplePay.lireMontant("-4,2")).contains(new BigDecimal("4.20"));
        assertThat(PaiementsApplePay.lireMontant("15 €")).contains(new BigDecimal("15.00"));
        assertThat(PaiementsApplePay.lireMontant("1,234")).contains(new BigDecimal("1234.00"));
        assertThat(PaiementsApplePay.lireMontant(9.9)).contains(new BigDecimal("9.90"));
    }

    @Test
    @DisplayName("Un montant vide, nul ou aberrant est refuse")
    void montantInvalide() {
        assertThat(PaiementsApplePay.lireMontant(null)).isEmpty();
        assertThat(PaiementsApplePay.lireMontant("")).isEmpty();
        assertThat(PaiementsApplePay.lireMontant("gratuit")).isEmpty();
        assertThat(PaiementsApplePay.lireMontant("0,00 €")).isEmpty();
        assertThat(PaiementsApplePay.lireMontant("250000")).isEmpty();
    }
}
