package org.estafette.user;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Account rules shared by the "Utilisateurs" page (administrator) and the "Mon compte" page. */
public final class AccountRules {

    public static final int MIN_PASSWORD = 8;

    private AccountRules() {
    }

    /**
     * Deliberately simple check: an "@", a dot in the domain, no spaces.
     *
     * @return the cleaned-up address, or {@code null} if it is empty (no address)
     */
    public static String checkEmail(String email) {
        if (email == null || email.isBlank()) {
            return null;
        }
        String e = email.strip();
        if (!e.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+") || e.length() > 254) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Adresse e-mail invalide : " + e);
        }
        return e;
    }

    public static void checkPassword(String password) {
        if (password == null || password.length() < MIN_PASSWORD) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Le mot de passe doit faire au moins " + MIN_PASSWORD + " caractères.");
        }
    }
}
