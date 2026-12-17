# WP03 UI/RBAC integration candidate — 2026-12-18

Parents: Platform UI d9522624bf07faed2fd7a1e9fce4ee00d03b5caa, RBAC/UI dc5e5d78bbdf3645d23fb437d3807dc5d3b87442; RBAC parent includes Integration R2 and prior AI/Mobile integration. Owner requested integration for local testing, not release acceptance.

Merge: preserve RBAC tree (including V5.112–117 and flat category UI); overlay 17 non-overlapping Platform UI files by blob SHA. Resolve two Category conflicts by keeping RBAC flat layout, create/adopt and list changes plus Platform deactivation wording and HTTP 401/403/0 distinction. Existing authorized AI sidebar route remains Merchant/Store only, label localized. System Members uses exact SYSTEM_ACCESS_MANAGE and guarded admin context. No public bootstrap, no system/service role grants added, no existing migration edited.

Local gates:
1. Clean checkout/worktree of candidate; preserve local uncommitted changes and deployment files.
2. Verify Flyway history/checksums and existing QA data, back up and test V5.112–117 on isolated DB clone before upgrading QA. No repair/reset or replay old seeds. Verify nine V5.117 human CHAT grants on initial GROUP_OWNER.
3. Build/test Core and Gateway using approved runtime configs; apply Machine Django migrations in its own QA environment only, run Machine tests.
4. npm ci; build:merchant, build:system, test:merchant, test:system. NG_APP_MACHINE_SERVICE_URL=same-origin; Gateway app.machine.chat.enabled=true, gateway.machine-uri=actual internal Machine URI. Confirm token audience, CSRF, scope/role projection, worker/model readiness. Use same-origin BFF for System Portal.
5. Group Owner selects Merchant, refresh views; AI_ASSISTANT/USE -> sidebar -> availability -> conversation -> submit -> poll -> real result with citations -> history. Test cancel, context change, unauthorized staff, other Merchant and system/worker endpoint denial. Verify invitation role candidates and send/accept.
6. Merchant: Category flat create/edit/adopt/deactivation with replacement; Product create/edit/deactivation/VAT/unit/type/price; stock receipt/issue/transfer/count/close; order POS/detail/receipt/return; Finance cashbook/transfer reconciliation; Accounting mapping and journal; visual regression, responsive, dark theme, errors, scope change, negative permissions.
7. System: bootstrap status CLI only with approved QA config and evidence; initial Admin/reviewer distinct. Staff management list/create/status/role assign/revoke, separate login, no self grant/last-admin deactivation. Per-membership role list and broader System features still need verified contracts.
All builds, migration runs, runtime and visual UAT NOT_RUN. Remaining module completeness PARTIAL; no release or main merge.
