package it.unina.sidequest.repository;

import it.unina.sidequest.model.Participation;
import it.unina.sidequest.model.ParticipationStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface ParticipationRepository extends JpaRepository<Participation, Long> {

    boolean existsByMissionId(Long missionId);

    boolean existsByUserIdAndMissionIdAndStatusIn(
        Long userId, Long missionId, Collection<ParticipationStatus> statuses
    );

    List<Participation> findByUserIdOrderByAcceptedAtDesc(Long userId);

    List<Participation> findByMissionIdOrderByAcceptedAtDesc(Long missionId);
}