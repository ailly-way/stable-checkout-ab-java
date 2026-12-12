package example.checkout;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.Executors;

public final class CheckoutService {
    private final CheckoutExperiment experiment;

    CheckoutService(CheckoutExperiment experiment) { this.experiment = experiment; }

    public static void main(String[] args) throws IOException {
        ServiceConfig config = ServiceConfig.fromEnvironment();
        String experimentKey = System.getenv("CHECKOUT_EXPERIMENT_KEY");
        if (experimentKey == null || experimentKey.isBlank()) {
            throw new IllegalStateException("CHECKOUT_EXPERIMENT_KEY must name an existing flag");
        }
        CheckoutService service = new CheckoutService(new CheckoutExperiment(new InfraiClient(config), experimentKey));
        HttpServer server = HttpServer.create(new InetSocketAddress(config.port()), 0);
        server.createContext("/checkout", service::checkout);
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
        System.out.println("checkout service listening on http://localhost:" + config.port());
    }

    private void checkout(HttpExchange exchange) throws IOException {
        if (!"POST".equals(exchange.getRequestMethod())) {
            send(exchange, 405, "{\"error\":\"method_not_allowed\"}");
            return;
        }
        try {
            Map<String, Object> input = object(Json.parse(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            CheckoutExperiment.CheckoutRequest request = new CheckoutExperiment.CheckoutRequest(
                    required(input, "orderId"), required(input, "userId"), number(input, "amountMinor"), required(input, "currency"));
            CheckoutExperiment.OrderUpdate update = experiment.checkout(request);
            String body = "{" +
                    "\"orderId\":" + Json.quote(update.orderId()) + "," +
                    "\"userId\":" + Json.quote(update.userId()) + "," +
                    "\"variant\":" + Json.quote(update.variant().name().toLowerCase()) + "," +
                    "\"fulfillment\":" + Json.quote(update.fulfillment().name().toLowerCase()) + "," +
                    "\"receiptReference\":" + Json.quote(update.receiptReference()) + "," +
                    "\"customerMessage\":" + Json.quote(update.customerMessage()) + "}";
            send(exchange, 200, body);
        } catch (InfraiClient.InfraiException e) {
            int status = e.status() >= 400 && e.status() < 500 ? e.status() : 502;
            send(exchange, status, "{\"error\":" + Json.quote(e.code()) + "}");
        } catch (IllegalArgumentException e) {
            send(exchange, 400, "{\"error\":" + Json.quote(e.getMessage()) + "}");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            send(exchange, 503, "{\"error\":\"request_interrupted\"}");
        } catch (Exception e) {
            send(exchange, 502, "{\"error\":\"dependency_error\"}");
        }
    }

    private static String required(Map<String, Object> input, String field) {
        Object value = input.get(field);
        if (!(value instanceof String text) || text.isBlank()) throw new IllegalArgumentException(field + " is required");
        return text;
    }

    private static long number(Map<String, Object> input, String field) {
        Object value = input.get(field);
        if (!(value instanceof Number number)) throw new IllegalArgumentException(field + " must be a number");
        return number.longValue();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Object value) {
        if (!(value instanceof Map<?, ?>)) throw new IllegalArgumentException("request body must be an object");
        return (Map<String, Object>) value;
    }

    private static void send(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
