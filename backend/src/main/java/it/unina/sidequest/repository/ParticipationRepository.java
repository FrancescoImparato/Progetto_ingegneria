package it.unina.sidequest.repository;

import it.unina.sidequest.model.Participation;
import it.unina.sidequest.model.ParticipationStatus;
import it.unina.sidequest.model.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ParticipationRepository extends JpaRepository<Participation, Long> {

    // La riga del partecipante esiste anche prima del primo tentativo.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.email = :email")
    Optional<User> lockParticipant(@Param("email") String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Participation> findForUpdateById(Long id);

    boolean existsByMissionId(Long missionId);

    boolean existsByUserIdAndMissionIdAndStatusIn(
        Long userId, Long missionId, Collection<ParticipationStatus> statuses
    );

    // Anche gli elenchi possono registrare scadenze. Stesso ordine di lock a parità di data.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Participation> findByUserIdOrderByAcceptedAtDescIdDesc(Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Participation> findByMissionIdOrderByAcceptedAtDescIdDesc(Long missionId);
}
