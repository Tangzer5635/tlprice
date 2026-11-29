package fr.tlprice.dto;

import fr.tlprice.entities.Categorie;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.math.BigDecimal;

/** Transaction bancaire enrichie, telle que l affiche l ecran Import. */
@Getter
@AllArgsConstructor
public class TransactionBancaireDto {
    /** Id de la ligne en cache (null pour une ligne construite a la volee, en test). */
    private Long id;
    private String reference;
    private String date;
    /** Libelle brut renvoye par la banque. */
    private String libelle;
    /** Libelle transforme par une regle apprise, null sinon. */
    private String libelleAuto;
    /** Categorie deduite par la regle, null sinon. */
    private Categorie categorieAuto;
    /** Id de la regle de renommage appliquee, pour la modifier depuis l import. */
    private Long regleId;
    /** true si la ligne est deja presente dans tlprice (liee ou equivalente). */
    private boolean dejaImporte;
    /** true si l utilisateur l a masquee de l import. */
    private boolean ignoree;
    private BigDecimal montant;
    private String type;
    /** Nom de l abonnement devine d apres le libelle, null si ca n en a pas l air. */
    private String nomAbonnement;
    /** Compte bancaire d ou vient la ligne. */
    private Long compteId;
    /** Virement entre ses propres comptes : rien a importer. */
    private boolean virementInterne;

    /** Forme courte, pour les calculs et les tests. */
    public TransactionBancaireDto(String reference, String date, String libelle, String libelleAuto,
                                  Categorie categorieAuto, boolean dejaImporte,
                                  BigDecimal montant, String type) {
        this(null, reference, date, libelle, libelleAuto, categorieAuto, null, dejaImporte, false,
            montant, type, null, null, false);
    }
}
