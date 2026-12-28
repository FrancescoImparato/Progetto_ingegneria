// repository/ReportRepository.java
package it.unina.sidequest.repository;

import it.unina.sidequest.model.ModerationAction;
import it.unina.sidequest.model.Report;
import it.unina.sidequest.model.ReportStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface ReportRepository extends JpaRepository<Report, Long> {
    boolean existsByReporterIdAndMissionIdAndStatus(Long reporterId, Long missionId, ReportStatus status);
    List<Report> findByReporterIdOrderByCreatedAtDesc(Long reporterId);
    List<Report> findAllByOrderByCreatedAtDesc();

    // Lo storico resta immutato. Solo un riesame accolto annulla la sanzione collegata.
    @Query("""
        select distinct r.actionTaken from Report r
        where r.mission.id = :missionId
          and r.status = it.unina.sidequest.model.ReportStatus.ACTION_TAKEN
          and not exists (
              select a.id from Appeal a
              where a.targetType = it.unina.sidequest.model.AppealTargetType.MODERATION_REPORT
                and a.targetId = r.id
                and a.status = it.unina.sidequest.model.AppealStatus.ACCEPTED
          )
        """)
    List<ModerationAction> findActiveSanctions(@Param("missionId") Long missionId);
}
