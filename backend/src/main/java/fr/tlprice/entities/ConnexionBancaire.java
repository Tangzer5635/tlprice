package fr.tlprice.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;

/**
 * Une session Enable Banking : l acces DSP2 a UNE banque, pour 90 jours.
 * Un utilisateur en a une par banque (Credit Mutuel, Revolut...). Les
 * comptes partages par la banque sont dans la table compte (connexionId).
 */
@Entity
@Table(name = "connexion_bancaire")
@Getter
@Setter
@NoArgsConstructor
public class ConnexionBancaire {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "utilisateur_id", nullable = false)
    // Jamais serialise : l utilisateur porte le hash du mot de passe.
    @com.fasterxml.jackson.annotation.JsonIgnore
    private Utilisateur utilisateur;

    @Column(nullable = false)
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String sessionId;

    /** Ancien champ (un seul compte par connexion), garde pour l historique. */
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String accountUid;

    private String nomBanque;

    @Column(length = 10)
    private String paysBanque;

    @Column(nullable = false)
    private OffsetDateTime validUntil;

    @Column(nullable = false)
    private OffsetDateTime dateConnexion;
}
