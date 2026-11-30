package org.estafette.web;

import java.security.Principal;
import java.time.Duration;
import java.util.List;

import org.estafette.post.Post;
import org.estafette.post.PostService;
import org.estafette.post.ImageChanges;
import org.estafette.image.ImageStorage;
import org.estafette.text.FacebookTextConverter;
import org.estafette.text.HtmlSanitizer;
import org.estafette.user.AppUser;
import org.estafette.user.CurrentUser;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class PostController {

    private final PostService service;
    private final CurrentUser currentUser;
    private final ImageStorage images;
    private final HtmlSanitizer sanitizer;
    private final FacebookTextConverter converter;
    private final Dates dates;

    public PostController(PostService service, CurrentUser currentUser, ImageStorage images,
                          HtmlSanitizer sanitizer, FacebookTextConverter converter, Dates dates) {
        this.dates = dates;
        this.service = service;
        this.currentUser = currentUser;
        this.images = images;
        this.sanitizer = sanitizer;
        this.converter = converter;
    }

    @GetMapping("/")
    String home() {
        return "redirect:/posts";
    }

    @GetMapping("/login")
    String login() {
        return "login";
    }

    @GetMapping("/posts")
    String list(Principal principal, Model model) {
        model.addAttribute("posts", service.listFor(currentUser.get(principal)));
        return "posts/list";
    }

    @GetMapping("/posts/new")
    String newPost(Model model) {
        model.addAttribute("post", null);
        model.addAttribute("maxLength", FacebookTextConverter.MAX_LENGTH);
        model.addAttribute("maxImages", service.getMaxImages());
        return "posts/edit";
    }

    @PostMapping("/posts")
    String create(Principal principal, @RequestParam String title, @RequestParam String contentHtml,
                  @RequestParam(name = "images", required = false) List<MultipartFile> newImages,
                  @RequestParam(required = false) String scheduledAt,
                  @RequestParam(defaultValue = "save") String action, RedirectAttributes flash) {
        AppUser me = currentUser.get(principal);
        Post post = service.create(me, title, contentHtml, new ImageChanges(newImages, List.of(), null), dates.parse(scheduledAt));
        return afterSave(post, me, action, flash);
    }

    @GetMapping("/posts/{id}")
    String view(@PathVariable Long id, Principal principal, Model model) {
        AppUser me = currentUser.get(principal);
        Post post = service.get(id, me);
        model.addAttribute("post", post);
        model.addAttribute("fbText", service.facebookText(post));
        model.addAttribute("mentions", org.estafette.text.Mentions.in(post.getContentHtml()));
        model.addAttribute("pageMentioning", converter.isPageMentioning());
        model.addAttribute("canEdit", service.canEdit(post, me));
        model.addAttribute("canSubmit", service.canSubmit(post, me));
        model.addAttribute("canReview", service.canReview(post, me));
        model.addAttribute("canUnschedule", service.canUnschedule(post, me));
        model.addAttribute("canDelete", service.canDelete(post, me));
        return "posts/view";
    }

    @GetMapping("/posts/{id}/edit")
    String edit(@PathVariable Long id, Principal principal, Model model) {
        AppUser me = currentUser.get(principal);
        Post post = service.get(id, me);
        if (!service.canEdit(post, me)) {
            return "redirect:/posts/" + id;
        }
        model.addAttribute("post", post);
        model.addAttribute("maxLength", FacebookTextConverter.MAX_LENGTH);
        model.addAttribute("maxImages", service.getMaxImages());
        return "posts/edit";
    }

    @PostMapping("/posts/{id}")
    String update(@PathVariable Long id, Principal principal, @RequestParam String title,
                  @RequestParam String contentHtml,
                  @RequestParam(name = "images", required = false) List<MultipartFile> newImages,
                  @RequestParam(required = false) List<String> removeImages,
                  @RequestParam(required = false) String coverImage,
                  @RequestParam(required = false) String scheduledAt,
                  @RequestParam(defaultValue = "save") String action, RedirectAttributes flash) {
        AppUser me = currentUser.get(principal);
        Post post = service.update(id, me, title, contentHtml,
            new ImageChanges(newImages, removeImages, coverImage), dates.parse(scheduledAt));
        return afterSave(post, me, action, flash);
    }

    private String afterSave(Post post, AppUser me, String action, RedirectAttributes flash) {
        if ("submit".equals(action)) {
            try {
                service.submit(post.getId(), me);
            } catch (ResponseStatusException e) {
                // le brouillon est enregistré : on revient sur l'éditeur avec le message, sans rien perdre
                flash.addFlashAttribute("error", "Brouillon enregistré, mais pas envoyé : " + e.getReason());
                return "redirect:/posts/" + post.getId() + "/edit";
            }
            flash.addFlashAttribute("success", "Publication envoyée pour validation.");
        } else {
            flash.addFlashAttribute("success", "Brouillon enregistré.");
        }
        return "redirect:/posts/" + post.getId();
    }

    @PostMapping("/posts/{id}/submit")
    String submit(@PathVariable Long id, Principal principal, RedirectAttributes flash) {
        service.submit(id, currentUser.get(principal));
        flash.addFlashAttribute("success", "Publication envoyée pour validation.");
        return "redirect:/posts/" + id;
    }

    @PostMapping("/posts/{id}/delete")
    String delete(@PathVariable Long id, Principal principal, RedirectAttributes flash) {
        service.delete(id, currentUser.get(principal));
        flash.addFlashAttribute("success", "Publication supprimée.");
        return "redirect:/posts";
    }

    @GetMapping("/posts/{id}/images/{name}")
    ResponseEntity<byte[]> image(@PathVariable Long id, @PathVariable String name, Principal principal) {
        Post post = service.get(id, currentUser.get(principal));
        if (!post.getImages().contains(name)) { // seulement les images de cette publication
            return ResponseEntity.notFound().build();
        }
        return images.load(name)
            .map(img -> ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(img.contentType()))
                // le nom est unique et une image ne change jamais : cache navigateur (privé : page authentifiée)
                .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePrivate().immutable())
                .body(img.bytes()))
            .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** Aperçu en direct depuis l'éditeur : renvoie le texte tel qu'il partira sur Facebook. */
    @PostMapping(value = "/preview", produces = "text/plain;charset=UTF-8")
    @ResponseBody
    String preview(@RequestParam(defaultValue = "") String html) {
        return converter.convert(sanitizer.sanitize(html));
    }
}
