package fr.tlprice.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

/**
 * Memoire de la detection automatique d abonnements : chaque motif deja
 * traite est note ici, qu il ait donne une operation recurrente ou non.
 *
 * Sans cette trace, supprimer un abonnement ajoute automatiquement ne
 * servirait a rien : la synchro suivante le recreerait aussitot.
 */
@Entity
@Table(name = "abonnement_detecte",
       uniqueConstraints = @UniqueConstraint(columnNames = {"utilisateur_id", "motif"}))
@Getter
@Setter
@NoArgsConstructor
public class AbonnementDetecte {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "utilisateur_id", nullable = false)
    private Utilisateur utilisateur;

    /** Cle de regroupement des transactions (tokens normalises du libelle). */
    @Column(nullable = false, length = 500)
    private String motif;

    /** Operation creee a partir de ce motif, null si l abonnement a ete ignore. */
    private Long operationId;

    @Column(nullable = false)
    private LocalDate dateDetection;
}
