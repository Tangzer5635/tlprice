package fr.tlprice.repositories;

import fr.tlprice.entities.Compte;
import fr.tlprice.entities.Utilisateur;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CompteRepository extends JpaRepository<Compte, Long> {
    List<Compte> findByUtilisateurOrderByOrdreAscIdAsc(Utilisateur utilisateur);
    Optional<Compte> findByIdAndUtilisateur(Long id, Utilisateur utilisateur);
    Optional<Compte> findFirstByUtilisateurAndPrincipalTrue(Utilisateur utilisateur);
    List<Compte> findByConnexionId(Long connexionId);
}
