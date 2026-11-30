package org.estafette.user;

import java.security.Principal;

import org.springframework.stereotype.Component;

/** Retrouve l'utilisateur applicatif correspondant à l'utilisateur connecté. */
@Component
public class CurrentUser {

    private final AppUserRepository users;

    public CurrentUser(AppUserRepository users) {
        this.users = users;
    }

    public AppUser get(Principal principal) {
        return users.findByUsername(principal.getName())
            .orElseThrow(() -> new IllegalStateException("Utilisateur inconnu : " + principal.getName()));
    }
}
