// dto/VerifyProofRequest.java
package it.unina.sidequest.dto;

import jakarta.validation.constraints.Size;

public record VerifyProofRequest(
    boolean approved,
    @Size(max = 500) String note
) {}