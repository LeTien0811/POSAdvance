package com.posadvance.platform.media.internal.adapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.media.internal.config.MediaProperties;
import com.posadvance.platform.media.internal.port.MediaStorageException;
import com.posadvance.platform.media.internal.port.MediaStoragePort.MediaUploadCommand;
import com.sun.net.httpserver.HttpServer;

/**
 * Media Đợt 2 Commit 1b: adapter Signed REST offline với HTTP server
 * cục bộ. Assert tham số strip EXIF fl_force_strip được gửi, KHÔNG có
 * f_auto khi upload (Owner chốt), public_id/overwrite đúng, chữ ký
 * SHA-256 khớp chuỗi tham số sắp xếp. Chưa chạy phía Muse (NOT_RUN).
 */
class CloudinarySignedRestAdapterTest {

    private HttpServer server;
    private final AtomicReference<String> capturedBody = new AtomicReference<>();
    private volatile int responseStatus = 200;
    private volatile String responseBody = "{}";

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/upload", exchange -> {
            capturedBody.set(new String(exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.ISO_8859_1));
            byte[] body = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(responseStatus, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private CloudinarySignedRestAdapter adapter() {
        var props = new MediaProperties();
        props.setProvider("cloudinary");
        props.setCloudName("demo");
        props.setApiKey("test-key");
        props.setApiSecret("test-secret");
        props.setConnectTimeout(Duration.ofSeconds(5));
        props.setReadTimeout(Duration.ofSeconds(15));
        URI uri = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/upload");
        return new CloudinarySignedRestAdapter(props, new ObjectMapper(),
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build(), uri);
    }

    private String field(String body, String name) {
        String marker = "name=\"" + name + "\"\r\n\r\n";
        int start = body.indexOf(marker);
        assertTrue(start >= 0, "thiếu field " + name);
        int valueStart = start + marker.length();
        int end = body.indexOf("\r\n", valueStart);
        return body.substring(valueStart, end);
    }

    @Test
    void signedUploadStripsExifWithoutFAuto() throws Exception {
        responseBody = """
                {"public_id":"posadvance/system/products/abc",
                 "secure_url":"https://res.cloudinary.com/demo/image/upload/v1/posadvance/system/products/abc.jpg",
                 "format":"jpg","bytes":123,"width":600,"height":800}
                """;
        var result = adapter().uploadImage(new MediaUploadCommand(
                "posadvance/system/products/abc", new byte[] { 1, 2, 3 },
                "image/jpeg", false, "corr-1"));
        assertEquals("posadvance/system/products/abc", result.publicId());
        assertEquals(600, result.width());

        String body = capturedBody.get();
        assertEquals("fl_force_strip", field(body, "transformation"));
        assertFalse(body.contains("f_auto"), "upload không được bật f_auto");
        assertEquals("posadvance/system/products/abc", field(body, "public_id"));
        assertEquals("false", field(body, "overwrite"));
        assertEquals("false", field(body, "unique_filename"));
        assertEquals("false", field(body, "use_filename"));
        assertFalse(body.contains("name=\"folder\""));

        // Chữ ký SHA-256 trên tham số sắp xếp append secret.
        Map<String, String> params = new TreeMap<>();
        for (String name : new String[] { "overwrite", "public_id", "timestamp",
                "transformation", "unique_filename", "use_filename" }) {
            params.put(name, field(body, name));
        }
        StringBuilder toSign = new StringBuilder();
        params.forEach((k, v) -> {
            if (!toSign.isEmpty()) {
                toSign.append('&');
            }
            toSign.append(k).append('=').append(v);
        });
        toSign.append("test-secret");
        String expected = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(toSign.toString().getBytes(StandardCharsets.UTF_8)));
        assertEquals(expected, field(body, "signature"));
    }

    @Test
    void overwriteTrueOnReclaim() {
        responseBody = """
                {"public_id":"posadvance/merchants/m1/products/abc",
                 "secure_url":"https://res.cloudinary.com/demo/image/upload/v2/posadvance/merchants/m1/products/abc.png",
                 "format":"png","bytes":10,"width":10,"height":10}
                """;
        adapter().uploadImage(new MediaUploadCommand(
                "posadvance/merchants/m1/products/abc", new byte[] { 1 },
                "image/png", true, "corr-2"));
        assertEquals("true", field(capturedBody.get(), "overwrite"));
    }

    @Test
    void providerErrorsClassified() {
        responseStatus = 401;
        var auth = assertThrows(MediaStorageException.class, () -> adapter().uploadImage(
                new MediaUploadCommand("posadvance/system/products/x",
                        new byte[] { 1 }, "image/jpeg", false, "corr-3")));
        assertEquals("PROVIDER_AUTH", auth.failureCode());
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, auth.httpStatus());

        responseStatus = 400;
        var rejected = assertThrows(MediaStorageException.class,
                () -> adapter().uploadImage(new MediaUploadCommand(
                        "posadvance/system/products/x", new byte[] { 1 },
                        "image/jpeg", false, "corr-4")));
        assertEquals("PROVIDER_REJECTED", rejected.failureCode());
        assertEquals(HttpStatus.BAD_GATEWAY, rejected.httpStatus());

        responseStatus = 500;
        var unavailable = assertThrows(MediaStorageException.class,
                () -> adapter().uploadImage(new MediaUploadCommand(
                        "posadvance/system/products/x", new byte[] { 1 },
                        "image/jpeg", false, "corr-5")));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, unavailable.httpStatus());
    }
}
