package org.infosmid.event.api;

import java.net.URI;

import org.infosmid.event.model.EventNotConfirmedException;
import org.infosmid.event.model.EventTypeNotFoundException;
import org.infosmid.event.model.EventRejectedException;
import org.infosmid.event.model.NotEventOwnerException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Turns each rejection into a problem detail (RFC 9457). */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(EventRejectedException.class)
    ProblemDetail rejected(EventRejectedException e) {
        return problem(HttpStatus.BAD_REQUEST, e);
    }

    // UC-001 A9: The registry holds no such event type or version.
    @ExceptionHandler(EventTypeNotFoundException.class)
    ProblemDetail notFound(EventTypeNotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, e);
    }

    // UC-002 BR-012: A producer that is not the owner gets the status code 403.
    @ExceptionHandler(NotEventOwnerException.class)
    ProblemDetail notOwner(NotEventOwnerException e) {
        return problem(HttpStatus.FORBIDDEN, e);
    }

    @ExceptionHandler(EventNotConfirmedException.class)
    ProblemDetail notConfirmed(EventNotConfirmedException e) {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, e);
    }

    private static ProblemDetail problem(HttpStatus status, RuntimeException e) {
        var problem = ProblemDetail.forStatusAndDetail(status, e.getMessage());
        problem.setType(URI.create("urn:problem:" + e.getClass().getSimpleName()));
        return problem;
    }
}
