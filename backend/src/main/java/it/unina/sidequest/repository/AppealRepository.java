// repository/AppealRepository.java
package it.unina.sidequest.repository;

import it.unina.sidequest.model.Appeal;
import it.unina.sidequest.model.AppealTargetType;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import java.util.List;
import java.util.Optional;

public interface AppealRepository extends JpaRepository<Appeal, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Appeal> findForUpdateById(Long id);

    boolean existsByTargetTypeAndTargetId(AppealTargetType targetType, Long targetId);
    List<Appeal> findByRequesterIdOrderByCreatedAtDesc(Long requesterId);
    List<Appeal> findAllByOrderByCreatedAtDesc();
}
