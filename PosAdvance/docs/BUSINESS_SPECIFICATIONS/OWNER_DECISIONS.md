# PosAdvance — Owner Decision Record

Bản export local ghi nhận quyết định đến 12/12/2026. IAM-RBAC-02 bổ sung D01–D08 ngày 13/12/2026. File này điều hướng theo quyết định và bằng chứng. Modular/Use Case hiện hành giữ chi tiết nghiệp vụ, contract và điều kiện nghiệm thu.

## Status and authority

`APPROVED`: explicitly approved business decision. `SOURCE_REPORTED`: Codex reports implementation, not independently verified. `NEEDS_DECISION`: unresolved business policy. `REVIEW_REQUIRED`: inspect source or technical contract. Latest Owner decision supersedes conflicting historical design in scope. Security, ownership, tenant isolation and data integrity remain mandatory.

## Quyết định hiện hành ngày 12/12

| Cụm quyết định | Nguồn hiện hành | Truy vết |
|---|---|---|
| Setup tạo Group, Merchant và Store. Group Owner có ngay từ setup, Merchant tiếp theo tạo trực tiếp thuộc Group. | [MEM-06](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/01%20%E2%80%94%20Membership%20Member%20%26%20WorkingContext/MEM-06%20%E2%80%94%20Setup%20Wizard%20%E2%80%94%20kh%E1%BB%9Fi%20t%E1%BA%A1o%20doanh%20nghi%E1%BB%87p%20432185022afc81b387fdd503b048f8de.md), [GRP-01](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/06%20%E2%80%94%20Group/GRP-01%20%E2%80%94%20T%E1%BA%A1o%20Group%20trong%20Setup%20Wizard%20432185022afc81fd8968d3ac3a3ddc2d.md), [MER-06](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/04%20%E2%80%94%20Merchant/MER-06%20%E2%80%94%20Li%C3%AAn%20k%E1%BA%BFt%20Group%E2%80%93Merchant%20432185022afc81e38907f0c1ce2bf735.md) | [TL-01](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/C%C3%A1c%20ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%89nh%20s%E1%BB%ADa%20nghi%E1%BB%87p%20v%E1%BB%A5%20ch%E1%BB%89%20l%C3%A0%20giai%20%C4%91o%E1%BA%A1n/TL-01%20%E2%80%94%20Setup%20Wizard%20v%C3%A0%20kh%E1%BB%9Fi%20t%E1%BA%A1o%20c%E1%BA%A5u%20tr%C3%BAc%20kinh%20doa%20433185022afc8196b2ccd8d64cbf4a79.md). Thay phần upgrade trong DEC-05 cũ. |
| Group sở hữu Capability. Setup/readiness theo chức năng. View/Action do backend phân giải theo quyền, branch và readiness. | [GRP-05](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/06%20%E2%80%94%20Group/GRP-05%20%E2%80%94%20Thi%E1%BA%BFt%20l%E1%BA%ADp%20v%C3%A0%20k%C3%ADch%20ho%E1%BA%A1t%20ch%E1%BB%A9c%20n%C4%83ng%20433185022afc818ab999c426cc6aa16c.md), [GRP-06](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/06%20%E2%80%94%20Group/GRP-06%20%E2%80%94%20Ng%E1%BB%ABng%20ch%E1%BB%A9c%20n%C4%83ng%20v%C3%A0%20ki%E1%BB%83m%20tra%20%E1%BA%A3nh%20h%C6%B0%E1%BB%9Fng%20433185022afc8166a151fde983b728b6.md), [AUTH-11](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/07%20%E2%80%94%20Authorization%20Role%20%26%20Permission/AUTH-11%20%E2%80%94%20Ph%C3%A2n%20gi%E1%BA%A3i%20View%20v%C3%A0%20Action%20433185022afc81228b62e466f591c3f0.md) | [TL-02](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/C%C3%A1c%20ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%89nh%20s%E1%BB%ADa%20nghi%E1%BB%87p%20v%E1%BB%A5%20ch%E1%BB%89%20l%C3%A0%20giai%20%C4%91o%E1%BA%A1n/TL-02%20%E2%80%94%20Business%20Configuration%20%26%20View%20Resolution%20433185022afc8188a20bf57a9c4a5ae8.md) (CFG-R01–05). |
| Onboarding mới không dùng quy trình upgrade Owner hoặc chuyển ownership Role. | [MEM-07](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/01%20%E2%80%94%20Membership%20Member%20%26%20WorkingContext/MEM-07%20%E2%80%94%20%5BSUPERSEDED%5D%20N%C3%A2ng%20c%E1%BA%A5p%20Owner%20l%C3%AAn%20Group%20%28l%E1%BB%8B%20432185022afc813a8d55d7bcc0846f1c.md) và [AUTH-07](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/07%20%E2%80%94%20Authorization%20Role%20%26%20Permission/AUTH-07%20%E2%80%94%20%5BSUPERSEDED%5D%20Chuy%E1%BB%83n%20ownership%20Role%20khi%20n%20432185022afc81a2b671d2be51a4bff3.md) ghi SUPERSEDED | Giữ lịch sử, khảo sát legacy nếu được giao. |
| DEC-CAT-01–05 về Category | [Modular Category](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/01%20%C2%B7%20Modular%20Category%20433185022afc817289dec631d2f884e5.md) | [TL-03](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/C%C3%A1c%20ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%89nh%20s%E1%BB%ADa%20nghi%E1%BB%87p%20v%E1%BB%A5%20ch%E1%BB%89%20l%C3%A0%20giai%20%C4%91o%E1%BA%A1n/TL-03%20%E2%80%94%20Category%2C%20Product%20%26%20Service%20433185022afc819294e1df1aba47b3af.md). Dùng phần quyết định đã chốt ở Modular, giữ đề xuất kỹ thuật và nghiên cứu thuế ở trạng thái riêng. |

