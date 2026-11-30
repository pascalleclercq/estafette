package org.estafette.mail;

import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import org.estafette.OrganizationProperties;
import org.estafette.post.Post;
import org.estafette.user.AppUser;
import org.estafette.user.AppUserRepository;
import org.estafette.user.Role;
import org.estafette.web.Dates;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

/**
 * Emails the active administrators who have an address:
 * <ul>
 *   <li>when a post is submitted for review;</li>
 *   <li>when a scheduled post could not go out (Facebook error, too late).</li>
 * </ul>
 * Emails are sent in the background: a slow or broken SMTP server neither blocks nor fails
 * the user's action (the error is only logged). Without a configured SMTP server
 * ({@code spring.mail.host}), emails are written to the logs.
 */
@Component
public class AdminNotifier {

    private static final Logger log = LoggerFactory.getLogger(AdminNotifier.class);
    private static final int EXCERPT = 1000;

    private final ObjectProvider<JavaMailSender> mailSender;
    private final AppUserRepository users;
    private final MailProperties props;
    private final OrganizationProperties organization;
    private final Dates dates;
    private final Executor executor;

    public AdminNotifier(ObjectProvider<JavaMailSender> mailSender, AppUserRepository users, MailProperties props,
                         OrganizationProperties organization, Dates dates) {
        this.mailSender = mailSender;
        this.users = users;
        this.props = props;
        this.organization = organization;
        this.dates = dates;
        this.executor = props.async() ? Executors.newVirtualThreadPerTaskExecutor() : Runnable::run;
    }

    public void postSubmitted(Post post, String facebookText) {
        StringBuilder body = new StringBuilder()
            .append(post.getAuthor().getDisplayName()).append(" a envoyé une publication pour validation.\n\n")
            .append("Titre : ").append(post.getTitle()).append('\n');
        if (post.getScheduledAt() != null) {
            body.append("Date de publication souhaitée : ").append(dates.fmt(post.getScheduledAt())).append('\n');
        }
        if (post.hasImages()) {
            body.append("Images : ").append(post.getImages().size()).append('\n');
        }
        body.append("\n----------\n").append(excerpt(facebookText)).append("\n----------\n\n")
            .append("Relire et décider : ").append(props.link("/posts/" + post.getId())).append('\n');
        send("À valider : « " + post.getTitle() + " »", body.toString());
    }

    public void scheduledPublicationFailed(Post post) {
        String body = "La publication programmée pour le " + dates.fmt(post.getScheduledAt())
            + " n'a pas été publiée sur Facebook.\n\n"
            + "Titre : " + post.getTitle() + "\n"
            + "Auteur : " + post.getAuthor().getDisplayName() + "\n"
            + "Raison : " + post.getPublishError() + "\n\n"
            + "Publier maintenant ou reprogrammer : " + props.link("/posts/" + post.getId()) + "\n";
        send("Échec de publication programmée : « " + post.getTitle() + " »", body);
    }

    private void send(String subject, String text) {
        List<AppUser> admins = users.findByRoleAndEnabledTrueAndEmailIsNotNull(Role.ADMIN);
        if (admins.isEmpty()) {
            log.info("Notification not sent (no administrator with an email address): {}", subject);
            return;
        }
        String fullSubject = "[Estafette] " + subject;
        String signature = "\n-- \nEstafette · " + organization.name() + "\n"
            + "Vous recevez cet e-mail car vous êtes administrateur. Pour ne plus le recevoir, "
            + "effacez votre adresse dans « Utilisateurs ».\n";
        List<SimpleMailMessage> messages = admins.stream().map(admin -> {
            SimpleMailMessage m = new SimpleMailMessage();
            m.setTo(admin.getEmail());
            m.setSubject(fullSubject);
            m.setText("Bonjour " + admin.getDisplayName() + ",\n\n" + text + signature);
            return m;
        }).toList();

        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null) {
            messages.forEach(m -> log.info("[EMAIL, SMTP not configured] To: {}\nSubject: {}\n{}",
                String.join(", ", m.getTo()), m.getSubject(), m.getText()));
            return;
        }
        String from = from(sender);
        messages.forEach(m -> m.setFrom(from));
        executor.execute(() -> messages.forEach(m -> {
            try {
                sender.send(m);
                log.info("Email sent to {}: {}", String.join(", ", m.getTo()), m.getSubject());
            } catch (MailException e) {
                log.warn("Failed to send email to {}: {}", String.join(", ", m.getTo()), e.getMessage());
            }
        }));
    }

    private String from(JavaMailSender sender) {
        if (props.from() != null && !props.from().isBlank()) {
            return props.from();
        }
        if (sender instanceof JavaMailSenderImpl impl && impl.getUsername() != null && impl.getUsername().contains("@")) {
            return impl.getUsername();
        }
        return "estafette@localhost";
    }

    private static String excerpt(String text) {
        if (text == null || text.isBlank()) {
            return "(pas de texte)";
        }
        if (text.length() <= EXCERPT) {
            return text;
        }
        int end = Character.isHighSurrogate(text.charAt(EXCERPT - 1)) ? EXCERPT - 1 : EXCERPT; // Unicode bold = 2 chars
        return text.substring(0, end) + "…";
    }
}
