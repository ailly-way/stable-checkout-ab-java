package example.checkout;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

public final class CheckoutExperimentTest {
    public static void main(String[] args) throws Exception {
        String user = "customer-4821";
        String experiment = "checkout-fulfillment-v1";
        CheckoutExperiment.Variant first = CheckoutExperiment.assign(user, experiment, "50");
        CheckoutExperiment.Variant repeated = CheckoutExperiment.assign(user, experiment, "50");
        if (first != repeated) throw new AssertionError("assignment changed for the same user and experiment");
        if (CheckoutExperiment.assign(user, experiment, "0") != CheckoutExperiment.Variant.CONTROL)
            throw new AssertionError("zero allocation must select control");
        if (CheckoutExperiment.assign(user, experiment, "100") != CheckoutExperiment.Variant.EXPRESS)
            throw new AssertionError("full allocation must select express");
        verifyResponseAllocation(user);
        System.out.println("stable assignment: " + first.name().toLowerCase()
                + " evidence=" + CheckoutExperiment.assignmentEvidence(user, experiment));
    }

    private static void verifyResponseAllocation(String user) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String data = path.startsWith("/v1/flags/get_value/")
                    ? "{\"value\":\"" + path.substring(path.lastIndexOf('/') + 1) + "\"}"
                    : "{}";
            byte[] body = ("{\"ok\":true,\"data\":" + data + "}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            InfraiClient client = new InfraiClient(new ServiceConfig(
                    URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
                    "local-test", 0, Duration.ofSeconds(5)));
            for (String allocation : new String[]{"0", "100"}) {
                CheckoutExperiment.OrderUpdate update = new CheckoutExperiment(client, allocation).checkout(
                        new CheckoutExperiment.CheckoutRequest("local-order", user, 100, "USD"));
                CheckoutExperiment.Variant expected = allocation.equals("0")
                        ? CheckoutExperiment.Variant.CONTROL : CheckoutExperiment.Variant.EXPRESS;
                if (update.variant() != expected)
                    throw new AssertionError("checkout ignored response value=" + allocation);
            }
        } finally {
            server.stop(0);
        }
    }
}

