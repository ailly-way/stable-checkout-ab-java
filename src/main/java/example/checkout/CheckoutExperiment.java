package example.checkout;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;

public final class CheckoutExperiment {
    public enum Variant { CONTROL, EXPRESS }
    public enum Fulfillment { STANDARD, PRIORITY }

    public record CheckoutRequest(String orderId, String userId, long amountMinor, String currency) {
        public CheckoutRequest {
            if (orderId == null || orderId.isBlank()) throw new IllegalArgumentException("orderId is required");
            if (userId == null || userId.isBlank()) throw new IllegalArgumentException("userId is required");
            if (amountMinor <= 0) throw new IllegalArgumentException("amountMinor must be positive");
            if (currency == null || currency.length() != 3) throw new IllegalArgumentException("currency must be ISO-4217");
        }
    }

    public record OrderUpdate(String orderId, String userId, Variant variant, Fulfillment fulfillment,
                              String receiptReference, String customerMessage) {}

    private final InfraiClient infrai;
    private final String experimentKey;

    public CheckoutExperiment(InfraiClient infrai, String experimentKey) {
        this.infrai = infrai;
        this.experimentKey = experimentKey;
    }

    public OrderUpdate checkout(CheckoutRequest request) throws Exception {
        Map<String, Object> flag = infrai.flagValue(experimentKey);
        infrai.user(request.userId());
        String allocation = String.valueOf(flag.get("value"));
        Variant variant = assign(request.userId(), experimentKey, allocation);
        Fulfillment fulfillment = variant == Variant.EXPRESS ? Fulfillment.PRIORITY : Fulfillment.STANDARD;
        String receipt = "receipt-" + request.orderId();
        String message = variant == Variant.EXPRESS
                ? "Order accepted; priority fulfillment selected"
                : "Order accepted; standard fulfillment selected";
        return new OrderUpdate(request.orderId(), request.userId(), variant, fulfillment, receipt, message);
    }

    static Variant assign(String userId, String experimentKey, String allocation) {
        int expressPercent;
        try { expressPercent = Integer.parseInt(allocation); }
        catch (NumberFormatException ignored) { expressPercent = 50; }
        expressPercent = Math.max(0, Math.min(100, expressPercent));
        byte[] digest = sha256(experimentKey + ":" + userId);
        int bucket = Byte.toUnsignedInt(digest[0]) * 100 / 256;
        return bucket < expressPercent ? Variant.EXPRESS : Variant.CONTROL;
    }

    private static byte[] sha256(String value) {
        try { return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    static String assignmentEvidence(String userId, String experimentKey) {
        return HexFormat.of().formatHex(sha256(experimentKey + ":" + userId)).substring(0, 8);
    }
}

