// Trích permission seed từ Flyway migration, xuất snapshot JSON sắp xếp
// alphabetical cho BE và đồng bộ sang Merchant Portal (WC-04 commit 2).
// Chạy: node PosAdvance/posadvance-platform/scripts/export-permission-catalogue.mjs
//
// Giới hạn parse SQL (ghi rõ sau phản biện WC-04): script đọc INSERT seed
// (kể cả bảng tạm), UPDATE status/code theo code tường minh (= hoặc IN),
// DELETE theo code tường minh (= hoặc IN). Migration dùng biểu thức động
// (biến, JOIN, subquery) để đổi mã/trạng thái sẽ không được nhận diện;
// PermissionCatalogueSnapshotTest dùng cùng quy tắc nên cũng không bắt
// được dạng đó. Muốn chắc chắn tuyệt đối cần đối chiếu DB permissions sau
// Flyway trong CI có PostgreSQL; khi thêm migration dạng động phải bổ sung
// quy tắc ở cả script này và test BE, hoặc chuyển sang đối chiếu DB.
import { readdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..', '..', '..');
const migrationDir = join(root, 'PosAdvance/posadvance-platform/src/main/resources/db/migration');
const files = readdirSync(migrationDir)
  .filter((f) => f.endsWith('.sql'))
  .sort((a, b) => a.localeCompare(b, undefined, { numeric: true }));

const codesIn = (text) => [...text.matchAll(/'([A-Z][A-Z0-9_]+)'/g)].map((m) => m[1]);

const catalogue = new Map();
for (const file of files) {
  const sql = readFileSync(join(migrationDir, file), 'utf8');
  // Mỗi INSERT INTO permissions: tuple đầu hai chuỗi là permission_id, code.
  // Bảng tạm seed (code là cột đầu) rồi INSERT ... SELECT vào permissions.
  const tempTables = [...sql.matchAll(/CREATE TEMP TABLE (\w+) \(\s*code\b/gi)].map((m) => m[1]);
  const insertPattern = new RegExp(
    `INSERT INTO (authorization_schema\\.permissions|${tempTables.join('|') || '\\b\\B'})\\b`, 'gi');
  for (const match of sql.matchAll(insertPattern)) {
    const block = sql.slice(match.index + match[0].length);
    const statement = block.split(';')[0];
    const systemTable = /system/i.test(match[1]);
    const values = statement.split(/VALUES/i)[1] ?? '';
    const end = values.search(/ON CONFLICT|;/i);
    const body = end >= 0 ? values.slice(0, end) : values;
    const tuples = [...body.matchAll(/\(\s*'([^']*)'\s*,\s*'([^']*)'/g)];
    tuples.forEach((tuple, i) => {
      const tupleText = body.slice(tuple.index, tuples[i + 1]?.index ?? body.length);
      // Tuple có thể là (permission_id, code, ...) hoặc (code, resource, ...).
      // Bảng tạm machine.* (V5_148): cột đầu là code dạng machine.xxx,
      // cột hai là permission_scope SYSTEM/MERCHANT — không phải mã quyền.
      const code = /^[A-Z][A-Z0-9_]+$/.test(tuple[1]) ? tuple[1]
        : ['SYSTEM', 'MERCHANT', 'STORE', 'BUSINESS'].includes(tuple[2]) ? '' : tuple[2];
      if (!/^[A-Z][A-Z0-9_]+$/.test(code)) return;
      if (!catalogue.has(code)) {
        catalogue.set(code, {
          code,
          domain: /^(SYSTEM_|PLATFORM_)/.test(code) || (systemTable || tupleText.includes("'SYSTEM'")) ? 'ADMIN' : 'CUSTOMER',
          status: 'ACTIVE',
        });
      }
    });
  }
  // Cập nhật trạng thái tường minh theo code (= hoặc IN (...)).
  for (const m of sql.matchAll(/UPDATE authorization_schema\.permissions\s+SET status\s*=\s*'(ACTIVE|INACTIVE)'[^;]*?WHERE code\s*(?:=\s*'([A-Z0-9_]+)'|IN\s*\(([^)]*)\))/gis)) {
    for (const code of m[2] ? [m[2]] : codesIn(m[3] ?? '')) {
      const entry = catalogue.get(code);
      if (entry) entry.status = m[1];
    }
  }
  // Đổi tên mã tường minh: UPDATE ... SET code = 'NEW' WHERE code = 'OLD'.
  for (const m of sql.matchAll(/UPDATE authorization_schema\.permissions\s+SET code\s*=\s*'([A-Z][A-Z0-9_]+)'[^;]*?WHERE code\s*=\s*'([A-Z][A-Z0-9_]+)'/gis)) {
    const entry = catalogue.get(m[2]);
    if (entry) {
      catalogue.delete(m[2]);
      catalogue.set(m[1], { ...entry, code: m[1] });
    }
  }
  // Xóa mã tường minh theo code (= hoặc IN (...)).
  for (const m of sql.matchAll(/DELETE FROM authorization_schema\.permissions[^;]*?WHERE code\s*(?:=\s*'([A-Z0-9_]+)'|IN\s*\(([^)]*)\))/gis)) {
    for (const code of m[1] ? [m[1]] : codesIn(m[2] ?? '')) catalogue.delete(code);
  }
}

// Comparator tường minh, dùng chung với PermissionCatalogueSnapshotTest và
// permission-catalogue.spec.ts: '_' đứng trước chữ cái nên MEMBER_* xếp
// trước MEMBERSHIP_* và STOCK_* xếp trước STOCKTAKE. Không dùng
// localeCompare (phụ thuộc ICU/locale) hay so sánh codepoint thuần
// ('_' = 95 đứng sau chữ cái) để ba nơi không lệch thứ tự.
const compareCodes = (a, b) => {
  const x = a.replaceAll('_', ' ');
  const y = b.replaceAll('_', ' ');
  return x < y ? -1 : x > y ? 1 : 0;
};
const sorted = [...catalogue.values()].sort((a, b) => compareCodes(a.code, b.code));
const json = JSON.stringify(sorted, null, 2) + '\n';
writeFileSync(join(root, 'PosAdvance/posadvance-platform/permission-catalogue.json'), json);
writeFileSync(join(root, 'MerchantPosAdvanceUi/src/app/core/authorization/permission-catalogue.json'), json);
console.log(`permission-catalogue: ${sorted.length} codes`);