Trang 00 và TL-00–03 dùng để truy vết. Xem [INDEX](INDEX.md) để đi đến đặc tả hoặc tìm theo mã UC. Trạng thái `SOURCE_REPORTED` ngày 11/12 không xác nhận delta 12/12 đã được triển khai.

## DEC-01 — Group suspension and recovery

**APPROVED.** Group Owner and authorized System Manager can suspend Group. System Manager can observe Group sales activity and suspend inaccurate/fraudulent operations. Recovery depends on suspension provenance:

| Suspension source | Group Owner | Authorized System Manager |
|---|---|---|
| Group Owner | May restore own Group | May restore |
| System Manager | DENY | May restore |

Persist source, actor, reason and time with audit. Recovery must be available through a narrowly authorized path despite ordinary Group access being suspended. No Owner bypass of System suspension. Do not guess provenance for historical INACTIVE records.

**SOURCE_REPORTED (05):** GroupStatusController/Service, dedicated Group Owner identity verification, SystemAccessGuard and GROUP_SALES_VIEW contract; V5_48. No dashboard/reporting query delivered. Codex also reports System Manager taking over an Owner suspension; that additional transition is `REVIEW_REQUIRED / NEEDS_DECISION` if not already covered by approved policy. Do not treat it as a separately approved business rule.

Relevant: GRP-03/04, AUTH-08/10, COM-01/06/07.

## DEC-02 — Effective suspension of Group descendants

**APPROVED.** Group INACTIVE suspends all business operation of descendant Merchant/Store and system access for Members in that branch. Recovery must preserve independent restrictions. No independent child operation may bypass a suspended parent.

**SOURCE_REPORTED (05):** effective branch checks via OrganizationBranchApi, MemberContextApi and WorkspaceAccessApiImpl, preserving own statuses. Physical bulk status updates are not an Owner requirement. Review all relevant entry points, session/authorization refresh, concurrent mutations and recovery. Do not erase working history or silently unlock independently suspended Members.

Relevant: GRP-04, MEM-05/09, MER-04, STO-04, AUTH-10, COM-01/02/03/06/07.

## DEC-03 — Renewal approval by highest manager

**APPROVED.** Direct manager creates renewal; Member signs exact revision; normally higher manager in same branch approves. If creator is genuinely the highest manager and there is no higher manager, creator may manually approve through the existing approval function after Member signs. No automatic approval, separate workflow type, signature bypass or self-grant. Preserve permission, actor/subject, branch and revision checks.

**SOURCE_REPORTED (05):** RenewalApprovalCommand, WorkingRenewalService.allowsCreatorReview, Group scope inbox and replay. Report describes absence of a higher eligible reviewer. Review against approved highest-manager rule: a temporarily locked or insufficiently authorized superior must not automatically make creator the highest manager. This is a correctness check, not a new approval exception.

Relevant: REN-04/07, COM-05, AUTH-10.

## DEC-04 — Cancel approved Renewal before apply; notification withdrawal

