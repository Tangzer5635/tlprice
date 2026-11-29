package fr.tlprice.rapprochement;

import fr.tlprice.dto.MouvementDto;
import fr.tlprice.entities.Categorie;
import fr.tlprice.entities.LigneBancaire;
import fr.tlprice.entities.Transaction;
import fr.tlprice.entities.TypeOperation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MoteurRapprochementTest {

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

    private static LigneBancaire ligne(String date, String libelle, String montant, TypeOperation type) {
        LigneBancaire l = new LigneBancaire();
        l.setDateOperation(LocalDate.parse(date));
        l.setLibelle(libelle);
        l.setMontant(new BigDecimal(montant));
        l.setType(type);
        l.setReference(date + libelle + montant);
        return l;
    }

    private static LigneBancaire debit(String date, String montant) {
        return ligne(date, "PAIEMENT CB", montant, TypeOperation.DEBIT);
    }

    private static MouvementDto echeance(long operationId, String date, String libelle, String montant) {
        return new MouvementDto(LocalDate.parse(date), libelle, new BigDecimal(montant), TypeOperation.DEBIT,
            Categorie.ABONNEMENTS, "ECHEANCE", operationId, null);
    }

    // ==================== Depenses en attente ====================

    @Test
    @DisplayName("Le debit bancaire trois jours apres l achat solde la depense en attente")
    void depenseSoldee() {
        LigneBancaire bonne = debit("2026-11-23", "12.50");
        Map<Long, LigneBancaire> r = MoteurRapprochement.apparierDepenses(
            List.of(enAttente(1, "2026-11-20", "12.50")),
            List.of(bonne, debit("2026-11-23", "8.00")), new HashSet<>());
        assertThat(r).containsEntry(1L, bonne);
    }

    @Test
    @DisplayName("Deux achats au meme prix consomment deux debits distincts")
    void deuxAchatsIdentiques() {
        Map<Long, LigneBancaire> r = MoteurRapprochement.apparierDepenses(
            List.of(enAttente(1, "2026-11-20", "3.50"), enAttente(2, "2026-11-21", "3.50")),
            List.of(debit("2026-11-23", "3.50")), new HashSet<>());
        assertThat(r).containsOnlyKeys(1L);
    }

    @Test
    @DisplayName("Un debit hors de la fenetre ou un credit ne solde pas la depense")
    void horsFenetreEtCredit() {
        Map<Long, LigneBancaire> r = MoteurRapprochement.apparierDepenses(
            List.of(enAttente(1, "2026-11-20", "40.00")),
            List.of(debit("2026-11-17", "40.00"), debit("2026-11-29", "40.00"),
                ligne("2026-11-21", "REMB", "40.00", TypeOperation.CREDIT)), new HashSet<>());
        assertThat(r).isEmpty();
    }

    // ==================== Echeances ====================

    @Test
    @DisplayName("Un prelevement au libelle reconnu est CERTAIN, meme si le prix a change")
    void echeanceCertaineAvecNouveauPrix() {
        var r = MoteurRapprochement.apparierEcheances(
            List.of(echeance(7, "2026-11-05", "Netflix", "13.49")),
            List.of(ligne("2026-11-06", "PRLV SEPA NETFLIX INTERNATIONAL", "15.99", TypeOperation.DEBIT)),
            new HashSet<>(), l -> null);
        assertThat(r).hasSize(1);
        assertThat(r.get(0).confiance()).isEqualTo(MoteurRapprochement.Confiance.CERTAIN);
        assertThat(r.get(0).montantDifferent()).isTrue();
    }

    @Test
    @DisplayName("Une regle de renommage fait reconnaitre un libelle bancaire sans mot commun")
    void echeanceParRegle() {
        var r = MoteurRapprochement.apparierEcheances(
            List.of(echeance(3, "2026-11-01", "Loyer", "650.00")),
            List.of(ligne("2026-11-02", "PRLV SEPA SCI DES TILLEULS", "650.00", TypeOperation.DEBIT)),
            new HashSet<>(), l -> l.getLibelle().contains("TILLEULS") ? "Loyer" : null);
        assertThat(r).singleElement()
            .satisfies(a -> assertThat(a.confiance()).isEqualTo(MoteurRapprochement.Confiance.CERTAIN));
    }

    @Test
    @DisplayName("Sans libelle reconnu, seul un montant presque identique a la bonne date est PROBABLE")
    void echeanceProbable() {
        var r = MoteurRapprochement.apparierEcheances(
            List.of(echeance(4, "2026-11-10", "Box internet", "29.99")),
            List.of(ligne("2026-11-11", "PRLV SEPA FREE TELECOM", "29.99", TypeOperation.DEBIT),
                ligne("2026-11-11", "CB CARREFOUR", "54.00", TypeOperation.DEBIT)),
            new HashSet<>(), l -> null);
        assertThat(r).singleElement()
            .satisfies(a -> assertThat(a.confiance()).isEqualTo(MoteurRapprochement.Confiance.PROBABLE));
    }

    @Test
    @DisplayName("Une ligne deja utilisee par une depense ne sert pas a une echeance")
    void ligneUtiliseeUneSeuleFois() {
        LigneBancaire l = debit("2026-11-05", "9.99");
        var consommees = new HashSet<LigneBancaire>();
        MoteurRapprochement.apparierDepenses(List.of(enAttente(1, "2026-11-04", "9.99")), List.of(l), consommees);
        var r = MoteurRapprochement.apparierEcheances(
            List.of(echeance(5, "2026-11-05", "Spotify", "9.99")), List.of(l), consommees, x -> null);
        assertThat(r).isEmpty();
    }
}
