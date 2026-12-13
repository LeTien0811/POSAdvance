package com.posadvance.platform.order.internal.salesreturn.service;

import com.posadvance.platform.common.exception.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import javax.imageio.ImageIO;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** Explicit run-first local storage only. Empty configuration fails closed; no production fallback. */
@Component
@Profile("run-first")
public class SandboxReturnEvidenceStorage implements ReturnEvidenceStorage {
    public static final int MAX_BYTES = 5 * 1024 * 1024;
    private final String configuredRoot;
    public SandboxReturnEvidenceStorage(@Value("${posadvance.returns.evidence-root:}") String root) { this.configuredRoot = root; }
    private Path root() throws IOException {
        if (configuredRoot == null || configuredRoot.isBlank()) throw unavailable();
        Path p = Path.of(configuredRoot);
        if (!p.isAbsolute() || !p.normalize().equals(p) || !Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS) || !p.toRealPath().equals(p)) throw unavailable();
        for (Path parent = p; parent != null; parent = parent.getParent()) if (Files.isSymbolicLink(parent)) throw unavailable();
        return p;
    }
    private Path path(String key) throws IOException {
        if (key == null || !key.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.png")) throw ReturnAccessPolicy.denied();
        Path root = root(), file = root.resolve(key);
        if (!root.equals(file.getParent()) || Files.isSymbolicLink(file)) throw unavailable();
        return file;
    }
    @Override public Stored put(byte[] upload) {
        if (upload == null || upload.length == 0 || upload.length > MAX_BYTES) throw SalesReturnService.bad("INVALID_EVIDENCE_SIZE");
        try {
            byte[] sanitized;
            try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(upload))) {
                var readers = ImageIO.getImageReaders(input);
                if (!readers.hasNext()) throw SalesReturnService.bad("INVALID_IMAGE_CONTENT");
                var reader = readers.next();
                try {
                    String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                    if (!Set.of("png", "jpeg", "jpg").contains(format)) throw SalesReturnService.bad("UNSUPPORTED_IMAGE_CONTENT");
                    reader.setInput(input, true, true);
                    int w = reader.getWidth(0), h = reader.getHeight(0);
                    if (w < 1 || h < 1 || (long)w * h > 16_000_000) throw SalesReturnService.bad("IMAGE_DIMENSIONS_EXCEEDED");
                    var image = reader.read(0);
                    var out = new ByteArrayOutputStream();
                    if (image == null || !ImageIO.write(image, "png", out)) throw SalesReturnService.bad("INVALID_IMAGE_CONTENT");
                    sanitized = out.toByteArray();
                    if (sanitized.length > MAX_BYTES) throw SalesReturnService.bad("SANITIZED_IMAGE_TOO_LARGE");
                } finally { reader.dispose(); }
            }
            String key = UUID.randomUUID() + ".png";
            Files.write(path(key), sanitized, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
            return new Stored(key, sanitized, HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(sanitized)));
        } catch (javax.imageio.IIOException ex) { throw SalesReturnService.bad("INVALID_IMAGE_CONTENT"); }
        catch (IOException ex) { throw unavailable(); }
        catch (NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
    @Override public byte[] read(String key) {
        try (var in = Files.newInputStream(path(key), LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = in.readNBytes(MAX_BYTES + 1);
            if (bytes.length == 0 || bytes.length > MAX_BYTES) throw unavailable();
            return bytes;
        } catch (IOException ex) { throw unavailable(); }
    }
    @Override public void discardNew(String key) {
        try { Files.deleteIfExists(path(key)); } catch (IOException ex) { throw unavailable(); }
    }
    private static BusinessException unavailable() { return new BusinessException("RETURN_EVIDENCE_STORAGE_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE); }
}
