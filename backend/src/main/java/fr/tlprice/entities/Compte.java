package fr.tlprice.entities;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Un compte suivi par tlprice : courant, epargne... Il est soit relie a une
 * banque (connexion Enable Banking, solde synchronise), soit manuel (solde
 * saisi a la main, pour un livret que la banque ne partage pas en DSP2).
 *
 * Un compte est « principal » par utilisateur : celui des recaps, et celui
 * qui recoit ce qui n est rattache a aucun compte.
 */
@Entity
@Table(name = "compte")
@Getter
@Setter
@NoArgsConstructor
public class Compte {

    public enum Type { COURANT, EPARGNE, AUTRE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "utilisateur_id", nullable = false)
    // Jamais serialise : l utilisateur porte le hash du mot de passe.
    @JsonIgnore
    private Utilisateur utilisateur;

    @Column(nullable = false, length = 120)
    private String nom = "Compte courant";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Type type = Type.COURANT;

    /** Nom de la banque, pour l affichage (null pour un compte manuel cree sans banque). */
    private String banque;

    /** Identifiant du compte chez Enable Banking (null = compte manuel). */
    @JsonIgnore
    private String uidBancaire;

    /** « FR76 •••• 4060 » : de quoi reconnaitre le compte sans exposer l IBAN. */
    @Column(length = 40)
    private String ibanMasque;

    /** Connexion bancaire qui synchronise ce compte (null = compte manuel). */
    private Long connexionId;

    @Column(nullable = false)
    private boolean principal = false;

    @Column(nullable = false)
    private int ordre = 0;

    /** Un compte masque n apparait plus nulle part, sans perdre son historique. */
    @Column(nullable = false)
    private boolean actif = true;

    /**
     * Mots du nom de la carte Apple Pay qui designent ce compte, separes par
     * des virgules (« revolut, metal »). A defaut, le nom de la banque sert.
     */
    private String motsCarte;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal solde = BigDecimal.ZERO;

    @Column(nullable = false)
    private LocalDate dateMaj = LocalDate.now();

    /** Le solde lu a la banque compte deja les operations en cours (cartes non comptabilisees). */
    @Column(nullable = false)
    private boolean soldeInclutEnCours = false;

    /** Vrai si le solde est saisi a la main plutot que synchronise. */
    public boolean isManuel() {
        return connexionId == null;
    }
}
