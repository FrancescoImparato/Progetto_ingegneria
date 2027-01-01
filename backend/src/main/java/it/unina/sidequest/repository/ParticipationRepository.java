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

    // Stesso ordine degli elenchi. Il tentativo contestato e i successivi vanno letti sotto lock.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        select p from Participation p
        where p.user.id = :userId
          and p.mission.id = (select t.mission.id from Participation t where t.id = :targetId)
        order by p.acceptedAt desc, p.id desc
        """)
    List<Participation> lockAttemptsForAppeal(@Param("userId") Long userId, @Param("targetId") Long targetId);

    // Per una nuova adesione anche un tentativo completato rimane bloccante.
    default boolean hasActiveOrCompletedAttempt(Long userId, Long missionId) {
        return existsByUserIdAndMissionIdAndStatusIn(userId, missionId,
                List.of(ParticipationStatus.IN_PROGRESS, ParticipationStatus.PENDING_VERIFICATION,
                        ParticipationStatus.COMPLETED));
    }

    boolean existsByUserIdAndMissionIdAndStatusIn(
        Long userId, Long missionId, Collection<ParticipationStatus> statuses
    );

    // Anche gli elenchi possono registrare scadenze. Stesso ordine di lock a parità di data.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Participation> findByUserIdOrderByAcceptedAtDescIdDesc(Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Participation> findByMissionIdOrderByAcceptedAtDescIdDesc(Long missionId);
}
