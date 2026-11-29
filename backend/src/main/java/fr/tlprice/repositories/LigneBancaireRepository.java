package fr.tlprice.repositories;

import fr.tlprice.entities.LigneBancaire;
import fr.tlprice.entities.Utilisateur;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface LigneBancaireRepository extends JpaRepository<LigneBancaire, Long> {
    List<LigneBancaire> findByUtilisateurAndDateOperationGreaterThanEqualOrderByDateOperationDesc(
        Utilisateur utilisateur, LocalDate depuis);
    List<LigneBancaire> findByCompteIdAndReferenceIn(Long compteId, List<String> references);
    Optional<LigneBancaire> findByIdAndUtilisateur(Long id, Utilisateur utilisateur);
    List<LigneBancaire> findByUtilisateurAndLienIsNullAndIgnoreeFalseAndDateOperationGreaterThanEqual(
        Utilisateur utilisateur, LocalDate depuis);
    /** Lignes arrivees pendant une synchro et restees sans lien (ni Apple Pay, ni echeance). */
    List<LigneBancaire> findByUtilisateurAndRecueLeGreaterThanEqualAndLienIsNullAndIgnoreeFalse(
        Utilisateur utilisateur, java.time.Instant depuis);

    long countByUtilisateurAndLienAndLienId(Utilisateur utilisateur, LigneBancaire.Lien lien, Long lienId);

    /** Ce qui etait lie a une operation ou une depense supprimee redevient libre. */
    @Modifying
    @Query("update LigneBancaire l set l.lien = null, l.lienId = null, l.lienDate = null "
        + "where l.utilisateur = :u and l.lien = :lien and l.lienId = :id")
    int delier(@Param("u") Utilisateur utilisateur, @Param("lien") LigneBancaire.Lien lien, @Param("id") Long id);
}
