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
 * {@code GET /ping} answers "ok" for an external ping service (cron-job.org…) that keeps the host from putting
 * the application to sleep: while asleep, it no longer sends scheduled posts.
 * <p>
 * It is a filter placed before Spring Security and Spring MVC, not a controller: no session, no cookie and
 * above all no database query (the attributes shared by pages do read the Facebook connection from the database).
 * A ping every 30 minutes therefore does not wake up the "serverless" database (Neon), which stays suspended.
 */
public class PingFilter extends OncePerRequestFilter {

    static final String PATH = "/ping";

    @Configuration
    static class Registration {
        @Bean
        FilterRegistrationBean<PingFilter> pingFilter() {
            FilterRegistrationBean<PingFilter> registration = new FilterRegistrationBean<>(new PingFilter());
            registration.addUrlPatterns(PATH);
            registration.setOrder(Ordered.HIGHEST_PRECEDENCE);   // before Spring Security (session, cookie)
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
