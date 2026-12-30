package de.leitstellelive.core;

import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** Einheitliches Fehlerformat: {@code {"message": "..."}}. Interne Details bleiben im Log. */
@RestControllerAdvice
class ErrorHandler {

    private static final Logger log = LoggerFactory.getLogger(ErrorHandler.class);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<Map<String, String>> api(ApiException e) {
        return body(e.status().value(), e.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, String>> validation(MethodArgumentNotValidException e) {
        var error = e.getBindingResult().getFieldError();
        return body(400, error == null ? "Ungültige Eingabe." : error.getDefaultMessage());
    }

    /** Unlesbarer Inhalt oder ein unbekannter Wert in der Adresse. */
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<Map<String, String>> unreadable(Exception e) {
        return body(400, "Ungültige Anfrage.");
    }

    @ExceptionHandler(TransientDataAccessException.class)
    ResponseEntity<Map<String, String>> transientError(TransientDataAccessException e) {
        log.warn("Vorübergehender Datenbankfehler", e);
        return body(503, "Der Server ist gerade ausgelastet. Bitte versuche es erneut.");
    }

    /** Der Browser hat die Verbindung schon getrennt, etwa beim Neuladen der Seite. Es gibt niemanden mehr, dem man antworten könnte. */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    void gone(AsyncRequestNotUsableException e) {
        log.debug("Verbindung vom Browser getrennt: {}", e.getMessage());
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, String>> other(Exception e) {
        // Standardfehler von Spring (404, 405, fehlende Parameter ...) behalten ihren Status.
        if (e instanceof ErrorResponse response) {
            HttpStatus status = HttpStatus.resolve(response.getStatusCode().value());
            return body(response.getStatusCode().value(), status == null ? "Fehler" : status.getReasonPhrase());
        }
        log.error("Unerwarteter Fehler", e);
        return body(500, "Interner Fehler. Bitte versuche es später erneut.");
    }

    private static ResponseEntity<Map<String, String>> body(int status, String message) {
        return ResponseEntity.status(status).body(Map.of("message", message));
    }
}
