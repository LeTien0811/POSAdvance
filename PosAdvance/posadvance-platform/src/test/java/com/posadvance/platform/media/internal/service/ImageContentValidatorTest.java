package com.posadvance.platform.media.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.media.api.CatalogImageUrlValidator;
import com.posadvance.platform.media.internal.config.MediaProperties;

/**
 * Media Đợt 2 Commit 1b: magic bytes/header pixel + validator URL cũ.
 * Chưa chạy phía Muse (NOT_RUN).
 */
class ImageContentValidatorTest {

    private final ImageContentValidator validator =
            new ImageContentValidator(new MediaProperties());

    static byte[] png(int width, int height) {
        byte[] b = new byte[33];
        byte[] sig = { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A };
        System.arraycopy(sig, 0, b, 0, 8);
        b[11] = 13;
        System.arraycopy("IHDR".getBytes(StandardCharsets.US_ASCII), 0, b, 12, 4);
        putBe32(b, 16, width);
        putBe32(b, 20, height);
        return b;
    }

    static byte[] jpeg(int width, int height) {
        // SOI + APP0 + SOF0(height,width).
        return new byte[] {
                (byte) 0xFF, (byte) 0xD8,
                (byte) 0xFF, (byte) 0xE0, 0x00, 0x04, 0x00, 0x00,
                (byte) 0xFF, (byte) 0xC0, 0x00, 0x0B, 0x08,
                (byte) (height >> 8), (byte) height,
                (byte) (width >> 8), (byte) width,
                0x01, 0x01, 0x11, 0x00 };
    }

    static byte[] webpVp8x(int width, int height, boolean animated) {
        byte[] b = new byte[30];
        System.arraycopy("RIFF".getBytes(StandardCharsets.US_ASCII), 0, b, 0, 4);
        System.arraycopy("WEBP".getBytes(StandardCharsets.US_ASCII), 0, b, 8, 4);
        System.arraycopy("VP8X".getBytes(StandardCharsets.US_ASCII), 0, b, 12, 4);
        b[20] = (byte) (animated ? 0x02 : 0x00);
        putLe24(b, 24, width - 1);
        putLe24(b, 27, height - 1);
        return b;
    }

    private static void putBe32(byte[] b, int off, int value) {
        b[off] = (byte) (value >> 24);
        b[off + 1] = (byte) (value >> 16);
        b[off + 2] = (byte) (value >> 8);
        b[off + 3] = (byte) value;
    }

    private static void putLe24(byte[] b, int off, int value) {
        b[off] = (byte) value;
        b[off + 1] = (byte) (value >> 8);
        b[off + 2] = (byte) (value >> 16);
    }

    @Test
    void parsesPngJpegWebpHeaders() {
        assertEquals("image/png", validator.validate(png(800, 600)).mimeType());
        var jpg = validator.validate(jpeg(600, 800));
        assertEquals(600, jpg.width());
        assertEquals(800, jpg.height());
        var webp = validator.validate(webpVp8x(1024, 768, false));
        assertEquals("image/webp", webp.mimeType());
        assertEquals(1024, webp.width());
    }

    @Test
    void rejectsSvgHtmlGifExecutableDisguised() {
        for (String payload : new String[] {
                "<svg xmlns='http://www.w3.org/2000/svg'></svg>",
                "<html><body>x</body></html>",
                "GIF89a......",
                "MZ...." }) {
            var ex = assertThrows(BusinessException.class,
                    () -> validator.validate(payload.getBytes(StandardCharsets.UTF_8)));
            assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        }
    }

    @Test
    void rejectsEmptyAnimatedWebpAndTruncatedHeader() {
        assertThrows(BusinessException.class, () -> validator.validate(new byte[0]));
        assertThrows(BusinessException.class,
                () -> validator.validate(webpVp8x(100, 100, true)));
        byte[] truncated = new byte[10];
        System.arraycopy(png(10, 10), 0, truncated, 0, 10);
        assertThrows(BusinessException.class, () -> validator.validate(truncated));
    }

    @Test
    void dimensionAndPixelLimits() {
        // 4096x4096 đúng trần mỗi chiều và đúng 16.777.216 pixel: qua.
        validator.validate(png(4096, 4096));
        assertThrows(BusinessException.class, () -> validator.validate(png(4097, 10)));
        assertThrows(BusinessException.class, () -> validator.validate(png(4096, 4097)));
        assertThrows(BusinessException.class, () -> validator.validate(png(0, 10)));
    }

    @Test
    void oversizeFileIs413() {
        var props = new MediaProperties();
        props.setMaxFileBytes(10);
        var small = new ImageContentValidator(props);
        var ex = assertThrows(BusinessException.class,
                () -> small.validate(png(10, 10)));
        assertEquals(HttpStatus.PAYLOAD_TOO_LARGE, ex.getStatus());
    }

    @Test
    void catalogImageUrlValidatorRules() {
        var urlValidator = new CatalogImageUrlValidator();
        assertEquals(null, urlValidator.validate(null));
        assertEquals(null, urlValidator.validate("  "));
        assertEquals("https://example.com/a.jpg",
                urlValidator.validate("https://example.com/a.jpg"));
        for (String bad : new String[] {
                "javascript:alert(1)", "data:image/png;base64,xx",
                "http://example.com/a.jpg",
                "https://user:pass@example.com/a.jpg",
                "https://example.com/" + "a".repeat(1024) }) {
            assertThrows(BusinessException.class, () -> urlValidator.validate(bad));
        }
    }
}
