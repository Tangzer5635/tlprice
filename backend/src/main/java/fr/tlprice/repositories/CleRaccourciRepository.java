package fr.tlprice.repositories;

import fr.tlprice.entities.CleRaccourci;
import fr.tlprice.entities.Utilisateur;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CleRaccourciRepository extends JpaRepository<CleRaccourci, Long> {
    Optional<CleRaccourci> findByEmpreinte(String empreinte);
    Optional<CleRaccourci> findByUtilisateur(Utilisateur utilisateur);
}
