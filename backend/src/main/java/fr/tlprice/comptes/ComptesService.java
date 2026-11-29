package fr.tlprice.comptes;

import fr.tlprice.entities.Compte;
import fr.tlprice.entities.Utilisateur;
import fr.tlprice.repositories.CompteRepository;
import fr.tlprice.repositories.OperationRecurrenteRepository;
import fr.tlprice.repositories.TransactionRepository;
import fr.tlprice.services.NormalisationLibelle;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Les comptes d un utilisateur : liste, compte principal, comptes manuels,
 * et rattachement de ce qui n a pas de compte explicite.
 */
@Service
public class ComptesService {

    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");

    private final CompteRepository comptes;
    private final OperationRecurrenteRepository operations;
    private final TransactionRepository transactions;

    public ComptesService(CompteRepository comptes, OperationRecurrenteRepository operations,
                          TransactionRepository transactions) {
        this.comptes = comptes;
        this.operations = operations;
        this.transactions = transactions;
    }

    @Transactional(readOnly = true)
    public List<Compte> lister(Utilisateur utilisateur) {
        return comptes.findByUtilisateurOrderByOrdreAscIdAsc(utilisateur);
    }

    @Transactional(readOnly = true)
    public List<Compte> actifs(Utilisateur utilisateur) {
        return lister(utilisateur).stream().filter(Compte::isActif).toList();
    }

    /** Le compte principal ; cree « Compte courant » s il n en existe aucun. */
    @Transactional
    public Compte principal(Utilisateur utilisateur) {
        return comptes.findFirstByUtilisateurAndPrincipalTrue(utilisateur).orElseGet(() -> {
            List<Compte> existants = lister(utilisateur);
            Compte c = existants.isEmpty() ? new Compte() : existants.get(0);
            c.setUtilisateur(utilisateur);
            c.setPrincipal(true);
            return comptes.save(c);
        });
    }

    @Transactional(readOnly = true)
    public Compte obtenir(Utilisateur utilisateur, Long id) {
        return comptes.findByIdAndUtilisateur(id, utilisateur)
            .orElseThrow(() -> new IllegalStateException("Compte introuvable"));
    }

    /** Le compte designe, ou le principal si aucun ne l est. */
    @Transactional
    public Compte resoudre(Utilisateur utilisateur, Long compteId) {
        return compteId == null ? principal(utilisateur) : obtenir(utilisateur, compteId);
    }

    /** Id effectif d un element : son compte, ou le principal s il n en a pas. */
    public static long effectif(Long compteId, long principalId) {
        return compteId != null ? compteId : principalId;
    }

    // ==================== Comptes manuels ====================

    @Transactional
    public Compte creerManuel(Utilisateur utilisateur, String nom, Compte.Type type, BigDecimal solde) {
        Compte c = new Compte();
        c.setUtilisateur(utilisateur);
        c.setNom(nom == null || nom.isBlank() ? "Nouveau compte" : nom.trim());
        c.setType(type == null ? Compte.Type.EPARGNE : type);
        c.setSolde(solde == null ? BigDecimal.ZERO : solde);
        c.setDateMaj(LocalDate.now(PARIS));
        c.setOrdre(lister(utilisateur).size());
        return comptes.save(c);
    }

    /** Modifie ce que l utilisateur controle ; le solde seulement pour un compte manuel. */
    @Transactional
    public Compte modifier(Utilisateur utilisateur, Long id, ModificationCompte m) {
        Compte c = obtenir(utilisateur, id);
        if (m.nom() != null && !m.nom().isBlank()) c.setNom(m.nom().trim());
        if (m.type() != null) c.setType(m.type());
        if (m.motsCarte() != null) c.setMotsCarte(m.motsCarte().isBlank() ? null : m.motsCarte().trim());
        if (m.actif() != null) {
            if (!m.actif() && c.isPrincipal()) {
                throw new IllegalStateException("Le compte principal ne peut pas etre masque. Choisis d abord un autre compte principal.");
            }
            c.setActif(m.actif());
        }
        if (m.solde() != null) {
            if (!c.isManuel()) {
                throw new IllegalStateException("Le solde de ce compte vient de la banque : il ne se saisit pas a la main.");
            }
            c.setSolde(m.solde());
            c.setDateMaj(LocalDate.now(PARIS));
        }
        if (Boolean.TRUE.equals(m.principal()) && !c.isPrincipal()) {
            lister(utilisateur).forEach(autre -> {
                if (autre.isPrincipal()) {
                    autre.setPrincipal(false);
                    comptes.save(autre);
                }
            });
            c.setPrincipal(true);
            c.setActif(true);
        }
        return comptes.save(c);
    }

    public record ModificationCompte(String nom, Compte.Type type, String motsCarte, Boolean actif,
                                     Boolean principal, BigDecimal solde) {}

    /**
     * Supprime un compte manuel. Ses operations et depenses passent sur le
     * compte principal plutot que de disparaitre.
     */
    @Transactional
    public void supprimer(Utilisateur utilisateur, Long id) {
        Compte c = obtenir(utilisateur, id);
        if (!c.isManuel()) throw new IllegalStateException("Un compte bancaire se retire en deconnectant sa banque.");
        if (c.isPrincipal()) throw new IllegalStateException("Choisis d abord un autre compte principal.");
        Long principalId = principal(utilisateur).getId();
        operations.findByUtilisateurOrderByLibelleAsc(utilisateur).stream()
            .filter(o -> Objects.equals(o.getCompteId(), id))
            .forEach(o -> { o.setCompteId(principalId); operations.save(o); });
        transactions.findByUtilisateurOrderByDateOperationDesc(utilisateur).stream()
            .filter(t -> Objects.equals(t.getCompteId(), id))
            .forEach(t -> { t.setCompteId(principalId); transactions.save(t); });
        comptes.delete(c);
    }

    // ==================== Apple Pay ====================

    /**
     * Le compte d une carte Apple Pay, d apres son nom dans Wallet : les mots
     * choisis par l utilisateur, sinon le nom de la banque, sinon le principal.
     */
    @Transactional
    public Compte compteDeCarte(Utilisateur utilisateur, String nomCarte) {
        if (nomCarte != null && !nomCarte.isBlank()) {
            List<String> carte = NormalisationLibelle.tokens(nomCarte);
            String carteBrute = nomCarte.toLowerCase();
            for (Compte c : actifs(utilisateur)) {
                if (c.getMotsCarte() != null && Arrays.stream(c.getMotsCarte().split(","))
                        .map(String::trim).filter(m -> !m.isEmpty())
                        .anyMatch(m -> carteBrute.contains(m.toLowerCase()))) {
                    return c;
                }
            }
            for (Compte c : actifs(utilisateur)) {
                if (c.getType() != Compte.Type.COURANT || c.getBanque() == null) continue;
                List<String> banque = NormalisationLibelle.tokens(c.getBanque());
                if (!banque.isEmpty() && carte.contains(banque.get(0))) return c;
            }
        }
        return principal(utilisateur);
    }
}
