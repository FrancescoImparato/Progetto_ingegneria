// dto/DecideReportRequest.java
package it.unina.sidequest.dto;

import it.unina.sidequest.model.ModerationAction;
import jakarta.validation.constraints.*;

public record DecideReportRequest(
    @NotNull ModerationAction action,
    @NotBlank @Size(min = 5, max = 1000) String decisionNote
) {}