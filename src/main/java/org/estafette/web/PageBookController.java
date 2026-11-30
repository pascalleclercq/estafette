package org.estafette.web;

import java.util.List;

import org.estafette.mention.MentionablePage;
import org.estafette.mention.PageBook;
import org.estafette.text.FacebookTextConverter;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Carnet des pages à mentionner : géré par les administrateurs, consulté par l'éditeur de tous. */
@Controller
public class PageBookController {

    /** Ce que l'éditeur reçoit pour l'auto-complétion. */
    record Suggestion(String name, String url, String pageId) {
    }

    private final PageBook book;
    private final FacebookTextConverter converter;

    public PageBookController(PageBook book, FacebookTextConverter converter) {
        this.book = book;
        this.converter = converter;
    }

    @GetMapping("/mentions")
    @ResponseBody
    List<Suggestion> suggestions() {
        return book.all().stream().map(p -> new Suggestion(p.getName(), p.getUrl(), p.getPageId())).toList();
    }

    @GetMapping("/admin/pages")
    String list(Model model) {
        model.addAttribute("pages", book.all());
        model.addAttribute("pageMentioning", converter.isPageMentioning());
        return "admin/pages";
    }

    @PostMapping("/admin/pages")
    String add(@RequestParam String name, @RequestParam(required = false) String url,
               @RequestParam(required = false) String pageId, RedirectAttributes flash) {
        MentionablePage page = book.add(name, url, pageId);
        flash.addFlashAttribute("success", "« " + page.getName() + " » ajoutée au carnet.");
        return "redirect:/admin/pages";
    }

    @PostMapping("/admin/pages/{id}")
    String update(@PathVariable Long id, @RequestParam String name, @RequestParam(required = false) String url,
                  @RequestParam(required = false) String pageId, RedirectAttributes flash) {
        MentionablePage page = book.update(id, name, url, pageId);
        flash.addFlashAttribute("success", "« " + page.getName() + " » mise à jour.");
        return "redirect:/admin/pages";
    }

    @PostMapping("/admin/pages/{id}/delete")
    String delete(@PathVariable Long id, RedirectAttributes flash) {
        book.delete(id);
        flash.addFlashAttribute("success", "Page retirée du carnet (les publications qui la mentionnent gardent son nom).");
        return "redirect:/admin/pages";
    }
}
