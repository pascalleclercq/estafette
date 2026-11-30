package org.estafette.facebook;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.estafette.image.ImageData;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Appels à la Graph API de Meta. Toutes les erreurs sont converties en {@link PublishException}
 * avec un message lisible, <b>sans jamais y laisser de jeton ni de clé secrète</b>.
 */
@Component
public class GraphApiClient {

    /** Une page Facebook gérée par l'utilisateur, avec son jeton de Page. */
    public record Page(String id, String name, String accessToken, List<String> tasks) implements Serializable {
        /** Faute de la tâche CREATE_CONTENT, le rôle de l'utilisateur sur la page ne permet pas de publier. */
        public boolean canPublish() {
            return tasks == null || tasks.isEmpty() || tasks.contains("CREATE_CONTENT");
        }
    }

    private final JsonMapper json;
    private final RestClient client;

    @Autowired
    public GraphApiClient(FacebookProperties props, JsonMapper json) {
        this(props, json, RestClient.builder());
    }

    /** Pour les tests : permet de brancher un faux serveur sur le builder. */
    GraphApiClient(FacebookProperties props, JsonMapper json, RestClient.Builder builder) {
        this.json = json;
        this.client = builder.baseUrl(props.graphUrl() + "/" + props.graphVersion()).build();
    }

    // --- Connexion ---

    /** Échange un jeton utilisateur court (≈ 1 h) contre un jeton utilisateur longue durée (≈ 60 jours). */
    public String exchangeForLongLivedToken(String appId, String appSecret, String shortLivedToken) {
        String body = call("Échange du jeton", () -> client.get()
            .uri(b -> b.path("/oauth/access_token")
                .queryParam("grant_type", "fb_exchange_token")
                .queryParam("client_id", appId)
                .queryParam("client_secret", appSecret)
                .queryParam("fb_exchange_token", shortLivedToken)
                .build())
            .retrieve().body(String.class));
        JsonNode token = read(body).get("access_token");
        if (token == null) {
            throw new PublishException("Échange du jeton : réponse inattendue de Facebook.");
        }
        return token.asString();
    }

    /** Connexion par le bouton Facebook : échange le code reçu au retour contre un jeton utilisateur (court). */
    public String exchangeCode(String appId, String appSecret, String redirectUri, String code) {
        String body = call("Connexion Facebook", () -> client.get()
            .uri(u -> u.path("/oauth/access_token")
                .queryParam("client_id", appId)
                .queryParam("client_secret", appSecret)
                .queryParam("redirect_uri", redirectUri)
                .queryParam("code", code)
                .build())
            .retrieve().body(String.class));
        JsonNode token = read(body).get("access_token");
        if (token == null) {
            throw new PublishException("Connexion Facebook : réponse inattendue de Facebook.");
        }
        return token.asString();
    }

    /**
     * Pages gérées par l'utilisateur. Obtenus à partir d'un jeton utilisateur longue durée,
     * les jetons de Page renvoyés <b>n'expirent pas</b>.
     */
    public List<Page> pages(String userToken) {
        String body = call("Liste des pages", () -> client.get()
            .uri(b -> b.path("/me/accounts")
                .queryParam("fields", "id,name,access_token,tasks")
                .queryParam("limit", "100")
                .queryParam("access_token", userToken)
                .build())
            .retrieve().body(String.class));
        List<Page> pages = new ArrayList<>();
        for (JsonNode p : read(body).path("data")) {
            List<String> tasks = new ArrayList<>();
            p.path("tasks").forEach(t -> tasks.add(t.asString()));
            pages.add(new Page(p.path("id").asString(), p.path("name").asString(), p.path("access_token").asString(), tasks));
        }
        return pages;
    }

    /** Vérifie qu'un jeton de Page fonctionne ; renvoie le nom de la page. */
    public String pageName(String pageId, String pageToken) {
        String body = call("Test de connexion", () -> client.get()
            .uri(b -> b.path("/{page}").queryParam("fields", "name").queryParam("access_token", pageToken).build(pageId))
            .retrieve().body(String.class));
        return read(body).path("name").asString();
    }

    // --- Publication ---

