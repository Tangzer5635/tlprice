package fr.tlprice.services;

import fr.tlprice.dto.TransactionBancaireDto;
import fr.tlprice.entities.Categorie;
import fr.tlprice.entities.Transaction;
import fr.tlprice.entities.TypeOperation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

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

    private static Transaction enAttente(long id, String date, String montant) {
        Transaction t = new Transaction();
        t.setId(id);
        t.setLibelle("Achat " + id);
        t.setMontant(new BigDecimal(montant));
        t.setType(TypeOperation.DEBIT);
        t.setCategorie(Categorie.AUTRE);
        t.setDateOperation(LocalDate.parse(date));
        return t;
    }

    private static TransactionBancaireDto debit(String date, String montant) {
        return new TransactionBancaireDto(null, date, "PAIEMENT CB", null, null, false,
            new BigDecimal(montant), "DEBIT");
    }

    @Test
    @DisplayName("Le debit bancaire trois jours apres l achat solde la depense en attente")
    void rapprochementSimple() {
        Map<Long, LocalDate> r = PaiementsApplePay.rapprocher(
            List.of(enAttente(1, "2026-11-20", "12.50")),
            List.of(debit("2026-11-23", "12.50"), debit("2026-11-23", "8.00")));
        assertThat(r).containsEntry(1L, LocalDate.parse("2026-11-23"));
    }

    @Test
    @DisplayName("Deux cafes au meme prix consomment deux debits distincts")
    void deuxAchatsIdentiques() {
        Map<Long, LocalDate> r = PaiementsApplePay.rapprocher(
            List.of(enAttente(1, "2026-11-20", "3.50"), enAttente(2, "2026-11-21", "3.50")),
            List.of(debit("2026-11-23", "3.50")));
        // Un seul debit : seul le plus ancien achat est solde, l autre reste en attente.
        assertThat(r).containsOnlyKeys(1L);
    }

    @Test
    @DisplayName("Un debit trop ancien ou trop tardif n est pas associe")
    void horsFenetre() {
        Map<Long, LocalDate> r = PaiementsApplePay.rapprocher(
            List.of(enAttente(1, "2026-11-20", "40.00")),
            List.of(debit("2026-11-17", "40.00"), debit("2026-11-29", "40.00")));
        assertThat(r).isEmpty();
    }

    @Test
    @DisplayName("Un credit du meme montant (remboursement) n est pas un debit")
    void creditIgnore() {
        Map<Long, LocalDate> r = PaiementsApplePay.rapprocher(
            List.of(enAttente(1, "2026-11-20", "25.00")),
            List.of(new TransactionBancaireDto(null, "2026-11-22", "REMB", null, null, false,
                new BigDecimal("25.00"), "CREDIT")));
        assertThat(r).isEmpty();
    }
}
