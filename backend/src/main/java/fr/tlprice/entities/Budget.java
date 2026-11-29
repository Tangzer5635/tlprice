package fr.tlprice.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** Budget mensuel d une categorie, tous comptes confondus. */
@Entity
@Table(name = "budget", uniqueConstraints = @UniqueConstraint(columnNames = {"utilisateur_id", "categorie"}))
@Getter
@Setter
@NoArgsConstructor
public class Budget {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "utilisateur_id", nullable = false)
    @com.fasterxml.jackson.annotation.JsonIgnore
    private Utilisateur utilisateur;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private Categorie categorie;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal montant;
}
