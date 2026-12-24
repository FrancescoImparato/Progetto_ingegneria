// repository/ReportRepository.java
package it.unina.sidequest.repository;

import it.unina.sidequest.model.Report;
import it.unina.sidequest.model.ReportStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ReportRepository extends JpaRepository<Report, Long> {
    boolean existsByReporterIdAndMissionIdAndStatus(Long reporterId, Long missionId, ReportStatus status);
    List<Report> findByReporterIdOrderByCreatedAtDesc(Long reporterId);
    List<Report> findAllByOrderByCreatedAtDesc();
}