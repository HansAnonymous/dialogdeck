package me.lmnts.dialogdeck.sync;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Talks to a DialogDeck relay. The relay only stores ciphertext; see
 * docs/ARCHITECTURE.md for the protocol. Any relay implementing the same
 * endpoints works, including the self-hosted Cloudflare Worker in relay/.
 */
public final class RelayClient {
    private final String baseUrl;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final Gson gson = new Gson();

    public RelayClient(String baseUrl) {
        this.baseUrl = baseUrl.replaceAll("/+$", "");
    }

    public record SessionState(String snapshot, String result, long expiresAt) {
    }

    public static final class RelayException extends IOException {
        private final int status;

        public RelayException(int status, String message) {
            super(message);
            this.status = status;
        }

        public int status() {
            return status;
        }
    }

    public void createSession(String id, String snapshotCiphertext, int ttlMinutes) throws IOException {
        JsonObject body = new JsonObject();
        body.addProperty("id", id);
        body.addProperty("snapshot", snapshotCiphertext);
        body.addProperty("ttlMinutes", ttlMinutes);
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/session"))
                .timeout(Duration.ofSeconds(15))
                .header("content-type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(body)))
                .build();
        send(request);
    }

    /** Returns null when the session is gone or expired. */
    public SessionState fetchSession(String id) throws IOException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/session/" + id))
                .timeout(Duration.ofSeconds(15))
                .GET()
                .build();
        try {
            String response = send(request);
            JsonObject json = gson.fromJson(response, JsonObject.class);
            String result = json.has("result") && !json.get("result").isJsonNull()
                    ? json.get("result").getAsString() : null;
            return new SessionState(
                    json.get("snapshot").getAsString(),
                    result,
                    json.get("expiresAt").getAsLong());
        } catch (RelayException e) {
            if (e.status() == 404 || e.status() == 410) {
                return null;
            }
            throw e;
        }
    }

    public void deleteSession(String id) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/session/" + id))
                    .timeout(Duration.ofSeconds(10))
                    .DELETE()
                    .build();
            http.send(request, HttpResponse.BodyHandlers.discarding());
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            // Best effort: the relay TTL cleans up regardless.
        }
    }

    private String send(HttpRequest request) throws IOException {
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("relay request interrupted", e);
        }
        if (response.statusCode() >= 400) {
            throw new RelayException(response.statusCode(),
                    "relay returned " + response.statusCode() + ": " + response.body());
        }
        return response.body();
    }
}
