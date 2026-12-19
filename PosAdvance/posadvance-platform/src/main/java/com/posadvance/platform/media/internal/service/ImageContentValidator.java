package com.posadvance.platform.media.internal.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.media.internal.config.MediaProperties;

import lombok.RequiredArgsConstructor;

/**
 * Kiểm tra nội dung file trước TX1 (không giữ khóa DB): magic bytes
 * thật chỉ nhận JPEG/PNG/WebP, chặn SVG/HTML/GIF/executable kể cả
 * đổi đuôi và bất kể Content-Type/tên file client gửi; parse
 * width/height từ header nhị phân (PNG IHDR, JPEG SOF0/SOF1/SOF2,
 * WebP VP8/VP8L/VP8X), không ImageIO.read toàn bộ buffer. WebP động
 * bị chặn như GIF vì ảnh sản phẩm là ảnh tĩnh.
 */
@Component
@RequiredArgsConstructor
public class ImageContentValidator {

    private final MediaProperties properties;

    public record ParsedImage(String mimeType, int width, int height) {
    }

    public ParsedImage validate(byte[] content) {
        if (content == null || content.length == 0) {
            throw new BusinessException("File ảnh trống", HttpStatus.BAD_REQUEST,
                    "MEDIA_FILE_EMPTY");
        }
        if (content.length > properties.getMaxFileBytes()) {
            throw new BusinessException("File ảnh vượt quá dung lượng cho phép",
                    HttpStatus.PAYLOAD_TOO_LARGE, "MEDIA_FILE_TOO_LARGE");
        }
        ParsedImage parsed = parse(content);
        if (parsed.width() <= 0 || parsed.height() <= 0
                || parsed.width() > properties.getMaxWidth()
                || parsed.height() > properties.getMaxHeight()
                || (long) parsed.width() * parsed.height() > properties.getMaxPixels()) {
            throw new BusinessException(
                    "Kích thước ảnh vượt giới hạn cho phép",
                    HttpStatus.BAD_REQUEST, "MEDIA_IMAGE_DIMENSIONS_EXCEEDED");
        }
        return parsed;
    }

    private ParsedImage parse(byte[] b) {
        if (isPng(b)) {
            return parsePng(b);
        }
        if (isJpeg(b)) {
            return parseJpeg(b);
        }
        if (isWebp(b)) {
            return parseWebp(b);
        }
        throw unsupported();
    }

    private boolean isPng(byte[] b) {
        return b.length >= 8
                && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G'
                && (b[4] & 0xFF) == 0x0D && (b[5] & 0xFF) == 0x0A
                && (b[6] & 0xFF) == 0x1A && (b[7] & 0xFF) == 0x0A;
    }

    private ParsedImage parsePng(byte[] b) {
        // IHDR: length(4) + "IHDR"(4) + width(4 BE) + height(4 BE).
        if (b.length < 24 || b[12] != 'I' || b[13] != 'H' || b[14] != 'D' || b[15] != 'R') {
            throw invalidHeader();
        }
        return new ParsedImage("image/png", be32(b, 16), be32(b, 20));
    }

    private boolean isJpeg(byte[] b) {
        return b.length >= 3
                && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF;
    }

    private ParsedImage parseJpeg(byte[] b) {
        int pos = 2;
        while (pos + 1 < b.length) {
            if ((b[pos] & 0xFF) != 0xFF) {
                throw invalidHeader();
            }
            int marker = b[pos + 1] & 0xFF;
            // Bỏ byte đệm FF liên tiếp.
            while (marker == 0xFF && pos + 2 < b.length) {
                pos++;
                marker = b[pos + 1] & 0xFF;
            }
            pos += 2;
            // Marker standalone không có length: TEM, RST0-7, SOI, EOI.
            if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD9)) {
                continue;
            }
            if (pos + 1 >= b.length) {
                throw invalidHeader();
            }
            int length = be16(b, pos);
            if (length < 2 || pos + length > b.length) {
                throw invalidHeader();
            }
            // SOF0/SOF1/SOF2 (không phải DHT C4, JPG C8, DAC CC).
            if (marker == 0xC0 || marker == 0xC1 || marker == 0xC2) {
                if (length < 7) {
                    throw invalidHeader();
                }
                int height = be16(b, pos + 3);
                int width = be16(b, pos + 5);
                return new ParsedImage("image/jpeg", width, height);
            }
            // SOS trước SOF: header cụt/không hợp lệ.
            if (marker == 0xDA) {
                throw invalidHeader();
            }
            pos += length;
        }
        throw invalidHeader();
    }

    private boolean isWebp(byte[] b) {
        return b.length >= 16
                && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
    }

    private ParsedImage parseWebp(byte[] b) {
        String chunk = new String(b, 12, 4, java.nio.charset.StandardCharsets.US_ASCII);
        switch (chunk) {
            case "VP8X" -> {
                if (b.length < 30) {
                    throw invalidHeader();
                }
                int flags = b[20] & 0xFF;
                // Bit animation (0x02): WebP động bị chặn như GIF.
                if ((flags & 0x02) != 0) {
                    throw new BusinessException(
                            "Không chấp nhận ảnh động, chỉ ảnh tĩnh JPEG/PNG/WebP",
                            HttpStatus.BAD_REQUEST, "MEDIA_IMAGE_ANIMATED");
                }
                int width = le24(b, 24) + 1;
                int height = le24(b, 27) + 1;
                return new ParsedImage("image/webp", width, height);
            }
            case "VP8 " -> {
                if (b.length < 30
                        || (b[23] & 0xFF) != 0x9D || (b[24] & 0xFF) != 0x01
                        || (b[25] & 0xFF) != 0x2A) {
                    throw invalidHeader();
                }
                int width = le16(b, 26) & 0x3FFF;
                int height = le16(b, 28) & 0x3FFF;
                return new ParsedImage("image/webp", width, height);
            }
            case "VP8L" -> {
                if (b.length < 25 || (b[20] & 0xFF) != 0x2F) {
                    throw invalidHeader();
                }
                int bits = (b[21] & 0xFF) | ((b[22] & 0xFF) << 8)
                        | ((b[23] & 0xFF) << 16) | ((b[24] & 0xFF) << 24);
                int width = (bits & 0x3FFF) + 1;
                int height = ((bits >> 14) & 0x3FFF) + 1;
                return new ParsedImage("image/webp", width, height);
            }
            default -> throw invalidHeader();
        }
    }

    private int be16(byte[] b, int off) {
        return ((b[off] & 0xFF) << 8) | (b[off + 1] & 0xFF);
    }

    private int be32(byte[] b, int off) {
        return ((b[off] & 0xFF) << 24) | ((b[off + 1] & 0xFF) << 16)
                | ((b[off + 2] & 0xFF) << 8) | (b[off + 3] & 0xFF);
    }

    private int le16(byte[] b, int off) {
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8);
    }

    private int le24(byte[] b, int off) {
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8) | ((b[off + 2] & 0xFF) << 16);
    }

    private BusinessException unsupported() {
        return new BusinessException(
                "Chỉ chấp nhận ảnh JPEG, PNG hoặc WebP tĩnh",
                HttpStatus.BAD_REQUEST, "MEDIA_IMAGE_TYPE_UNSUPPORTED");
    }

    private BusinessException invalidHeader() {
        return new BusinessException(
                "File ảnh không hợp lệ hoặc bị cụt",
                HttpStatus.BAD_REQUEST, "MEDIA_IMAGE_HEADER_INVALID");
    }
}
