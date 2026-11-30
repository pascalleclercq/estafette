package org.estafette.web;

import java.io.IOException;
import java.security.Principal;

import org.estafette.OrganizationProperties;
import org.estafette.facebook.FacebookSettings;
import org.estafette.facebook.FacebookPublisher;
import org.estafette.post.PostService;
import org.estafette.user.AppUser;
import org.estafette.user.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.support.RequestContextUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Données communes à toutes les pages + affichage des erreurs « métier ». */
@ControllerAdvice
public class GlobalModel {

    private final CurrentUser currentUser;
    private final PostService postService;
    private final FacebookPublisher publisher;
    private final FacebookSettings facebook;
    private final OrganizationProperties organization;

    public GlobalModel(CurrentUser currentUser, PostService postService, FacebookPublisher publisher,
                       FacebookSettings facebook, OrganizationProperties organization) {
        this.organization = organization;
        this.currentUser = currentUser;
        this.postService = postService;
        this.publisher = publisher;
        this.facebook = facebook;
    }

    @ModelAttribute("me")
    AppUser me(Principal principal) {
        return principal == null ? null : currentUser.get(principal);
    }

    @ModelAttribute("pendingCount")
    long pendingCount(Principal principal) {
        return principal == null ? 0 : postService.pendingCount();
    }

    @ModelAttribute("facebookLive")
    boolean facebookLive() {
        return publisher.isLive();
    }

    @ModelAttribute("org")
    OrganizationProperties organization() {
        return organization;
    }

    /** Nom affiché dans l'aperçu Facebook : celui de la page, à défaut celui de l'organisation. */
    @ModelAttribute("pageName")
    String pageName() {
        String page = facebook.current().pageName();
        return page != null && !page.isBlank() ? page : organization.name();
    }

    /** Erreurs de règle de gestion (409/400) : on revient sur la page précédente avec un message. */
    @ExceptionHandler(ResponseStatusException.class)
    String handle(ResponseStatusException e, HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (e.getStatusCode() != HttpStatus.CONFLICT && e.getStatusCode() != HttpStatus.BAD_REQUEST) {
            response.sendError(e.getStatusCode().value()); // 403, 404… : page d'erreur standard
            return null;
        }
        return back(request, e.getReason());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    String handle(MaxUploadSizeExceededException e, HttpServletRequest request) {
        return back(request, "Images trop volumineuses : 10 Mo maximum par image, 60 Mo au total par envoi.");
    }

    private static String back(HttpServletRequest request, String message) {
        RequestContextUtils.getOutputFlashMap(request).put("error", message);
        String referer = request.getHeader("Referer");
        return "redirect:" + (referer != null ? referer : "/");
    }
}
