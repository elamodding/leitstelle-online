package de.leitstellelive.admin;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Nötiges Recht für einen Aufruf unter {@code /api/v1/admin}. Ohne diese Angabe lehnt {@link AdminGuard} ihn ab. */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface Requires {

    /** Eines davon genügt. Leer: nur für den Owner. */
    Permission[] value() default {};

    /** Jedes Teammitglied darf fragen. Was es sieht, richtet sich in der Antwort nach seinen Rechten. */
    boolean team() default false;
}
