package fr.tlprice.services;

import fr.tlprice.dto.MouvementDto;
import fr.tlprice.entities.*;
import fr.tlprice.repositories.BudgetRepository;
import fr.tlprice.repositories.LigneBancaireRepository;
import fr.tlprice.repositories.OperationRecurrenteRepository;
import fr.tlprice.repositories.TransactionRepository;
import fr.tlprice.notifications.Formats;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.*;

/**
 * Budgets mensuels par categorie. Pour le mois en cours :
 *  - depense : ce qui est deja parti (lignes bancaires du mois, plus les
 *    paiements Apple Pay pas encore passes a la banque) ;
 *  - prevu   : ce qui doit encore tomber d ici la fin du mois (echeances).
 * Les virements entre ses comptes ne comptent pas.
 */
@Service
public class BudgetService {

    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");

    private final BudgetRepository budgets;
    private final LigneBancaireRepository lignes;
    private final TransactionRepository transactions;
    private final OperationRecurrenteRepository operations;
    private final RegleRenommageService regles;
    private final SoldeService soldeService;

    public BudgetService(BudgetRepository budgets, LigneBancaireRepository lignes,
                         TransactionRepository transactions, OperationRecurrenteRepository operations,
                         RegleRenommageService regles, SoldeService soldeService) {
        this.budgets = budgets;
        this.lignes = lignes;
        this.transactions = transactions;
        this.operations = operations;
        this.regles = regles;
        this.soldeService = soldeService;
    }

    public record Suivi(Categorie categorie, BigDecimal budget, BigDecimal depense, BigDecimal prevu) {
        public BigDecimal total() { return depense.add(prevu); }
    }

    @Transactional(readOnly = true)
    public List<Suivi> suivi(Utilisateur utilisateur) {
        List<Budget> liste = budgets.findByUtilisateur(utilisateur);
        if (liste.isEmpty()) return List.of();
        Map<Categorie, BigDecimal[]> sommes = calculer(utilisateur);
        return liste.stream()
            .map(b -> {
                BigDecimal[] s = sommes.getOrDefault(b.getCategorie(), new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
                return new Suivi(b.getCategorie(), b.getMontant(), s[0], s[1]);
            })
            .sorted(Comparator.comparing((Suivi s) -> s.depense().divide(s.budget(), 4, java.math.RoundingMode.HALF_UP)).reversed())
            .toList();
    }

    @Transactional
    public void definir(Utilisateur utilisateur, Categorie categorie, BigDecimal montant) {
        Optional<Budget> existant = budgets.findByUtilisateurAndCategorie(utilisateur, categorie);
        if (montant == null || montant.signum() <= 0) {
            existant.ifPresent(budgets::delete);
            return;
        }
        Budget b = existant.orElseGet(() -> {
            Budget n = new Budget();
            n.setUtilisateur(utilisateur);
            n.setCategorie(categorie);
            return n;
        });
        b.setMontant(montant);
        budgets.save(b);
    }

    /**
     * Pour une notification : « Courses : 230 € sur 250 € ce mois », seulement
     * si la categorie a un budget et qu il est consomme a 80 % ou plus.
     */
    @Transactional(readOnly = true)
    public Optional<String> alerte(Utilisateur utilisateur, Categorie categorie) {
        if (categorie == null) return Optional.empty();
        Optional<Budget> b = budgets.findByUtilisateurAndCategorie(utilisateur, categorie);
        if (b.isEmpty()) return Optional.empty();
        BigDecimal depense = calculer(utilisateur).getOrDefault(categorie, new BigDecimal[]{BigDecimal.ZERO})[0];
        BigDecimal seuil = b.get().getMontant().multiply(new BigDecimal("0.8"));
        if (depense.compareTo(seuil) < 0) return Optional.empty();
        String nom = categorie == Categorie.ALIMENTATION ? "Courses"
            : categorie.name().charAt(0) + categorie.name().substring(1).toLowerCase().replace('_', ' ');
        boolean depasse = depense.compareTo(b.get().getMontant()) > 0;
        return Optional.of((depasse ? "Budget depasse · " : "Budget · ") + nom + " : "
            + Formats.euros(depense) + " sur " + Formats.euros(b.get().getMontant()) + " ce mois");
    }

    /** categorie -> {depense, prevu} pour le mois en cours. */
    private Map<Categorie, BigDecimal[]> calculer(Utilisateur utilisateur) {
        LocalDate aujourdhui = LocalDate.now(PARIS);
        YearMonth mois = YearMonth.from(aujourdhui);
        Map<Categorie, BigDecimal[]> sommes = new EnumMap<>(Categorie.class);

        // 1. Deja debite en banque ce mois-ci.
        Map<Long, Transaction> parId = new HashMap<>();
        transactions.findByUtilisateurOrderByDateOperationDesc(utilisateur).forEach(t -> parId.put(t.getId(), t));
        List<RegleRenommage> reglesApprises = regles.lister(utilisateur);
        for (LigneBancaire l : lignes.findByUtilisateurAndDateOperationGreaterThanEqualOrderByDateOperationDesc(
                utilisateur, mois.atDay(1))) {
            if (l.getType() != TypeOperation.DEBIT || l.isIgnoree()) continue;
            if (l.getLien() == LigneBancaire.Lien.VIREMENT_INTERNE) continue;
            if (!YearMonth.from(l.getDateOperation()).equals(mois)) continue;
            ajouter(sommes, categorieDe(l, parId, reglesApprises), 0, l.getMontant());
        }

        // 2. Paiements pas encore a la banque, et echeances restantes du mois.
        List<MouvementDto> mouvements = soldeService.calculerSoldeProjete(
            utilisateur, mois.atEndOfMonth(), null, null).getMouvements();
        for (MouvementDto m : mouvements) {
            if (m.getType() != TypeOperation.DEBIT || m.isVirement()) continue;
            if (!YearMonth.from(m.getDate()).equals(mois)) continue;
            boolean passe = "TRANSACTION".equals(m.getOrigine()) && !m.getDate().isAfter(aujourdhui);
            ajouter(sommes, m.getCategorie(), passe ? 0 : 1, m.getMontant());
        }
        return sommes;
    }

    private Categorie categorieDe(LigneBancaire l, Map<Long, Transaction> transactionsParId,
                                  List<RegleRenommage> reglesApprises) {
        if (l.getLien() == LigneBancaire.Lien.PONCTUELLE && l.getLienId() != null) {
            Transaction t = transactionsParId.get(l.getLienId());
            if (t != null) return t.getCategorie();
        }
        if ((l.getLien() == LigneBancaire.Lien.ECHEANCE || l.getLien() == LigneBancaire.Lien.IMPORT)
                && l.getLienId() != null) {
            var op = operations.findById(l.getLienId());
            if (op.isPresent()) return op.get().getCategorie();
        }
        return reglesApprises.stream()
            .filter(r -> NormalisationLibelle.matche(r.getMotif(), l.getLibelle()))
            .map(RegleRenommage::getCategorie)
            .findFirst()
            .orElseGet(() -> AbonnementsConnus.deviner(l.getLibelle())
                .map(AbonnementsConnus::categorie).orElse(Categorie.AUTRE));
    }

    private static void ajouter(Map<Categorie, BigDecimal[]> sommes, Categorie c, int index, BigDecimal montant) {
        if (c == null) c = Categorie.AUTRE;
        BigDecimal[] s = sommes.computeIfAbsent(c, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
        s[index] = s[index].add(montant);
    }
}
