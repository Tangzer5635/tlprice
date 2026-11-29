package fr.tlprice.dto;

import fr.tlprice.entities.Categorie;
import fr.tlprice.entities.TypeOperation;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Un mouvement futur pris en compte dans le solde projete :
 * soit une echeance d operation recurrente, soit une transaction
 * ponctuelle pas encore debitee en banque.
 */
@Getter
@AllArgsConstructor
public class MouvementDto {
    private LocalDate date;
    private String libelle;
    private BigDecimal montant;
    private TypeOperation type;
    private Categorie categorie;
    /** ECHEANCE, TRANSACTION ou SCENARIO. */
    private String origine;
    /** id de l operation recurrente source (null pour les transactions). */
    private Long operationId;
    /** Montant par defaut si une exception a modifie ce mois-ci. Null sinon. */
    private BigDecimal montantOriginal;
    /** id de la depense en attente (origine TRANSACTION), pour pouvoir la supprimer. */
    private Long transactionId;
    /** Compte concerne (null = compte principal). */
    private Long compteId;
    /** Moitie d un virement entre ses comptes : neutre dans la vue Tous. */
    private boolean virement;

    public MouvementDto(LocalDate date, String libelle, BigDecimal montant, TypeOperation type,
                        Categorie categorie, String origine, Long operationId, BigDecimal montantOriginal,
                        Long transactionId, Long compteId) {
        this(date, libelle, montant, type, categorie, origine, operationId, montantOriginal, transactionId, compteId, false);
    }

    public MouvementDto(LocalDate date, String libelle, BigDecimal montant, TypeOperation type,
                        Categorie categorie, String origine, Long operationId, BigDecimal montantOriginal,
                        Long transactionId) {
        this(date, libelle, montant, type, categorie, origine, operationId, montantOriginal, transactionId, null);
    }

    public MouvementDto(LocalDate date, String libelle, BigDecimal montant, TypeOperation type,
                        Categorie categorie, String origine, Long operationId, BigDecimal montantOriginal) {
        this(date, libelle, montant, type, categorie, origine, operationId, montantOriginal, null, null);
    }
}
