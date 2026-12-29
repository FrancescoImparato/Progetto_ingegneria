package it.unina.sidequest.exception;

import java.time.Instant;

public record ApiError(String timestamp, String error) {
    public static ApiError of(String message) {
        return new ApiError(Instant.now().toString(), message);
    }

    public static ApiError forStatus(int status) {
        return of(switch (status) {
            case 400 -> "Richiesta non valida";
            case 401 -> "Autenticazione richiesta o non valida";
            case 403 -> "Accesso negato";
            case 404 -> "Risorsa non trovata";
            case 405 -> "Metodo non consentito";
            case 415 -> "Formato non supportato";
            default -> status >= 500 ? "Errore interno del server" : "Richiesta non accettata";
        });
    }
}
