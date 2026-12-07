package fr.tlprice.entities;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Une operation ponctuelle : un achat carte, un virement recu...
 * Le champ debiteeEnBanque gere le delai d affichage de la banque :
 * une transaction faite mais pas encore visible sur le solde banque
 * est prise en compte dans le solde projete.
 */
@Entity
@Table(name = "transaction_ponctuelle")
@Getter
@Setter
@NoArgsConstructor
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "utilisateur_id", nullable = false)
    // Jamais serialise : l utilisateur porte le hash du mot de passe.
    @com.fasterxml.jackson.annotation.JsonIgnore
    private Utilisateur utilisateur;

    @NotBlank
    @Column(nullable = false)
    private String libelle;

    @NotNull
    @Positive
    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal montant;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TypeOperation type;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Categorie categorie;

    @NotNull
    @Column(nullable = false)
    private LocalDate dateOperation;

    /** true = deja repercutee sur le solde affiche par la banque. */
    @Column(nullable = false)
    private boolean debiteeEnBanque = false;

    /**
     * D ou vient la transaction : null = saisie a la main, "APPLE_PAY" =
     * declaree par le Raccourci iPhone au moment du paiement.
     */
    @Column(length = 20)
    private String origine;

    /** Libelle tel que recu (nom du commercant Apple Pay), avant renommage. */
    @Column(length = 255)
    private String libelleOrigine;

    /** Horodatage de reception, pour ecarter un double envoi du Raccourci. */
    @com.fasterxml.jackson.annotation.JsonIgnore
    private java.time.Instant recuLe;

    /** Date a laquelle la banque a debite la depense (rapprochement automatique). */
    private LocalDate debiteeLe;

    /** Reference de l operation en cours vue a la banque (evite de la compter deux fois). */
    @Column(length = 200)
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String referenceBanque;

    /** Compte auquel appartient l element (null = compte principal). */
    private Long compteId;
}
