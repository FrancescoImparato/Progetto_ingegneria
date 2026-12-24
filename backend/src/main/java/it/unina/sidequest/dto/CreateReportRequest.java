// dto/CreateReportRequest.java
package it.unina.sidequest.dto;

import it.unina.sidequest.model.ReportReason;
import jakarta.validation.constraints.*;

public record CreateReportRequest(
    @NotNull Long missionId,
    @NotNull ReportReason reason,
    @NotBlank @Size(min = 5, max = 1000) String details
) {}