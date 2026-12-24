// dto/CreateAppealRequest.java
package it.unina.sidequest.dto;

import it.unina.sidequest.model.AppealTargetType;
import jakarta.validation.constraints.*;

public record CreateAppealRequest(
    @NotNull AppealTargetType targetType,
    @NotNull Long targetId,
    @NotBlank @Size(min = 5, max = 1000) String reason
) {}