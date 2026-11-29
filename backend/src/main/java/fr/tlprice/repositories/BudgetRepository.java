package fr.tlprice.repositories;

import fr.tlprice.entities.Budget;
import fr.tlprice.entities.Categorie;
import fr.tlprice.entities.Utilisateur;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BudgetRepository extends JpaRepository<Budget, Long> {
    List<Budget> findByUtilisateur(Utilisateur utilisateur);
    Optional<Budget> findByUtilisateurAndCategorie(Utilisateur utilisateur, Categorie categorie);
}
