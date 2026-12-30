package de.leitstellelive.core;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.method.annotation.ExceptionHandlerMethodResolver;

class ErrorHandlerTest {

    private final ExceptionHandlerMethodResolver methods = new ExceptionHandlerMethodResolver(ErrorHandler.class);

    /** Ein getrennter Browser ist kein Fehler des Servers und gehört nicht als solcher ins Protokoll. */
    @Test
    void aClosedConnectionIsNoServerError() {
        assertThat(methods.resolveMethodByThrowable(new AsyncRequestNotUsableException("broken pipe")).getName()).isEqualTo("gone");
        assertThat(methods.resolveMethodByThrowable(new IllegalStateException("x")).getName()).isEqualTo("other");
    }
}
