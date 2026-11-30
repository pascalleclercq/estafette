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
 * Dates displayed / entered in the organization's time zone ({@code app.timezone}).
 * In templates: {@code ${@dates.fmt(post.updatedAt)}}, {@code ${@dates.input(post.scheduledAt)}}.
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

    /** Value for an {@code <input type="datetime-local">} field. */
    public String input(Instant instant) {
        return instant == null ? "" : INPUT.format(instant.atZone(zone).toLocalDateTime());
    }

    /** Like {@link #input}, but empty if the date is in the past (to pre-fill a scheduling form). */
    public String inputIfFuture(Instant instant) {
        return instant != null && instant.isAfter(Instant.now()) ? input(instant) : "";
    }

    /** Minimum value of a datetime-local field: now (rounded up to the next minute). */
    public String minInput() {
        return input(Instant.now().truncatedTo(ChronoUnit.MINUTES).plus(1, ChronoUnit.MINUTES));
    }

    /** Reads the value of a datetime-local field; {@code null} if empty. */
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
