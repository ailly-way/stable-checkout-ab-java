package example.checkout;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

public final class InfraiClient {
    private final HttpClient http;
    private final URI baseUrl;
    private final String apiKey;
    private final Duration timeout;

    public InfraiClient(ServiceConfig config) {
        this(HttpClient.newHttpClient(), config);
    }

    InfraiClient(HttpClient http, ServiceConfig config) {
        this.http = http;
        this.baseUrl = config.infraiBaseUrl();
        this.apiKey = config.infraiApiKey();
        this.timeout = config.requestTimeout();
    }

    public Map<String, Object> flagValue(String key) throws IOException, InterruptedException {
        return get("/v1/flags/get_value/" + segment(key)); // infrai.flags.get_value
    }

    public Map<String, Object> user(String userId) throws IOException, InterruptedException {
        return get("/v1/auth/user/get/" + segment(userId)); // infrai.auth.user.get
    }

    private Map<String, Object> get(String path) throws IOException, InterruptedException {
        int attempt = 0;
        while (true) {
            HttpRequest request = HttpRequest.newBuilder(baseUrl.resolve(path))
                    .timeout(timeout)
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Accept", "application/json")
                    .method("GET", HttpRequest.BodyPublishers.noBody())
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            Map<String, Object> envelope = object(Json.parse(response.body()));

            if (response.statusCode() == 429 && attempt < 4) {
                Thread.sleep(retryDelay(response, attempt++));
                continue;
            }
            if (!Boolean.TRUE.equals(envelope.get("ok"))) {
                Map<String, Object> error = object(envelope.get("error"));
                throw new InfraiException(String.valueOf(error.get("code")), error, response.statusCode());
            }
            if (response.statusCode() >= 500) {
                throw new IOException("Infrai transport response " + response.statusCode());
            }
            return object(envelope.get("data"));
        }
    }

    private static long retryDelay(HttpResponse<?> response, int attempt) {
        return response.headers().firstValue("Retry-After")
                .map(value -> parseRetryAfter(value, attempt))
                .orElse(250L * (1L << attempt));
    }

    private static long parseRetryAfter(String value, int attempt) {
        try { return Math.max(1L, Long.parseLong(value)) * 1000L; }
        catch (NumberFormatException ignored) { return 250L * (1L << attempt); }
    }

    private static String segment(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Object value) {
        if (!(value instanceof Map<?, ?>)) throw new IllegalArgumentException("Expected JSON object");
        return (Map<String, Object>) value;
    }

    public static final class InfraiException extends RuntimeException {
        private final String code;
        private final Map<String, Object> detail;
        private final int status;

        InfraiException(String code, Map<String, Object> detail, int status) {
            super(code);
            this.code = code;
            this.detail = Map.copyOf(detail);
            this.status = status;
        }

        public String code() { return code; }
        public Map<String, Object> detail() { return detail; }
        public int status() { return status; }
    }
}

