// Trích permission seed từ Flyway migration, xuất snapshot JSON sắp xếp
// alphabetical cho BE và đồng bộ sang Merchant Portal (WC-04 commit 2).
// Chạy: node PosAdvance/posadvance-platform/scripts/export-permission-catalogue.mjs
import { readdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..', '..', '..');
const migrationDir = join(root, 'PosAdvance/posadvance-platform/src/main/resources/db/migration');
const files = readdirSync(migrationDir)
  .filter((f) => f.endsWith('.sql'))
  .sort((a, b) => a.localeCompare(b, undefined, { numeric: true }));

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
      const code = /^[A-Z][A-Z0-9_]+$/.test(tuple[1]) ? tuple[1] : tuple[2];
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
  // Cập nhật trạng thái tường minh theo code.
  for (const m of sql.matchAll(/UPDATE authorization_schema\.permissions\s+SET status\s*=\s*'(ACTIVE|INACTIVE)'[^;]*?WHERE code\s*=\s*'([A-Z0-9_]+)'/gis)) {
    const entry = catalogue.get(m[2]);
    if (entry) entry.status = m[1];
  }
}

const sorted = [...catalogue.values()].sort((a, b) => a.code.localeCompare(b.code));
const json = JSON.stringify(sorted, null, 2) + '\n';
writeFileSync(join(root, 'PosAdvance/posadvance-platform/permission-catalogue.json'), json);
writeFileSync(join(root, 'MerchantPosAdvanceUi/src/app/core/authorization/permission-catalogue.json'), json);
console.log(`permission-catalogue: ${sorted.length} codes`);
