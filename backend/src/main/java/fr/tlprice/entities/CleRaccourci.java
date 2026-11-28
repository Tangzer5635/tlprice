package fr.tlprice.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Cle personnelle utilisee par le Raccourci iPhone pour declarer les
 * paiements Apple Pay. Un Raccourci ne peut ni se connecter avec un mot de
 * passe ni gerer le jeton CSRF : il presente cette cle a la place.
 *
 * Seule l empreinte SHA-256 est stockee : une fuite de la base ne donne pas
 * la cle. Elle ne permet QUE de declarer des depenses, rien d autre.
 */
@Entity
@Table(name = "cle_raccourci")
@Getter
@Setter
@NoArgsConstructor
public class CleRaccourci {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(optional = false)
    @JoinColumn(name = "utilisateur_id", nullable = false, unique = true)
    private Utilisateur utilisateur;

    /** SHA-256 de la cle, en hexadecimal. */
    @Column(nullable = false, unique = true, length = 64)
    private String empreinte;

    /** Debut de la cle, pour la reconnaitre a l ecran sans la reveler. */
    @Column(nullable = false, length = 16)
    private String apercu;

    @Column(nullable = false)
    private Instant dateCreation;

    private Instant derniereUtilisation;
}
