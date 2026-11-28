package fr.tlprice.services;

import fr.tlprice.dto.TransactionBancaireDto;
import fr.tlprice.entities.Transaction;
import fr.tlprice.entities.TypeOperation;
import fr.tlprice.entities.Utilisateur;
import fr.tlprice.repositories.TransactionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Quand la banque finit par debiter une depense deja declaree (Apple Pay ou
 * saisie a la main), on la marque « debitee » : sinon elle serait comptee
 * deux fois, une fois dans le solde de la banque et une fois en attente.
 *
 * Lance juste apres chaque synchronisation du solde, pour que les deux
 * restent coherents.
 */
@Service
public class RapprochementApplePayService {

    private static final Logger log = LoggerFactory.getLogger(RapprochementApplePayService.class);
    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    private static final int JOURS_HISTORIQUE = 21;

    private final EnableBankingService enableBankingService;
    private final TransactionRepository transactionRepository;

    public RapprochementApplePayService(EnableBankingService enableBankingService,
                                        TransactionRepository transactionRepository) {
        this.enableBankingService = enableBankingService;
        this.transactionRepository = transactionRepository;
    }

    /** @return nombre de depenses marquees debitees */
    public int rapprocher(Utilisateur utilisateur) {
        List<Transaction> enAttente = transactionRepository
            .findByUtilisateurAndDebiteeEnBanqueFalse(utilisateur).stream()
            .filter(t -> t.getType() == TypeOperation.DEBIT)
            .toList();
        if (enAttente.isEmpty()) return 0;

        List<TransactionBancaireDto> banque = new ArrayList<>(
            enableBankingService.listerTransactionsBancaires(utilisateur, JOURS_HISTORIQUE));

        // Un debit bancaire deja associe a une depense lors d une synchro
        // precedente ne doit pas servir une seconde fois.
        LocalDate limite = LocalDate.now(PARIS).minusDays(JOURS_HISTORIQUE + 1L);
        for (Transaction deja : transactionRepository.findByUtilisateurOrderByDateOperationDesc(utilisateur)) {
            if (!deja.isDebiteeEnBanque() || deja.getDebiteeLe() == null
                || deja.getDebiteeLe().isBefore(limite)) continue;
            String date = deja.getDebiteeLe().toString();
            for (int i = 0; i < banque.size(); i++) {
                TransactionBancaireDto b = banque.get(i);
                if (!"CREDIT".equals(b.getType()) && date.equals(b.getDate())
                    && b.getMontant() != null && b.getMontant().compareTo(deja.getMontant()) == 0) {
                    banque.remove(i);
                    break;
                }
            }
        }

        Map<Long, LocalDate> associations = PaiementsApplePay.rapprocher(enAttente, banque);
        for (Transaction t : enAttente) {
            LocalDate debit = associations.get(t.getId());
            if (debit == null) continue;
            t.setDebiteeEnBanque(true);
            t.setDebiteeLe(debit);
            transactionRepository.save(t);
        }
        if (!associations.isEmpty()) {
            log.info("{} depense(s) en attente rapprochee(s) d un debit bancaire pour {}",
                associations.size(), utilisateur.getEmail());
        }
        return associations.size();
    }
}
