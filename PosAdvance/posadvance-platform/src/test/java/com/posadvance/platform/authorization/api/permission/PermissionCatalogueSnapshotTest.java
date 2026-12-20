package com.posadvance.platform.authorization.api.permission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * WC-04 commit 2: seed permission trong Flyway migration phải khớp snapshot
 * permission-catalogue.json (đồng bộ sang Merchant Portal bằng
 * scripts/export-permission-catalogue.mjs). Sửa seed mà quên xuất snapshot
 * sẽ làm test này đỏ.
 *
 * <p>Giới hạn parse SQL (ghi rõ sau phản biện WC-04): test đọc INSERT seed
 * (kể cả bảng tạm), UPDATE status/code và DELETE theo code tường minh
 * (= hoặc IN). Migration dùng biểu thức động (biến, JOIN, subquery) sẽ
 * không được nhận diện ở cả test này lẫn script xuất snapshot. Đối chiếu
 * tuyệt đối cần CI có PostgreSQL đọc bảng permissions sau Flyway; khi thêm
 * migration dạng động phải bổ sung quy tắc ở cả hai nơi hoặc chuyển sang
 * đối chiếu DB.
 */
class PermissionCatalogueSnapshotTest {

    private static final Pattern TEMP_TABLE =
            Pattern.compile("CREATE TEMP TABLE (\\w+) \\(\\s*code\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern TUPLE =
            Pattern.compile("\\(\\s*'([^']*)'\\s*,\\s*'([^']*)'");
    private static final Pattern CODE = Pattern.compile("^[A-Z][A-Z0-9_]+$");
    private static final Pattern SNAPSHOT_ENTRY = Pattern.compile(
            "\\\"code\\\":\\s*\\\"([^\\\"]+)\\\",\\s*\\\"domain\\\":\\s*\\\"[^\\\"]+\\\","
                    + "\\s*\\\"status\\\":\\s*\\\"([^\\\"]+)\\\"");
    private static final Pattern UPDATE_STATUS = Pattern.compile(
            "UPDATE authorization_schema\\.permissions\\s+SET status\\s*=\\s*'(ACTIVE|INACTIVE)'"
                    + "[^;]*?WHERE code\\s*(?:=\\s*'([A-Z0-9_]+)'|IN\\s*\\(([^)]*)\\))",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern UPDATE_CODE = Pattern.compile(
            "UPDATE authorization_schema\\.permissions\\s+SET code\\s*=\\s*'([A-Z][A-Z0-9_]+)'"
                    + "[^;]*?WHERE code\\s*=\\s*'([A-Z][A-Z0-9_]+)'",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern DELETE_CODE = Pattern.compile(
            "DELETE FROM authorization_schema\\.permissions[^;]*?WHERE code\\s*"
                    + "(?:=\\s*'([A-Z0-9_]+)'|IN\\s*\\(([^)]*)\\))",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern QUOTED_CODE = Pattern.compile("'([A-Z][A-Z0-9_]+)'");
    // Gia tri permission_scope o cot hai cua bang tam seed (V5_148
    // machine.*): khong bao gio la ma quyen trong snapshot.
    private static final Set<String> NON_CODE_SECOND_COLUMN =
            Set.of("SYSTEM", "MERCHANT", "STORE", "BUSINESS");
    // Comparator tường minh, dùng chung với export-permission-catalogue.mjs
    // và permission-catalogue.spec.ts: '_' đứng trước chữ cái nên MEMBER_*
    // xếp trước MEMBERSHIP_* và STOCK_* xếp trước STOCKTAKE. Comparator
    // naturalOrder của Java ('_' = 95) xếp ngược lại nên không dùng ở đây.
    private static final Comparator<String> CODE_ORDER =
            Comparator.comparing(code -> code.replace('_', ' '));

    @Test
    void snapshotMatchesMigrationSeed() throws IOException {
        Map<String, String> seed = seedStatusByCode();
        Map<String, String> snapshot = new LinkedHashMap<>();
        List<String> snapshotCodes = new ArrayList<>();
        var matcher = SNAPSHOT_ENTRY.matcher(Files.readString(Path.of("permission-catalogue.json")));
        while (matcher.find()) {
            snapshot.put(matcher.group(1), matcher.group(2));
            snapshotCodes.add(matcher.group(1));
        }

        List<String> sorted = new ArrayList<>(snapshotCodes);
        sorted.sort(CODE_ORDER);
        assertEquals(sorted, snapshotCodes, "snapshot phải sắp xếp alphabetical");
        assertEquals(snapshotCodes.size(), new LinkedHashSet<>(snapshotCodes).size(),
                "snapshot trùng mã");
        assertTrue(seed.keySet().containsAll(snapshot.keySet()),
                () -> "snapshot có mã không còn trong seed: "
                        + diff(snapshotCodes, seed.keySet()));
        assertTrue(snapshot.keySet().containsAll(seed.keySet()),
                () -> "seed có mã chưa xuất snapshot, chạy export-permission-catalogue.mjs: "
                        + diff(new ArrayList<>(seed.keySet()), snapshot.keySet()));
        // Trạng thái cũng phải khớp: UPDATE ... SET status='INACTIVE' mà quên
        // xuất lại snapshot sẽ đỏ ở đây, không chỉ lệch danh sách mã.
        List<String> statusMismatch = seed.entrySet().stream()
                .filter(e -> !e.getValue().equals(snapshot.get(e.getKey())))
                .map(e -> e.getKey() + " seed=" + e.getValue()
                        + " snapshot=" + snapshot.get(e.getKey()))
                .sorted().toList();
        assertTrue(statusMismatch.isEmpty(),
                () -> "status lệch seed/snapshot, chạy export-permission-catalogue.mjs: "
                        + statusMismatch);
    }

    private static List<String> diff(List<String> left, Set<String> right) {
        return left.stream().filter(code -> !right.contains(code)).sorted().toList();
    }

    private static List<String> whereCodes(String single, String inList) {
        if (single != null) {
            return List.of(single);
        }
        List<String> codes = new ArrayList<>();
        var matcher = QUOTED_CODE.matcher(inList == null ? "" : inList);
        while (matcher.find()) {
            codes.add(matcher.group(1));
        }
        return codes;
    }

    /** Cùng quy tắc trích xuất với scripts/export-permission-catalogue.mjs. */
    private static Map<String, String> seedStatusByCode() throws IOException {
        Path dir = Path.of("src/main/resources/db/migration");
        List<Path> files;
        try (var stream = Files.list(dir)) {
            files = stream.filter(p -> p.toString().endsWith(".sql")).sorted().toList();
        }
        Map<String, String> statusByCode = new LinkedHashMap<>();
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
                    // Bang tam machine.* (V5_148): cot dau la code dang
                    // machine.xxx (chu thuong, co dau cham), cot hai la
                    // permission_scope SYSTEM/MERCHANT — khong phai ma
                    // quyen. Chi lay cot hai lam code khi cot dau la
                    // permission_id va cot hai khong phai gia tri scope.
                    String code = CODE.matcher(tuple.group(1)).matches()
                            ? tuple.group(1)
                            : NON_CODE_SECOND_COLUMN.contains(tuple.group(2))
                                    ? "" : tuple.group(2);
                    if (CODE.matcher(code).matches()) {
                        statusByCode.putIfAbsent(code, "ACTIVE");
                    }
                }
            }
            var updateStatus = UPDATE_STATUS.matcher(sql);
            while (updateStatus.find()) {
                for (String code : whereCodes(updateStatus.group(2), updateStatus.group(3))) {
                    statusByCode.computeIfPresent(code, (k, v) -> updateStatus.group(1));
                }
            }
            var updateCode = UPDATE_CODE.matcher(sql);
            while (updateCode.find()) {
                String status = statusByCode.remove(updateCode.group(2));
                if (status != null) {
                    statusByCode.put(updateCode.group(1), status);
                }
            }
            var delete = DELETE_CODE.matcher(sql);
            while (delete.find()) {
                for (String code : whereCodes(delete.group(1), delete.group(2))) {
                    statusByCode.remove(code);
                }
            }
        }
        return statusByCode;
    }
}
