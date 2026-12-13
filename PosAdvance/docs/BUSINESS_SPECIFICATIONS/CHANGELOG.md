# PosAdvance — Business Specification Changelog

Append-only record of approved design changes, published snapshots and implementation evidence. Keep business decisions distinct from source reports. Dates use Asia/Ho_Chi_Minh. This initial log is reconstructed from the supplied Owner discussion and reports, not a complete historical audit.

## 2026-12-12 — Export và điều hướng workspace

- Bản export trong `Phân tích chức năng/` có 18 Modular và 144 trang UC riêng. Trong đó 142 hiện hành, MEM-07 và AUTH-07 là SUPERSEDED. Inventory IVT-01–07 và Invitation INV-01–07 là hai nhóm khác nhau.
- Quyết định Group-first onboarding, Capability cấp Group và View/Action đã được đưa vào Modular/UC hiện hành. Trang 00 và TL-00–03 giữ để truy vết, không tính vào tổng UC. [INDEX](INDEX.md) và [OWNER_DECISIONS](OWNER_DECISIONS.md) dùng đường dẫn thực tế trong cây mới. Không sửa trang export hoặc source ứng dụng trong lượt chuẩn hóa.
- Mốc 11/12 bên dưới vẫn mô tả snapshot cũ. Không suy nghiệm thu nghiệp vụ hoặc runtime từ việc hợp nhất tài liệu.

## 2026-12-11 — Checkpoint 06, integration backend

- [Checkpoint 06](../TASK_REPORTS/2026-12-10/22-35-31_CODEX_INVITATION_WORKING_CONTINUE/06_FINAL_BACKEND_INTEGRATION_2026-12-11.md) báo sửa integration WorkingContext, Group recovery/isolation, Renewal/Workflow/Notification và Role maintenance. Bổ sung migration source V5_51 và test source. Kiểm tra tĩnh, chưa chạy build/test/runtime/migration. Không coi checkpoint này đã triển khai delta export ngày 12/12.

## 2026-12-11 — Local specification bootstrap

- Owner exported User Management master with 8 module documents and 59 UC pages into `USER_MANAGEMENT/`, retaining Notion export filenames and hierarchy.
- Added INDEX.md, OWNER_DECISIONS.md and this changelog for scoped local reading. Export file contents/revision have not been independently inspected in this preparation; tree coverage is based on Owner's `ls -R` listing. No source or exported UC modification.
- Current reference: latest decisions DEC-01–05 and checkpoint 05 below. Exported status labels may reflect an older checkpoint; use newer report evidence for implementation, not as business approval.

## 2026-12-11 18:03:08–18:08:07 — Checkpoint 05, DEC-01–05

Type: `SOURCE_REPORTED`; delta status `SOURCE_IMPLEMENTED / REVIEW_REQUIRED`, overall PKG-01–08 not proven complete.

- Group status/recovery with suspension provenance, narrow recovery authority, descendant effective denial and System Manager sales-view permission contract.
- Renewal manual highest-manager self-review exception, cancellation before apply, evidence preservation and replay protection.
- Notification withdrawal before transport; SMTP recall unsupported, already-dispatched mail audited; fallback policy remains open.
- Organization V1 create/bind flow; same-transaction Store creation evidence, no external Merchant/Store invite.
- 39 Java files and 3 migration source files (V5_48–V5_50) reported by modification-time window; test source added, not run. No frontend or Notion edits by Codex.
- Remaining: verify actual highest-manager condition; review System Manager takeover transition; decide notification fallback; System Membership provisioning/config, frontend status/approval/cancel/workspace callers, legacy integration and migration/transaction review.
- Usage observation from Owner: 100% → 78% of 3-hour allowance, 22 percentage points consumed, elapsed 4m59s. Not absolute credits or causal proof of prompt savings.
- Evidence: [05_DELTA_DEC_01_05_2026-12-11.md](../TASK_REPORTS/2026-12-10/22-35-31_CODEX_INVITATION_WORKING_CONTINUE/05_DELTA_DEC_01_05_2026-12-11.md).

