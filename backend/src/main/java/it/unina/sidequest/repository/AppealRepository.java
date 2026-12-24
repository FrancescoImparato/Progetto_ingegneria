// repository/AppealRepository.java
package it.unina.sidequest.repository;

import it.unina.sidequest.model.Appeal;
import it.unina.sidequest.model.AppealTargetType;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface AppealRepository extends JpaRepository<Appeal, Long> {
    boolean existsByTargetTypeAndTargetId(AppealTargetType targetType, Long targetId);
    List<Appeal> findByRequesterIdOrderByCreatedAtDesc(Long requesterId);
    List<Appeal> findAllByOrderByCreatedAtDesc();
}