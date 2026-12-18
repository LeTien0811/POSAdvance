package com.posadvance.platform.authorization.api.permission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * WC-04 commit 2: seed permission trong Flyway migration phải khớp snapshot
 * permission-catalogue.json (đồng bộ sang Merchant Portal bằng
 * scripts/export-permission-catalogue.mjs). Sửa seed mà quên xuất snapshot
 * sẽ làm test này đỏ.
 */
class PermissionCatalogueSnapshotTest {

    private static final Pattern TEMP_TABLE =
            Pattern.compile("CREATE TEMP TABLE (\\w+) \\(\\s*code\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern TUPLE =
            Pattern.compile("\\(\\s*'([^']*)'\\s*,\\s*'([^']*)'");
    private static final Pattern CODE = Pattern.compile("^[A-Z][A-Z0-9_]+$");
    private static final Pattern SNAPSHOT_CODE =
            Pattern.compile("\"code\":\\s*\"([^\"]+)\"");

    @Test
    void snapshotMatchesMigrationSeed() throws IOException {
        Set<String> seed = seedCodes();
        List<String> snapshot = new ArrayList<>();
        var matcher = SNAPSHOT_CODE.matcher(Files.readString(Path.of("permission-catalogue.json")));
        while (matcher.find()) {
            snapshot.add(matcher.group(1));
        }

        List<String> sorted = new ArrayList<>(snapshot);
        sorted.sort(Comparator.naturalOrder());
        assertEquals(sorted, snapshot, "snapshot phải sắp xếp alphabetical");
        assertEquals(snapshot.size(), new LinkedHashSet<>(snapshot).size(), "snapshot trùng mã");
        assertTrue(seed.containsAll(snapshot),
                () -> "snapshot có mã không còn trong seed: " + diff(snapshot, seed));
        assertTrue(snapshot.containsAll(seed),
                () -> "seed có mã chưa xuất snapshot, chạy export-permission-catalogue.mjs: "
                        + diff(new ArrayList<>(seed), new LinkedHashSet<>(snapshot)));
    }

    private static List<String> diff(List<String> left, Set<String> right) {
        return left.stream().filter(code -> !right.contains(code)).sorted().toList();
    }

    /** Cùng quy tắc trích xuất với scripts/export-permission-catalogue.mjs. */
    private static Set<String> seedCodes() throws IOException {
        Path dir = Path.of("src/main/resources/db/migration");
        List<Path> files;
        try (var stream = Files.list(dir)) {
            files = stream.filter(p -> p.toString().endsWith(".sql")).sorted().toList();
        }
        Set<String> codes = new LinkedHashSet<>();
        for (Path file : files) {
            String sql = Files.readString(file);
            List<String> tempTables = new ArrayList<>();
            var tempMatcher = TEMP_TABLE.matcher(sql);
            while (tempMatcher.find()) {
                tempTables.add(tempMatcher.group(1));
            }
            String targets = tempTables.isEmpty()
                    ? "authorization_schema\\.permissions"
                    : "authorization_schema\\.permissions|" + String.join("|", tempTables);
            var insert = Pattern.compile("INSERT INTO (" + targets + ")\\b",
                    Pattern.CASE_INSENSITIVE).matcher(sql);
            while (insert.find()) {
                String statement = sql.substring(insert.end()).split(";", 2)[0];
                String[] parts = Pattern.compile("VALUES", Pattern.CASE_INSENSITIVE)
                        .split(statement, 2);
                if (parts.length < 2) {
                    continue;
                }
                String body = parts[1].split("(?i)ON CONFLICT", 2)[0];
                var tuple = TUPLE.matcher(body);
                while (tuple.find()) {
                    String code = CODE.matcher(tuple.group(1)).matches()
                            ? tuple.group(1) : tuple.group(2);
                    if (CODE.matcher(code).matches()) {
                        codes.add(code);
                    }
                }
            }
        }
        return codes;
    }
}
