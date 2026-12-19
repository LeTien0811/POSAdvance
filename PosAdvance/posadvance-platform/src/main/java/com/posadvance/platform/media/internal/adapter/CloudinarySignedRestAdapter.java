package com.posadvance.platform.media.internal.adapter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.media.internal.config.MediaProperties;
import com.posadvance.platform.media.internal.port.MediaStorageException;
import com.posadvance.platform.media.internal.port.MediaStoragePort;

import lombok.extern.slf4j.Slf4j;

/**
 * Cloudinary Signed REST adapter (không SDK, không sửa pom.xml).
 *
 * Contract đã xác minh theo tài liệu chính thức Cloudinary
 * (authentication_signatures, transformation_reference,
 * folder_modes): POST multipart tới
 * https://api.cloudinary.com/v1_1/{cloud_name}/image/upload, chữ ký
 * SHA-256 trên mọi tham số trừ file/cloud_name/resource_type/api_key
 * sắp xếp theo tên, nối name=value bằng &amp; rồi append api_secret.
 * public_id chứa sẵn đường thư mục miền nên không gửi thêm folder
 * (tránh nhân đôi thư mục ở cả fixed lẫn dynamic folder mode);
 * public_id trả về phải khớp TX1, service đối chiếu ở TX2.
 *
 * Strip EXIF/GPS: incoming transformation fl_force_strip xóa
 * Exif/IPTC/XMP khi upload. KHÔNG bật f_auto ở bước upload (Owner
 * chốt): Cloudinary giữ nguyên định dạng gốc khớp kiểm tra format
 * TX2; f_auto chỉ dùng ở thumbnail helper lúc hiển thị. Ảnh dọc
 * điện thoại được Cloudinary tự xoay theo EXIF Orientation mặc định
 * nên width/height có thể đảo chiều so với header SOF, TX2 chấp
 * nhận cả hai chiều.
 *
 * Không log credential, chữ ký hay body chứa secret.
 */
@Component
@ConditionalOnProperty(name = "app.media.provider", havingValue = "cloudinary")
@Slf4j
public class CloudinarySignedRestAdapter implements MediaStoragePort {

    /** Incoming transformation strip EXIF/GPS; cố ý không có f_auto. */
    static final String INCOMING_TRANSFORMATION = "fl_force_strip";

    private final MediaProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final URI uploadUriOverride;

    public CloudinarySignedRestAdapter(MediaProperties properties, ObjectMapper objectMapper) {
        this(properties, objectMapper, HttpClient.newBuilder()
                .connectTimeout(properties.getConnectTimeout()).build(), null);
    }

