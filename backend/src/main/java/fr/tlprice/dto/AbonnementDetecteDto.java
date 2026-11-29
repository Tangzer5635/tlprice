package fr.tlprice.dto;

import fr.tlprice.entities.Categorie;
import fr.tlprice.entities.Frequence;
import fr.tlprice.entities.TypeOperation;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Un mouvement qui revient a intervalle regulier dans l historique bancaire.
 *
 * @param motif          cle de regroupement (tokens normalises du libelle)
 * @param libelle        nom propose pour l operation recurrente
 * @param montant        montant de la derniere occurrence
 * @param prochaineDate  date attendue de la prochaine occurrence
 * @param occurrences    dates des occurrences constatees, de la plus ancienne a la plus recente
 * @param operationId    operation recurrente creee, null tant qu elle ne l est pas
 */
public record AbonnementDetecteDto(
    String motif,
    String libelle,
    BigDecimal montant,
    TypeOperation type,
    Frequence frequence,
    Integer jourDuMois,
    Categorie categorie,
    LocalDate prochaineDate,
    List<LocalDate> occurrences,
    Long operationId,
    Long compteId
) {
    public AbonnementDetecteDto avecOperation(Long id) {
        return new AbonnementDetecteDto(motif, libelle, montant, type, frequence,
            jourDuMois, categorie, prochaineDate, occurrences, id, compteId);
    }
}
