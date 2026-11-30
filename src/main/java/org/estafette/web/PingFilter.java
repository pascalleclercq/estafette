package org.estafette.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * {@code GET /ping} répond « ok » pour un service de ping externe (cron-job.org…) qui empêche l'hébergeur de mettre
 * l'application en veille : endormie, elle n'envoie plus les publications programmées.
 * <p>
 * C'est un filtre placé avant Spring Security et Spring MVC, et non un contrôleur : pas de session, pas de cookie et
 * surtout aucune requête en base (les attributs communs des pages, eux, lisent la connexion Facebook en base). Un
 * ping toutes les 30 minutes ne réveille donc pas la base « serverless » (Neon), qui reste en veille.
 */
public class PingFilter extends OncePerRequestFilter {

    static final String PATH = "/ping";

    @Configuration
    static class Registration {
        @Bean
        FilterRegistrationBean<PingFilter> pingFilter() {
            FilterRegistrationBean<PingFilter> registration = new FilterRegistrationBean<>(new PingFilter());
            registration.addUrlPatterns(PATH);
            registration.setOrder(Ordered.HIGHEST_PRECEDENCE);   // avant Spring Security (session, cookie)
            return registration;
        }
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!PATH.equals(request.getRequestURI().substring(request.getContextPath().length()))) {
            chain.doFilter(request, response);
            return;
        }
        String method = request.getMethod();
        if (!"GET".equals(method) && !"HEAD".equals(method)) {
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            response.setHeader("Allow", "GET, HEAD");
            return;
        }
        byte[] body = "ok\n".getBytes(StandardCharsets.US_ASCII);
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("text/plain;charset=US-ASCII");
        response.setHeader("Cache-Control", "no-store");
        response.setContentLength(body.length);
        if ("GET".equals(method)) {
            response.getOutputStream().write(body);
        }
    }
}