**APPROVED:** APPROVED → CANCELLED allowed before APPLIED, with immediate effect on transaction commit. Preserve signatures, approval evidence, cancellation reason and audit. Cancellation is not conditional on SMTP success. Scheduler/Workflow must not apply or replay cancelled renewal. Lock/revalidate cancellation versus application; no cancellation of APPLIED through this flow.

Owner requests recall/withdrawal of original email instead of automatically sending a new cancellation email. SMTP standard does not guarantee recall after server acceptance; provider-specific support must be verified. Withdraw pending outbox deliveries, prevent dispatch before transport, invalidate business link/token where applicable, reconcile SENDING/UNKNOWN, and only invoke real provider recall if supported. Do not fabricate successful recall. Do not automatically send a replacement cancellation email without approval.

**NEEDS_DECISION:** final notification policy when already-delivered mail cannot be recalled (keep only invalidated link/status and audit, or send a corrective notice). This does not block cancellation implementation.

**SOURCE_REPORTED (05):** submitOrCancel, MemberWorkingRenewal.cancel/apply, NotificationDeliveries.withdrawSource/beginTransport; V5_49–50. Current SMTP has no recall; already-dispatched mail is audited, no replacement email is sent. This is current reported behavior, not approval of the unresolved fallback. Delivery UNKNOWN remains a reconciliation concern.

Relevant: REN-05/06/07, COM-03/04/05/06.

## DEC-05 — Organization creation and binding V1

**Áp dụng hiện hành.** Phần bắt buộc upgrade khi tạo Merchant thứ hai đã bị thay thế ngày 12/12. Giữ giới hạn V1 về tạo mới trong Group, Store thuộc Merchant, không mời/link/reparent tổ chức ngoài và bảo toàn Staff Invitation. Nội dung ngày 11/12 bên dưới chỉ dùng cho lịch sử.

**LỊCH SỬ 11/12.** First Merchant belongs to its Owner. When creating the second Merchant, upgrade Owner to Group Owner and bring the original Merchant into that Group. Create subsequent Merchants directly within Group; create Stores directly in Merchant. No invitation, consent or reparent feature for existing external Merchant/Store in V1. Employee Invitation for GROUP/MERCHANT/STORE remains in scope. Preserve history and actual ownership checks; no arbitrary transfer of organizations.

**SOURCE_REPORTED (05):** upgrade/binding retained, MerchantGroupAssignmentApi.createChildMerchant, workspace selection and StoreCreationEvidence same-transaction check. Review caller compatibility and full upgrade/create-second-Merchant orchestration; no frontend edits in delta.

Relevant: MEM-06/07, GRP-01, MER-01/05/06, STO-01, AUTH-07.

## Existing approved foundation (reference, not new decisions)

- Member identity is verified Keycloak subject and verified email. getMe does not create Member outside approved setup/accept flows.
- MemberWorkingContext is the target sole authority for current work and Role; at most one combined PENDING/WORKING slot. MemberWorkingHistory preserves old contexts and history; Member status and work status independent. MemberType OWNER/STAFF, Store Manager STAFF, SYSTEM separate.
- GROUP → MERCHANT → STORE; at most one active parent binding. Permission plus scope and actual organization branch are required; Role Pool sharing does not imply business-data sharing. No legacy authorization fallback or Owner bypass.
- Role permission sets immutable after issuance; customize by copying. Role owner pool, provenance and scope must be preserved when maintaining legacy records; no arbitrary cross-branch grants or self assignment/change. Delegation may grant permissions actor does not personally possess only under approved delegation policy and scope. No indirect escalation. Retirement requires valid replacement and atomic dependency handling; do not silently modify signed/approved documents.
- Renewal requires immutable signed revision, new period and history; no retroactive authority. Term end is exclusive local-midnight boundary under approved timezone; do not guess legacy dates/timezones. Scheduler activation/expiry/renewal must be idempotent, with 70% finite-term notification and manager digest in approved scope.
- Owner decides business and scope, Agent implements, Developer reviews/verifies. Keep module boundaries and trusted authorization, transaction/locking, migration safety and no fabricated evidence. Follow repository rules for technical details.

Detailed original design is in the master and UC files indexed by INDEX.md. Where older wording conflicts with DEC-01–05 or latest explicitly approved decisions, use the latest decision in scope.

## Open review / decision points

