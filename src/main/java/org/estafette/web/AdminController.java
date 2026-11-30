package org.estafette.web;

import java.security.Principal;
import java.time.Instant;

import org.estafette.post.Post;
import org.estafette.post.PostService;
import org.estafette.post.PostStatus;
import org.estafette.user.AccountRules;
import org.estafette.user.AppUser;
import org.estafette.user.AppUserRepository;
import org.estafette.user.CurrentUser;
import org.estafette.user.Role;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Pages réservées aux administrateurs (protégées par /admin/** dans SecurityConfig). */
@Controller
@RequestMapping("/admin")
public class AdminController {


    private final PostService service;
    private final CurrentUser currentUser;
    private final AppUserRepository users;
    private final PasswordEncoder encoder;
    private final Dates dates;
    private final ObjectProvider<JavaMailSender> mailSender;

    public AdminController(PostService service, CurrentUser currentUser, AppUserRepository users,
                           PasswordEncoder encoder, Dates dates, ObjectProvider<JavaMailSender> mailSender) {
        this.mailSender = mailSender;
        this.dates = dates;
        this.service = service;
        this.currentUser = currentUser;
        this.users = users;
        this.encoder = encoder;
    }

    // --- Validation des publications ---

    @GetMapping("/queue")
    String queue(Model model) {
        model.addAttribute("posts", service.reviewQueue());
        model.addAttribute("scheduled", service.scheduled());
        return "admin/queue";
    }

    @PostMapping("/posts/{id}/schedule")
    String schedule(@PathVariable Long id, @RequestParam String scheduledAt, Principal principal, RedirectAttributes flash) {
        Instant when = dates.parse(scheduledAt);
        service.approveAndSchedule(id, currentUser.get(principal), when);
        flash.addFlashAttribute("success", "Publication validée, programmée pour le " + dates.fmt(when) + ".");
        return "redirect:/posts/" + id;
    }

    @PostMapping("/posts/{id}/unschedule")
    String unschedule(@PathVariable Long id, Principal principal, RedirectAttributes flash) {
        service.unschedule(id, currentUser.get(principal));
        flash.addFlashAttribute("success", "Programmation annulée : la publication est de nouveau en attente de validation.");
        return "redirect:/posts/" + id;
    }

    @PostMapping("/posts/{id}/publish")
    String publish(@PathVariable Long id, Principal principal, RedirectAttributes flash) {
        AppUser me = currentUser.get(principal);
        service.approveAndPublish(id, me);
        Post post = service.get(id, me);
        if (post.getStatus() == PostStatus.PUBLISHED) {
            flash.addFlashAttribute("success", "Publication validée et publiée sur Facebook.");
        } else {
            flash.addFlashAttribute("error", post.getPublishError());
        }
        return "redirect:/posts/" + id;
    }

    @PostMapping("/posts/{id}/reject")
    String reject(@PathVariable Long id, @RequestParam String comment, Principal principal, RedirectAttributes flash) {
        service.reject(id, currentUser.get(principal), comment);
        flash.addFlashAttribute("success", "Publication renvoyée à son auteur.");
        return "redirect:/admin/queue";
    }

    // --- Utilisateurs ---

    @GetMapping("/users")
    String users(Model model) {
        model.addAttribute("users", users.findAllByOrderByDisplayNameAsc());
        model.addAttribute("roles", Role.values());
        model.addAttribute("mailConfigured", mailSender.getIfAvailable() != null);
        return "admin/users";
    }

    @PostMapping("/users")
    String createUser(@RequestParam String username, @RequestParam String displayName,
                      @RequestParam String password, @RequestParam Role role,
                      @RequestParam(required = false) String email, RedirectAttributes flash) {
        String login = username.strip().toLowerCase();
        if (login.isEmpty() || displayName.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Identifiant et nom sont obligatoires.");
        }
        if (users.existsByUsername(login)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "L'identifiant « " + login + " » existe déjà.");
        }
        checkPassword(password);
        AppUser user = new AppUser(login, displayName.strip(), encoder.encode(password), role);
        user.setEmail(checkEmail(email));
        users.save(user);
        flash.addFlashAttribute("success", "Utilisateur « " + login + " » créé.");
        return "redirect:/admin/users";
    }

    @PostMapping("/users/{id}/password")
    String resetPassword(@PathVariable Long id, @RequestParam String password, RedirectAttributes flash) {
        AppUser user = users.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        checkPassword(password);
        user.setPasswordHash(encoder.encode(password));
        users.save(user);
        flash.addFlashAttribute("success", "Mot de passe de « " + user.getUsername() + " » modifié.");
        return "redirect:/admin/users";
    }

    @PostMapping("/users/{id}/email")
    String changeEmail(@PathVariable Long id, @RequestParam(required = false) String email, RedirectAttributes flash) {
        AppUser user = users.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        user.setEmail(checkEmail(email));
        users.save(user);
        flash.addFlashAttribute("success", user.getEmail() == null
            ? "Adresse e-mail de « " + user.getUsername() + " » effacée : plus de notifications."
            : "Adresse e-mail de « " + user.getUsername() + " » enregistrée.");
        return "redirect:/admin/users";
    }

    @PostMapping("/users/{id}/toggle")
    String toggle(@PathVariable Long id, Principal principal, RedirectAttributes flash) {
        AppUser user = users.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (user.getId().equals(currentUser.get(principal).getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Vous ne pouvez pas désactiver votre propre compte.");
        }
        user.setEnabled(!user.isEnabled());
        users.save(user);
        flash.addFlashAttribute("success", "Compte « " + user.getUsername() + " » " + (user.isEnabled() ? "réactivé." : "désactivé."));
        return "redirect:/admin/users";
    }

    private static String checkEmail(String email) {
        return AccountRules.checkEmail(email);
    }

    private static void checkPassword(String password) {
        AccountRules.checkPassword(password);
    }
}