    /**
     * <ul>
     *   <li>texte seul : {@code POST /{page-id}/feed} ({@code message}) ;</li>
     *   <li>une image : {@code POST /{page-id}/photos} (fichier {@code source} + {@code caption}) ;</li>
     *   <li>plusieurs images : chaque photo est envoyée <em>sans être publiée</em>
     *       ({@code /photos}, {@code published=false}), puis une seule publication les regroupe :
     *       {@code POST /{page-id}/feed} avec {@code attached_media[i]={"media_fbid":"…"}}.</li>
     * </ul>
     *
     * @return identifiant de la publication créée
     */
    public String publish(String pageId, String pageToken, String message, List<ImageData> images) {
        String body;
        if (images.isEmpty()) {
            body = postFeed(pageId, pageToken, message, List.of());
        } else if (images.size() == 1) {
            body = call("Facebook a refusé la publication",
                () -> uploadPhoto(pageId, pageToken, images.getFirst(), message, true));
        } else {
            List<String> mediaIds = new ArrayList<>();
            for (int i = 0; i < images.size(); i++) {
                String step = "Envoi de l'image " + (i + 1) + "/" + images.size();
                ImageData image = images.get(i);
                JsonNode id = read(call(step, () -> uploadPhoto(pageId, pageToken, image, null, false))).get("id");
                if (id == null) {
                    throw new PublishException(step + " : réponse inattendue de Facebook.");
                }
                mediaIds.add(id.asString());
            }
            body = postFeed(pageId, pageToken, message, mediaIds);
        }
        return extractPostId(body);
    }

    private String postFeed(String pageId, String pageToken, String message, List<String> mediaIds) {
        return call("Facebook a refusé la publication", () -> {
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("message", message);
            for (int i = 0; i < mediaIds.size(); i++) {
                form.add("attached_media[" + i + "]", "{\"media_fbid\":\"" + mediaIds.get(i) + "\"}");
            }
            form.add("access_token", pageToken);
            return client.post().uri("/{page}/feed", pageId)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form)
                .retrieve().body(String.class);
        });
    }

    private String uploadPhoto(String pageId, String pageToken, ImageData image, String caption, boolean published) {
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("source", new ByteArrayResource(image.bytes()) {
            @Override
            public String getFilename() { // nom + type de fichier dans l'envoi multipart
                return image.name();
            }
        });
        if (caption != null) {
            form.add("caption", caption);
        }
        if (!published) {
            form.add("published", "false");
        }
        form.add("access_token", pageToken);
        return client.post().uri("/{page}/photos", pageId)
            .contentType(MediaType.MULTIPART_FORM_DATA).body(form)
            .retrieve().body(String.class);
    }

    private String extractPostId(String body) {
        try {
            JsonNode node = json.readTree(body);
            // /photos renvoie {"id": <photo>, "post_id": <publication>} ; /feed renvoie {"id": <publication>}
            JsonNode id = node.hasNonNull("post_id") ? node.get("post_id") : node.get("id");
            return id != null ? id.asString() : body;
        } catch (RuntimeException e) {
            return body; // HTTP 2xx : la publication a réussi, on ne la signale surtout pas en échec
        }
    }

    // --- Outils ---

    private interface Call {
        String run();
    }

    private String call(String what, Call call) {
        try {
            return call.run();
        } catch (RestClientResponseException e) {
            throw new PublishException(what + " : " + errorMessage(e.getResponseBodyAsString()));
        } catch (RestClientException e) {
            throw new PublishException(what + " : impossible de joindre Facebook (" + redact(e.getMessage()) + ")");
        }
    }

    private JsonNode read(String body) {
        try {
            return json.readTree(body);
        } catch (RuntimeException e) {
            throw new PublishException("Réponse illisible de Facebook.");
        }
    }

    private String errorMessage(String body) {
        try {
            JsonNode error = json.readTree(body).path("error");
            if (error.hasNonNull("message")) {
                return error.get("message").asString();
            }
        } catch (RuntimeException ignored) {
            // corps non JSON
        }
        return redact(body);
    }

    /** Les messages d'erreur réseau contiennent l'URL appelée, donc les jetons passés en paramètre. */
    static String redact(String text) {
        return text == null ? "" : text.replaceAll("(access_token|client_secret|fb_exchange_token|code)=[^&\\s\"']+", "$1=***");
    }
}