1. DEC-04 fallback for mail already delivered without recall support (Owner decision).
2. Checkpoint 06 báo đã bỏ transition System Manager tiếp quản đình chỉ của Owner. Nếu cần bổ sung hành vi này, Owner phải quyết định riêng.
3. Checkpoint 06 báo đã sửa xác định cấp trên theo WorkingContext và trách nhiệm Role. Cần review và kiểm chứng runtime.
4. Role retirement with signed renewal/invitation evidence: use approved lifecycle; do not silently substitute Role or invent new policy.
5. Review source/configuration/seed, legacy records without sufficient provenance, all migration sources and frontend callers. These are verification/integration work, not proof of completed UC.

Evidence: [checkpoint 06](../TASK_REPORTS/2026-12-10/22-35-31_CODEX_INVITATION_WORKING_CONTINUE/06_FINAL_BACKEND_INTEGRATION_2026-12-11.md), [checkpoint 05](../TASK_REPORTS/2026-12-10/22-35-31_CODEX_INVITATION_WORKING_CONTINUE/05_DELTA_DEC_01_05_2026-12-11.md), [checkpoint 04](../TASK_REPORTS/2026-12-10/22-35-31_CODEX_INVITATION_WORKING_CONTINUE/04_CONTINUATION_2026-12-11.md), Owner discussion 11/12 and [Notion master](https://app.notion.com/p/432185022afc80ca8f8fdec7a721bc7b). All execution verification `NOT_RUN`.

## IAM-RBAC-02 — Quyết định Owner D01–D08 (13/12/2026)

| ID | Quyết định APPROVED |
|---|---|
| D01 | Customer self-registration và email verification độc lập với quyền nghiệp vụ. Business Invitation giữ cho Group/Merchant/Store. System Staff tạo qua request, maker–checker, provisioning và email link đặt mật khẩu. Bootstrap First Admin dành riêng cho vận hành được ủy quyền. |
| D02 | IAM-RBAC-03 đối chiếu Keycloak read-only; dependency cho mapper, audience, realm/client scope và service account. |
| D03 | Group-first canonical. Initial role GROUP do SYSTEM sở hữu, canonical mapping GROUP_DIRECTORY/GROUP_MANAGEMENT, capability readiness, rollback và idempotent receipt. |
| D04 | Chuẩn hóa permission theo UC, command, scope, ownership và consumer. Không bulk seed ứng viên hoặc tự bổ scope legacy. |
| D05 | Bảo toàn hai role thuế và mapping legacy đến khi có quyết định chuyển đổi. |
| D06 | Core quyết định quyền; IdentityProvisioningService đồng bộ IAM projection lâu dài, bảo toàn invariant WorkingContext. |
| D07 | Nghiệm thu E2E với tài khoản QA thật sau khi dependency đạt. |
| D08 | STAFF là base account role, CUSTOMER phân loại khách hàng, System là IAM gate cho System Staff. Business projection chỉ khi canonical state hợp lệ; hai context độc lập. Exact realm names và mapper cần audit. |

Trạng thái thực thi: IMPLEMENTATION_PENDING. Thiết kế kỹ thuật và các quyết định chưa chốt được ghi riêng. Quyết định này thay đề xuất projection chỉ phục vụ legacy trong IAM-RBAC-01 và không khôi phục MEM-07/AUTH-07 cho onboarding mới.

[Hồ sơ IAM-RBAC-02](../../../../06_TASK_MANAGEMENT/TASK_REPORTS/IAM-RBAC-02/00_FINAL_HANDOVER.md)

## IAM-RBAC-04 — D09, Privileged System Bootstrap & Recovery

**APPROVED.** INITIAL_BOOTSTRAP tạo Initial System Administrator và Initial System Reviewer bằng hai identity độc lập, sau đó khóa bootstrap slot bền vững. PRIVILEGED_PROVISIONING và EMERGENCY_RECOVERY là operation riêng, chỉ dành cho Platform Operator có ủy quyền độc lập theo môi trường. Có thể provision cho chính operator khi ủy quyền độc lập bao phủ target và quyền cụ thể; System Staff không được tự cấp quyền hoặc tự phê duyệt. Không mở public endpoint. Normal System Staff giữ quy trình request, maker–checker và provisioning.

**IMPLEMENTATION_PENDING.** Ưu tiên INITIAL_BOOTSTRAP sau khi IAM-RBAC-03 và activation gates đạt. Hai chế độ bổ sung chưa được kích hoạt. R1–R7 được Owner chấp thuận về phạm vi nghiệp vụ; thay đổi realm, runtime và service-account privileges vẫn cần change plan riêng.

[Addendum R1–R7 và D09](../../../../06_TASK_MANAGEMENT/TASK_REPORTS/IAM-RBAC-04/01_OWNER_DECISIONS_ADDENDUM.md)
