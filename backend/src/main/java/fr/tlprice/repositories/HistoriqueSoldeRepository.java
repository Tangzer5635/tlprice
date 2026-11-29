package fr.tlprice.repositories;

import fr.tlprice.entities.HistoriqueSolde;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface HistoriqueSoldeRepository extends JpaRepository<HistoriqueSolde, Long> {
    Optional<HistoriqueSolde> findByCompteIdAndDate(Long compteId, LocalDate date);
    List<HistoriqueSolde> findByCompteIdInAndDateGreaterThanEqualOrderByDateAsc(List<Long> compteIds, LocalDate depuis);
    void deleteByDateBefore(LocalDate avant);
}
