package fr.tlprice.repositories;

import fr.tlprice.entities.AbonnementDetecte;
import fr.tlprice.entities.Utilisateur;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AbonnementDetecteRepository extends JpaRepository<AbonnementDetecte, Long> {
    List<AbonnementDetecte> findByUtilisateur(Utilisateur utilisateur);
}
