package it.unina.sidequest.exception;

import org.springframework.http.HttpStatus;

// Il comando arriva troppo tardi, ma la transizione a EXPIRED deve essere confermata.
public class ParticipationExpiredException extends BusinessException {
    public ParticipationExpiredException(String message) {
        super(message, HttpStatus.CONFLICT);
    }
}
