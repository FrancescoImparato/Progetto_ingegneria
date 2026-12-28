// repository/ModerationLogRepository.java
package it.unina.sidequest.repository;

import it.unina.sidequest.model.ModerationLog;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ModerationLogRepository extends JpaRepository<ModerationLog, Long> {
    boolean existsByTargetTypeAndTargetIdAndAction(String targetType, Long targetId, String action);

    List<ModerationLog> findAllByOrderByCreatedAtDesc();
}
