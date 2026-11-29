package fr.tlprice.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Copie locale d une transaction comptabilisee par la banque.
 *
 * Interroger la banque coute du temps (plusieurs secondes, pagination) et
 * est limite par la reglementation DSP2. On garde donc les transactions en
 * base : l ecran Import s ouvre instantanement, et le moteur de
 * rapprochement travaille sur ces lignes. Elles sont rafraichies a chaque
 * synchronisation et chaque jour a midi.
 *
 * Une ligne peut etre « liee » a ce qu elle concretise dans tlprice : une
 * depense ponctuelle, une echeance d operation recurrente, ou une saisie
 * faite depuis l import. Une ligne liee n est utilisee qu une fois.
 */
@Entity
@Table(name = "ligne_bancaire",
       uniqueConstraints = @UniqueConstraint(columnNames = {"compte_id", "reference"}))
@Getter
@Setter
@NoArgsConstructor
public class LigneBancaire {

    /** VIREMENT_INTERNE : virement entre ses comptes, lienId = la ligne jumelle. */
    public enum Lien { PONCTUELLE, ECHEANCE, IMPORT, VIREMENT_INTERNE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "utilisateur_id", nullable = false)
    @com.fasterxml.jackson.annotation.JsonIgnore
    private Utilisateur utilisateur;

    /** Compte bancaire d ou vient la ligne. */
    @Column(nullable = false)
    private Long compteId;

    /** Identifiant fourni par la banque, ou empreinte stable a defaut. */
    @Column(nullable = false, length = 200)
    private String reference;

    @Column(nullable = false)
    private LocalDate dateOperation;

    @Column(nullable = false, length = 500)
    private String libelle;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal montant;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private TypeOperation type;

    @Column(nullable = false)
    private Instant recueLe;

    /** Masquee de l ecran Import (bouton Ignorer). */
    @Column(nullable = false)
    private boolean ignoree = false;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Lien lien;

    /** Id de la depense ou de l operation liee. */
    private Long lienId;

    /** Date de l echeance liee (une operation a une echeance par periode). */
    private LocalDate lienDate;
}
