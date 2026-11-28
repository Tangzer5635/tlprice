package fr.tlprice.services;

import fr.tlprice.dto.AbonnementDetecteDto;
import fr.tlprice.dto.TransactionBancaireDto;
import fr.tlprice.entities.Categorie;
import fr.tlprice.entities.Frequence;
import fr.tlprice.entities.OperationRecurrente;
import fr.tlprice.entities.TypeOperation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Une detection trop large remplit le calendrier de faux prelevements (les
 * courses du samedi), une detection trop etroite rate Netflix : ces tests
 * fixent la frontiere.
 */
class DetectionAbonnementsTest {

    private static final LocalDate AUJOURDHUI = LocalDate.of(2026, 11, 28);

    private static TransactionBancaireDto debit(String date, String libelle, String montant) {
        return new TransactionBancaireDto(null, date, libelle, null, null, false,
            new BigDecimal(montant), "DEBIT");
    }

    @Test
    @DisplayName("Un prelevement mensuel au meme montant est detecte")
    void mensuelDetecte() {
        var resultat = DetectionAbonnements.detecter(List.of(
            debit("2026-09-05", "PRLV SEPA NETFLIX INTERNATIONAL B.V. 4521", "13.49"),
            debit("2026-10-05", "PRLV SEPA NETFLIX INTERNATIONAL B.V. 8812", "13.49"),
            debit("2026-11-05", "PRLV SEPA NETFLIX INTERNATIONAL B.V. 1290", "13.49"),
            debit("2026-11-10", "CB BOULANGERIE PAUL", "4.20")
        ), AUJOURDHUI);

        assertThat(resultat).hasSize(1);
        AbonnementDetecteDto netflix = resultat.get(0);
        assertThat(netflix.libelle()).isEqualTo("Netflix International");
        assertThat(netflix.frequence()).isEqualTo(Frequence.MENSUELLE);
        assertThat(netflix.jourDuMois()).isEqualTo(5);
        assertThat(netflix.prochaineDate()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(netflix.categorie()).isEqualTo(Categorie.ABONNEMENTS);
        assertThat(netflix.type()).isEqualTo(TypeOperation.DEBIT);
    }

    @Test
    @DisplayName("Une reference qui change a chaque echeance n empeche pas la detection")
    void referenceVariable() {
        var resultat = DetectionAbonnements.detecter(List.of(
            debit("2026-09-08", "PRLV SEPA FREE MOBILE FMXKQZ ECH/080926 ID EMETTEUR/FRZZZ RUM/ABQWE", "19.99"),
            debit("2026-10-08", "PRLV SEPA FREE MOBILE FMPLRT ECH/081026 ID EMETTEUR/FRZZZ RUM/ABQWE", "19.99"),
            debit("2026-11-07", "PRLV SEPA FREE MOBILE FMHGWA ECH/071126 ID EMETTEUR/FRZZZ RUM/ABQWE", "19.99")
        ), AUJOURDHUI);

        assertThat(resultat).hasSize(1);
        assertThat(resultat.get(0).libelle()).startsWith("Free Mobile");
        assertThat(resultat.get(0).jourDuMois()).isEqualTo(7);
    }

    @Test
    @DisplayName("Deux abonnements chez le meme marchand donnent deux operations")
    void deuxAbonnementsMemeMarchand() {
        var resultat = DetectionAbonnements.detecter(List.of(
            debit("2026-10-14", "PAIEMENT CB APPLE.COM/BILL ITUNES.COM", "0.99"),
            debit("2026-10-20", "PAIEMENT CB APPLE.COM/BILL ITUNES.COM", "9.99"),
            debit("2026-11-14", "PAIEMENT CB APPLE.COM/BILL ITUNES.COM", "0.99"),
            debit("2026-11-20", "PAIEMENT CB APPLE.COM/BILL ITUNES.COM", "9.99")
        ), AUJOURDHUI);

        assertThat(resultat).extracting(AbonnementDetecteDto::montant)
            .containsExactlyInAnyOrder(new BigDecimal("0.99"), new BigDecimal("9.99"));
        assertThat(resultat).extracting(AbonnementDetecteDto::motif).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("Des courses au montant variable ne sont pas un abonnement")
    void montantVariableIgnore() {
        var resultat = DetectionAbonnements.detecter(List.of(
            debit("2026-09-12", "CB CARREFOUR MARKET", "54.10"),
            debit("2026-10-12", "CB CARREFOUR MARKET", "81.35"),
            debit("2026-11-11", "CB CARREFOUR MARKET", "37.90")
        ), AUJOURDHUI);

        assertThat(resultat).isEmpty();
    }

    @Test
    @DisplayName("Un abonnement resilie (plus rien depuis 40 jours) n est pas ajoute")
    void resilieIgnore() {
        var resultat = DetectionAbonnements.detecter(List.of(
            debit("2026-08-03", "PRLV SEPA SPOTIFY", "10.99"),
            debit("2026-09-03", "PRLV SEPA SPOTIFY", "10.99")
        ), AUJOURDHUI);

        assertThat(resultat).isEmpty();
    }

    @Test
    @DisplayName("Un rythme irregulier n est pas mensuel")
    void rythmeIrregulierIgnore() {
        var resultat = DetectionAbonnements.detecter(List.of(
            debit("2026-10-01", "PRLV SEPA AMAZON PRIME", "6.99"),
            debit("2026-10-15", "PRLV SEPA AMAZON PRIME", "6.99"),
            debit("2026-11-20", "PRLV SEPA AMAZON PRIME", "6.99")
        ), AUJOURDHUI);

        assertThat(resultat).isEmpty();
    }

    @Test
    @DisplayName("Un debit hebdomadaire regulier est detecte")
    void hebdomadaireDetecte() {
        var resultat = DetectionAbonnements.detecter(List.of(
            debit("2026-11-06", "PRLV SEPA PANIER BIO", "25.00"),
            debit("2026-11-13", "PRLV SEPA PANIER BIO", "25.00"),
            debit("2026-11-20", "PRLV SEPA PANIER BIO", "25.00"),
            debit("2026-11-27", "PRLV SEPA PANIER BIO", "25.00")
        ), AUJOURDHUI);

        assertThat(resultat).hasSize(1);
        assertThat(resultat.get(0).frequence()).isEqualTo(Frequence.HEBDOMADAIRE);
        assertThat(resultat.get(0).prochaineDate()).isEqualTo(LocalDate.of(2026, 12, 4));
    }

    @Test
    @DisplayName("Le salaire mensuel est detecte comme revenu")
    void salaireDetecte() {
        var resultat = DetectionAbonnements.detecter(List.of(
            new TransactionBancaireDto(null, "2026-10-27", "VIR SALAIRE ACME", null, null, false,
                new BigDecimal("1850.00"), "CREDIT"),
            new TransactionBancaireDto(null, "2026-11-27", "VIR SALAIRE ACME", null, null, false,
                new BigDecimal("1850.00"), "CREDIT")
        ), AUJOURDHUI);

        assertThat(resultat).hasSize(1);
        assertThat(resultat.get(0).type()).isEqualTo(TypeOperation.CREDIT);
        assertThat(resultat.get(0).categorie()).isEqualTo(Categorie.REVENUS);
    }

    @Test
    @DisplayName("Une operation deja saisie a la main couvre l abonnement detecte")
    void operationExistanteCorrespond() {
        var detecte = DetectionAbonnements.detecter(List.of(
            debit("2026-10-05", "PRLV SEPA SCI DES TILLEULS", "650.00"),
            debit("2026-11-05", "PRLV SEPA SCI DES TILLEULS", "650.00")
        ), AUJOURDHUI).get(0);

        OperationRecurrente loyer = new OperationRecurrente();
        loyer.setLibelle("Loyer");
        loyer.setMontant(new BigDecimal("650.00"));
        loyer.setType(TypeOperation.DEBIT);
        loyer.setFrequence(Frequence.MENSUELLE);
        loyer.setJourDuMois(4);

        assertThat(DetectionAbonnementService.correspond(loyer, detecte)).isTrue();

        loyer.setMontant(new BigDecimal("900.00"));
        assertThat(DetectionAbonnementService.correspond(loyer, detecte)).isFalse();
    }
}
