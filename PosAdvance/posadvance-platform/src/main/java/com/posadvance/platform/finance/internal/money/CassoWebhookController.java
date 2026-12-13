package com.posadvance.platform.finance.internal.money;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.common.exception.BusinessException;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** Tiếp nhận Casso Webhook V2, ràng buộc một tích hợp với tài khoản đã cấu hình. */
@RestController
public class CassoWebhookController {
    public static final String PATH = "/api/v1/finance/webhooks/casso";
    private static final Pattern SIGNATURE = Pattern.compile("t=([0-9]{13}),v1=([0-9a-f]{128})");
    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private final CassoWebhookService webhook;
    private final String key;
    private final String merchant;
    private final String account;

    public CassoWebhookController(CassoWebhookService webhook,
            @Value("${posadvance.casso.webhook-key:}") String key,
            @Value("${posadvance.casso.merchant-id:}") String merchant,
            @Value("${posadvance.casso.account-ref:}") String account) {
        this.webhook = webhook;
        this.key = key;
        this.merchant = merchant;
        this.account = account;
    }

    @PostMapping(path = PATH, consumes = "application/json")
    public Map<String, Boolean> accept(
            @RequestHeader(value = "X-Casso-Signature", required = false) String signature,
            @RequestBody byte[] payload) {
        if (key.isBlank() || merchant.isBlank() || account.isBlank()) {
            throw new BusinessException("CASSO_WEBHOOK_UNCONFIGURED", HttpStatus.SERVICE_UNAVAILABLE);
        }
        if (payload.length > 65536 || signature == null) {
            throw invalid();
        }

        Map<String, Object> envelope;
        try {
            var input = MAPPER.readValue(payload, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
            if (input == null || !validSignature(input, signature, key, Instant.now())) {
                throw invalid();
            }
            envelope = input;
        } catch (IOException | GeneralSecurityException ex) {
            throw invalid();
        }
        if (!(envelope.get("data") instanceof Map<?, ?> transaction)
                || !Integer.valueOf(0).equals(envelope.get("error"))
                || !account.equals(transaction.get("accountNumber"))
                || !(transaction.get("id") instanceof Number id)
                || !id.toString().matches("[1-9][0-9]{0,18}")
                || !(transaction.get("amount") instanceof Number amount)) {
            throw invalid();
        }
        String reference = transaction.get("reference") instanceof String value ? value : null;
        // Webhook ghi bằng chứng ngân hàng. Việc gắn Order/Obligation cần nguồn đối soát riêng.
        webhook.handle(new CassoWebhookService.CassoTransaction(
                merchant, account, id.toString(), new BigDecimal(amount.toString()), "VND", reference, "SUCCESS"),
                null);
        return Map.of("success", true);
    }

    static boolean validSignature(Map<?, ?> payload, String header, String key, Instant now)
            throws IOException, GeneralSecurityException {
        var parsed = SIGNATURE.matcher(header);
        if (!parsed.matches()) {
            return false;
        }
        long timestamp = Long.parseLong(parsed.group(1));
        // Cho phép replay giao vận trong cửa sổ thử lại của Casso. Khóa giao dịch chống ghi lặp.
        if (timestamp < now.minusSeconds(86400).toEpochMilli()
                || timestamp > now.plusSeconds(300).toEpochMilli()) {
            return false;
        }
        String canonical = parsed.group(1) + "." + MAPPER.writeValueAsString(sorted(payload));
        Mac mac = Mac.getInstance("HmacSHA512");
        mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
        return MessageDigest.isEqual(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)),
                HexFormat.of().parseHex(parsed.group(2)));
    }

    private static Map<String, Object> sorted(Map<?, ?> values) {
        Map<String, Object> sorted = new TreeMap<>();
        values.forEach((field, value) -> sorted.put((String) field, value instanceof Map<?, ?> nested ? sorted(nested) : value));
        return sorted;
    }

    private static BusinessException invalid() {
        return new BusinessException("CASSO_WEBHOOK_REJECTED", HttpStatus.BAD_REQUEST);
    }
}
