package org.estafette.user;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Règles communes aux comptes : page « Utilisateurs » (administrateur) et page « Mon compte ». */
public final class AccountRules {

    public static final int MIN_PASSWORD = 8;

    private AccountRules() {
    }

    /**
     * Vérification volontairement simple : un « @ », un point dans le domaine, pas d'espace.
     *
     * @return l'adresse nettoyée, ou {@code null} si elle est vide (pas d'adresse)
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
