// dto/DecideAppealRequest.java
package it.unina.sidequest.dto;

import jakarta.validation.constraints.*;

public record DecideAppealRequest(
    boolean accepted,
    @NotBlank @Size(min = 5, max = 1000) String decisionNote
) {}