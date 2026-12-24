// dto/SubmitProgressRequest.java
package it.unina.sidequest.dto;

import jakarta.validation.constraints.Size;

public record SubmitProgressRequest(
    @Size(max = 1000) String proofText,
    @Size(max = 500) String proofImageUrl
) {}