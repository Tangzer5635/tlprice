package fr.tlprice.banque;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import fr.tlprice.comptes.ComptesService;
import fr.tlprice.entities.*;
import fr.tlprice.notifications.NotificationPaiementService;
import fr.tlprice.repositories.CompteRepository;
import fr.tlprice.repositories.LigneBancaireRepository;
import fr.tlprice.repositories.TransactionRepository;
import fr.tlprice.services.RegleRenommageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Achats en ligne vus « en cours » a la banque, avant leur comptabilisation. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OperationsEnCoursServiceTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final LocalDate AUJOURDHUI = LocalDate.now(ZoneId.of("Europe/Paris"));

    @Mock ConnexionBancaireService connexions;
    @Mock EnableBankingClient client;
    @Mock CompteRepository comptes;
    @Mock TransactionRepository transactions;
    @Mock LigneBancaireRepository lignes;
    @Mock RegleRenommageService regles;
    @Mock ComptesService comptesService;
    @Mock NotificationPaiementService notifications;

    private OperationsEnCoursService service;
    private final Utilisateur moi = new Utilisateur();
    private final Compte cmb = new Compte();
    private final List<Transaction> base = new ArrayList<>();
    private List<JsonNode> enCours = List.of();

    @BeforeEach
    void preparer() {
        service = new OperationsEnCoursService(connexions, client, comptes, transactions, lignes, regles,
            comptesService, notifications);
        cmb.setId(1L);
        cmb.setUidBancaire("uid-cmb");
        cmb.setConnexionId(10L);
        ConnexionBancaire cx = new ConnexionBancaire();
        cx.setId(10L);
        when(connexions.connexionsValides(moi)).thenReturn(List.of(cx));
        when(comptes.findByConnexionId(10L)).thenReturn(List.of(cmb));
        when(comptesService.principal(moi)).thenReturn(cmb);
        when(regles.appliquer(any(), anyString())).thenReturn(Optional.empty());
        when(client.transactions(eq(moi), eq("uid-cmb"), any(), any(), eq("PDNG"))).thenAnswer(i -> enCours);
        when(transactions.findByUtilisateurOrderByDateOperationDesc(moi)).thenAnswer(i -> new ArrayList<>(base));
        when(transactions.save(any())).thenAnswer(i -> {
            Transaction t = i.getArgument(0);
            if (t.getId() == null) t.setId((long) base.size() + 100);
            if (!base.contains(t)) base.add(t);
            return t;
        });
    }

    private static JsonNode operation(String ref, String montant, String libelle) throws Exception {
        return JSON.readTree("{\"entry_reference\":\"" + ref + "\",\"transaction_amount\":{\"amount\":\"" + montant
            + "\"},\"credit_debit_indicator\":\"DBIT\",\"transaction_date\":\"" + AUJOURDHUI
            + "\",\"remittance_information\":[\"" + libelle + "\"]}");
    }

    @Test
    void unAchatEnLigneDevientUneDepenseEnAttenteUneSeuleFois() throws Exception {
        enCours = List.of(operation("a1", "12.50", "AMAZON EU"));

        List<Transaction> nouvelles = service.traiter(moi);
        assertThat(nouvelles).hasSize(1);
        Transaction t = nouvelles.get(0);
        assertThat(t.getMontant()).isEqualByComparingTo("12.50");
        assertThat(t.getOrigine()).isEqualTo(OperationsEnCoursService.ORIGINE);
        assertThat(t.isDebiteeEnBanque()).isFalse();
        verify(notifications).notifierEnCours(moi, nouvelles);

        // Synchro suivante : toujours en cours, rien de nouveau.
        assertThat(service.traiter(moi)).isEmpty();
        assertThat(base).hasSize(1);
    }

    @Test
    void unPaiementApplePayDejaRecuNestPasCompteDeuxFois() throws Exception {
        Transaction applePay = new Transaction();
        applePay.setId(1L);
        applePay.setOrigine("APPLE_PAY");
        applePay.setMontant(new BigDecimal("9.00"));
        applePay.setType(TypeOperation.DEBIT);
        applePay.setDateOperation(AUJOURDHUI);
        base.add(applePay);
        enCours = List.of(operation("b1", "9.00", "TELEPHERIQUE"));

        assertThat(service.traiter(moi)).isEmpty();
        assertThat(applePay.getReferenceBanque()).isEqualTo("pdng:b1");
        assertThat(applePay.isDebiteeEnBanque()).isFalse();
        verify(notifications, never()).notifierEnCours(any(), any());
    }

    @Test
    void siLeSoldeInclutDejaLesOperationsEnCoursLaDepenseNestPasDeduiteEnPlus() throws Exception {
        cmb.setSoldeInclutEnCours(true);
        enCours = List.of(operation("c1", "20.00", "UBER"));

        Transaction t = service.traiter(moi).get(0);
        assertThat(t.isDebiteeEnBanque()).isTrue();
    }

    @Test
    void soldeDisponibleDifferentDuComptabiliseVeutDireOperationsIncluses() throws Exception {
        JsonNode differents = JSON.readTree("[{\"balance_type\":\"CLBD\",\"balance_amount\":{\"amount\":\"100\"}},"
            + "{\"balance_type\":\"ITAV\",\"balance_amount\":{\"amount\":\"80\"}}]");
        JsonNode egaux = JSON.readTree("[{\"balance_type\":\"CLBD\",\"balance_amount\":{\"amount\":\"100\"}},"
            + "{\"balance_type\":\"ITAV\",\"balance_amount\":{\"amount\":\"100\"}}]");
        JsonNode seul = JSON.readTree("[{\"balance_type\":\"CLBD\",\"balance_amount\":{\"amount\":\"100\"}}]");
        assertThat(SoldeBancaireService.inclutEnCours(differents)).isTrue();
        assertThat(SoldeBancaireService.inclutEnCours(egaux)).isFalse();
        assertThat(SoldeBancaireService.inclutEnCours(seul)).isFalse();
    }
}