    /** Constructor cho unit test offline với HTTP server cục bộ. */
    CloudinarySignedRestAdapter(MediaProperties properties, ObjectMapper objectMapper,
            HttpClient httpClient, URI uploadUriOverride) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
        this.uploadUriOverride = uploadUriOverride;
    }

    @Override
    public StoredMediaResult uploadImage(MediaUploadCommand command) {
        String cloudName = properties.getCloudName() == null
                ? "" : properties.getCloudName().trim();
        if (!cloudName.matches("[A-Za-z0-9_-]+")) {
            throw new MediaStorageException("PROVIDER_NOT_CONFIGURED",
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Dịch vụ lưu trữ ảnh chưa được cấu hình đúng");
        }
        Map<String, String> params = new TreeMap<>();
        params.put("overwrite", Boolean.toString(command.overwrite()));
        params.put("public_id", command.publicId());
        params.put("timestamp", Long.toString(Instant.now().getEpochSecond()));
        params.put("transformation", INCOMING_TRANSFORMATION);
        params.put("unique_filename", "false");
        params.put("use_filename", "false");
        String signature = sign(params, properties.getApiSecret());

        String boundary = "----PosAdvanceMedia" + UUID.randomUUID().toString().replace("-", "");
        byte[] body = multipartBody(boundary, params, signature, command);
        URI uri = uploadUriOverride != null ? uploadUriOverride
                : URI.create("https://api.cloudinary.com/v1_1/" + cloudName + "/image/upload");
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(properties.getReadTimeout())
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        HttpResponse<String> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (HttpConnectTimeoutException ex) {
            throw new MediaStorageException("PROVIDER_UNAVAILABLE",
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Không kết nối được dịch vụ lưu trữ ảnh, vui lòng thử lại", ex);
        } catch (HttpTimeoutException ex) {
            // Mơ hồ: request có thể đã tới provider; file truy vết theo
            // public_id của dòng FAILED, retry sinh public_id mới.
            throw new MediaStorageException("PROVIDER_TIMEOUT_AMBIGUOUS",
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Dịch vụ lưu trữ ảnh phản hồi quá lâu, vui lòng thử lại", ex);
        } catch (IOException ex) {
            throw new MediaStorageException("PROVIDER_UNAVAILABLE",
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Không kết nối được dịch vụ lưu trữ ảnh, vui lòng thử lại", ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new MediaStorageException("PROVIDER_UNAVAILABLE",
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Upload ảnh bị gián đoạn, vui lòng thử lại", ex);
        }
        return parseResponse(response, command);
    }

    private StoredMediaResult parseResponse(HttpResponse<String> response,
            MediaUploadCommand command) {
        int status = response.statusCode();
        if (status == 401 || status == 403) {
            log.warn("media provider auth rejected correlationId={} publicId={} status={}",
                    command.correlationId(), command.publicId(), status);
            throw new MediaStorageException("PROVIDER_AUTH",
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Dịch vụ lưu trữ ảnh chưa được cấu hình đúng");
        }
        if (status >= 500) {
            log.warn("media provider unavailable correlationId={} publicId={} status={}",
                    command.correlationId(), command.publicId(), status);
            throw new MediaStorageException("PROVIDER_UNAVAILABLE",
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Dịch vụ lưu trữ ảnh tạm thời không khả dụng, vui lòng thử lại");
        }
        if (status < 200 || status >= 300) {
            log.warn("media provider rejected correlationId={} publicId={} status={}",
                    command.correlationId(), command.publicId(), status);
            throw new MediaStorageException("PROVIDER_REJECTED",
                    HttpStatus.BAD_GATEWAY,
                    "Dịch vụ lưu trữ ảnh từ chối file ảnh");
        }
        try {
            JsonNode json = objectMapper.readTree(response.body());
            return new StoredMediaResult(
                    text(json, "public_id"),
                    text(json, "secure_url"),
                    text(json, "format"),
                    json.path("bytes").asLong(0),
                    json.path("width").asInt(0),
                    json.path("height").asInt(0));
        } catch (IOException ex) {
            throw new MediaStorageException("PROVIDER_RESPONSE_MISMATCH",
                    HttpStatus.BAD_GATEWAY,
                    "Dịch vụ lưu trữ ảnh trả dữ liệu không hợp lệ", ex);
        }
    }

    private String text(JsonNode json, String field) {
        JsonNode node = json.path(field);
        return node.isMissingNode() || node.isNull() ? null : node.asText();
    }

    /** SHA-256 hex của chuỗi tham số đã sắp xếp append api_secret. */
    static String sign(Map<String, String> params, String apiSecret) {
        StringBuilder toSign = new StringBuilder();
        new TreeMap<>(params).forEach((name, value) -> {
            if (!toSign.isEmpty()) {
                toSign.append('&');
            }
            toSign.append(name).append('=').append(value);
        });
        toSign.append(apiSecret == null ? "" : apiSecret);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(toSign.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 không khả dụng", ex);
        }
    }

    private byte[] multipartBody(String boundary, Map<String, String> params,
            String signature, MediaUploadCommand command) {
        try {
            var out = new ByteArrayOutputStream();
            for (Map.Entry<String, String> entry : params.entrySet()) {
                writeField(out, boundary, entry.getKey(), entry.getValue());
            }
            writeField(out, boundary, "api_key", properties.getApiKey());
            writeField(out, boundary, "signature", signature);
            String extension = switch (command.mimeType()) {
                case "image/png" -> "png";
                case "image/webp" -> "webp";
                default -> "jpg";
            };
            out.write(("--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"file\"; filename=\"upload."
                    + extension + "\"\r\n"
                    + "Content-Type: " + command.mimeType() + "\r\n\r\n")
                    .getBytes(StandardCharsets.UTF_8));
            out.write(command.content());
            out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
            return out.toByteArray();
        } catch (IOException ex) {
            throw new MediaStorageException("PROVIDER_UNAVAILABLE",
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Không chuẩn bị được dữ liệu upload ảnh", ex);
        }
    }

    private void writeField(ByteArrayOutputStream out, String boundary,
            String name, String value) throws IOException {
        out.write(("--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n"
                + (value == null ? "" : value) + "\r\n").getBytes(StandardCharsets.UTF_8));
    }
}
