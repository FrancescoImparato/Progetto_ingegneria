package it.unina.sidequest.dto;
// dto/AuthResponse.java

public record AuthResponse(String token, UserProfileResponse user) {}