package fr.tlprice.repositories;

import fr.tlprice.entities.ConnexionBancaire;
import fr.tlprice.entities.Utilisateur;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ConnexionBancaireRepository extends JpaRepository<ConnexionBancaire, Long> {
    List<ConnexionBancaire> findByUtilisateur(Utilisateur utilisateur);
    Optional<ConnexionBancaire> findByIdAndUtilisateur(Long id, Utilisateur utilisateur);
    Optional<ConnexionBancaire> findFirstByUtilisateurAndNomBanque(Utilisateur utilisateur, String nomBanque);
}