## 2026-12-11 15:29 — Owner decision refinement

Type: `APPROVED` / `NEEDS_DECISION`.

- DEC-01/02: Owner cannot remove System Manager suspension; authorized System Manager can recover; whole branch stops; preserve independent restrictions.
- DEC-03: highest manager who created renewal can manually approve after Member signs; no extra workflow.
- DEC-04: cancel APPROVED before APPLIED immediately; prefer email withdrawal/recall rather than new cancellation email. SMTP limitation and delivered-mail fallback remain open.
- DEC-05: confirmed simplified V1 organization creation; no external organization invitation/consent.
- Notion master and affected pages updated in conversation. See OWNER_DECISIONS.md for normative decision summary.

## 2026-12-11 12:35 onward — Owner decision closure and UC tracking

Type: `APPROVED` (with follow-up clarification above), documentation update.

- Owner approved DEC-01–05 initial policy for Group status/cascade, highest-manager renewal, approved renewal cancellation and simplified Group/Merchant expansion. Later refinement takes precedence.
- Master, 8 module pages and 59 UC pages were annotated in Notion. At that time the classification was 16 SOURCE_REPORTED, 23 PARTIAL/REVIEW_REQUIRED, 20 CHANGE_REQUIRED; this is historical documentation coverage before checkpoint 05, not current completion percentage. No verification pass claimed.

## 2026-12-11 11:40:01–11:53:09 — Checkpoint 04

Type: `SOURCE_REPORTED`, `PARTIAL`; execution stopped at usage limit according to supplied session log.

- Group Invitation, workflow/notification Group scope, membership directory/history/bulk suspension, Group directory/child Merchant, renewal return/cancel/queue and role maintenance extensions.
- 59 Java files, 3 migration sources (V5_45–V5_47), 4 frontend callers reported. Group status endpoint still missing at this checkpoint (subsequently addressed by 05).
- UI repository reported `bad tree object HEAD`; backend Git tracking incomplete. Preserve changes; do not reset/clean automatically.
- Evidence: [04_CONTINUATION_2026-12-11.md](../TASK_REPORTS/2026-12-10/22-35-31_CODEX_INVITATION_WORKING_CONTINUE/04_CONTINUATION_2026-12-11.md).

## 2026-12-11 10:58:28 — Checkpoint 03

Type: `SOURCE_REPORTED`, `PARTIAL`.

- Merchant/Store Invitation accept connected to canonical work/history; current authority cutover, organization setup/upgrade, renewal/scheduler, notification, role impact/replacement.
- 73 Java files and 5 migration sources (V5_40–V5_44) reported. Group Invitation and several integrations still missing at this checkpoint.
- Evidence: [03_CONTINUATION_2026-12-11.md](../TASK_REPORTS/2026-12-10/22-35-31_CODEX_INVITATION_WORKING_CONTINUE/03_CONTINUATION_2026-12-11.md).

## 2026-12-10–11 — Earlier baseline and agent rules

- User Management design established in Notion master, 8 modules / 59 UCs. Detailed contracts, schemas and routes remain subject to source review.
- Earlier PKG-01–08 checkpoints built security, WorkingContext/History, role provenance, Group bindings, invitation term and partial integration (V5_32–V5_39 reported). Refer to earlier task handovers only for relevant evidence.
- Four repository agent rules revised to emphasize execution autonomy, internal dependency resolution, approved refactor, completion gate, implementation vs verification and continuation reuse while preserving safety constraints. No need to duplicate these rules in every task prompt.

## Current verification baseline

All reported builds, tests, runtime, SQL/migrations and provider calls remain `NOT_RUN`. V5_32–V5_51 are 20 reported migration versions, not verified executions. No claim of clean compilation, deployment readiness or complete coverage of current UCs. File counts across checkpoints can overlap and must not be summed as unique files.

## Future entry format

Append timestamp, affected DEC/UC IDs, approved design delta, source/report reference, remaining work and verification evidence. Record explicit Owner approval separately from proposals or source behavior. Do not rewrite older entries to imply they were current at a later date.
