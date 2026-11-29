package fr.tlprice.banque;

import fr.tlprice.entities.LigneBancaire;
import fr.tlprice.entities.TypeOperation;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class VirementsInternesServiceTest {

    private static long ids = 1;

    private static LigneBancaire ligne(long compte, TypeOperation type, String montant, String date) {
        LigneBancaire l = new LigneBancaire();
        l.setId(ids++);
        l.setCompteId(compte);
        l.setType(type);
        l.setMontant(new BigDecimal(montant));
        l.setDateOperation(LocalDate.parse(date));
        l.setLibelle("x");
        return l;
    }

    @Test
    void sortieEtEntreeDeMemeMontantSurDeuxComptesSontAppariees() {
        var cmb = ligne(1, TypeOperation.DEBIT, "250.00", "2026-11-27");
        var revolut = ligne(2, TypeOperation.CREDIT, "250.00", "2026-11-28");
        var bruit = ligne(2, TypeOperation.CREDIT, "90.00", "2026-11-28");
        var paires = VirementsInternesService.apparier(List.of(cmb, revolut, bruit));
        assertThat(paires).hasSize(1);
        assertThat(paires.get(0)[0]).isSameAs(cmb);
        assertThat(paires.get(0)[1]).isSameAs(revolut);
    }

    @Test
    void memeCompteOuTropEloigneNeSontPasDesVirements() {
        var debit = ligne(1, TypeOperation.DEBIT, "50.00", "2026-11-01");
        var memeCompte = ligne(1, TypeOperation.CREDIT, "50.00", "2026-11-01");
        var tropTard = ligne(2, TypeOperation.CREDIT, "50.00", "2026-11-10");
        assertThat(VirementsInternesService.apparier(List.of(debit, memeCompte, tropTard))).isEmpty();
    }

    @Test
    void uneEntreeNeSertQuUneFois() {
        var d1 = ligne(1, TypeOperation.DEBIT, "20.00", "2026-11-05");
        var d2 = ligne(1, TypeOperation.DEBIT, "20.00", "2026-11-05");
        var c = ligne(2, TypeOperation.CREDIT, "20.00", "2026-11-05");
        assertThat(VirementsInternesService.apparier(List.of(d1, d2, c))).hasSize(1);
    }
}
