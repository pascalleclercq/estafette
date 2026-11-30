package org.estafette.web;

import java.security.Principal;

import org.estafette.user.AccountRules;
import org.estafette.user.AppUser;
import org.estafette.user.AppUserRepository;
import org.estafette.user.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** « Mon compte » : chaque utilisateur change lui-même son mot de passe et son adresse e-mail. */
@Controller
@RequestMapping("/account")
public class AccountController {

    private final CurrentUser currentUser;
    private final AppUserRepository users;
    private final PasswordEncoder encoder;

    public AccountController(CurrentUser currentUser, AppUserRepository users, PasswordEncoder encoder) {
        this.currentUser = currentUser;
        this.users = users;
        this.encoder = encoder;
    }

    @GetMapping
    String page(Model model) {
        model.addAttribute("minPassword", AccountRules.MIN_PASSWORD);
        return "account";
    }

    @PostMapping("/password")
    String changePassword(Principal principal, @RequestParam String currentPassword, @RequestParam String newPassword,
                          @RequestParam String confirmPassword, RedirectAttributes flash) {
        AppUser me = currentUser.get(principal);
        if (!encoder.matches(currentPassword, me.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mot de passe actuel incorrect.");
        }
        AccountRules.checkPassword(newPassword);
        if (!newPassword.equals(confirmPassword)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Les deux nouveaux mots de passe ne sont pas identiques.");
        }
        me.setPasswordHash(encoder.encode(newPassword));
        users.save(me);
        flash.addFlashAttribute("success", "Mot de passe modifié.");
        return "redirect:/account";
    }

    @PostMapping("/email")
    String changeEmail(Principal principal, @RequestParam(required = false) String email, RedirectAttributes flash) {
        AppUser me = currentUser.get(principal);
        me.setEmail(AccountRules.checkEmail(email));
        users.save(me);
        flash.addFlashAttribute("success", me.getEmail() == null ? "Adresse e-mail effacée." : "Adresse e-mail enregistrée.");
        return "redirect:/account";
    }
}
