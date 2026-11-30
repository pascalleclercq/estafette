package org.estafette.web;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Dates affichées / saisies dans le fuseau de l'association ({@code app.timezone}).
 * Dans les templates : {@code ${@dates.fmt(post.updatedAt)}}, {@code ${@dates.input(post.scheduledAt)}}.
 */
@Component("dates")
public class Dates {

    private static final DateTimeFormatter INPUT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    private final ZoneId zone;
    private final DateTimeFormatter display;

    public Dates(@Value("${app.timezone:Europe/Paris}") ZoneId zone) {
        this.zone = zone;
        this.display = DateTimeFormatter.ofPattern("EEE dd/MM/yyyy 'à' HH:mm", java.util.Locale.FRENCH).withZone(zone);
    }

    public String fmt(Instant instant) {
        return instant == null ? "" : display.format(instant);
    }

    /** Valeur pour un champ {@code <input type="datetime-local">}. */
    public String input(Instant instant) {
        return instant == null ? "" : INPUT.format(instant.atZone(zone).toLocalDateTime());
    }

    /** Comme {@link #input}, mais vide si la date est passée (pour pré-remplir un formulaire de programmation). */
    public String inputIfFuture(Instant instant) {
        return instant != null && instant.isAfter(Instant.now()) ? input(instant) : "";
    }

    /** Valeur minimale d'un champ datetime-local : maintenant (arrondi à la minute suivante). */
    public String minInput() {
        return input(Instant.now().truncatedTo(ChronoUnit.MINUTES).plus(1, ChronoUnit.MINUTES));
    }

    /** Lit la valeur d'un champ datetime-local ; {@code null} si vide. */
    public Instant parse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(value).atZone(zone).toInstant();
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Date invalide : " + value);
        }
    }
}
