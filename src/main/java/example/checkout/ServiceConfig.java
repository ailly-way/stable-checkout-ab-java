package example.checkout;

import java.net.URI;
import java.time.Duration;

public record ServiceConfig(URI infraiBaseUrl, String infraiApiKey, int port, Duration requestTimeout) {
    public static ServiceConfig fromEnvironment() {
        String key = required("INFRAI_API_KEY");
        String base = System.getenv().getOrDefault("INFRAI_BASE_URL", "https://api.infrai.cc");
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        return new ServiceConfig(URI.create(base), key, port, Duration.ofSeconds(20));
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " is required");
        }
        return value;
    }
}

