# PosAdvance — Business Specifications Index

Snapshot local xuất từ Notion, nội dung có delta 12/12/2026 (Asia/Ho_Chi_Minh). Đếm theo file Modular và trang UC riêng hiện diện trong checkout. **18 Modular, 144 trang UC, 142 UC hiện hành và 2 SUPERSEDED.** Quản lý người dùng có 8 Modular và 62 trang (60 hiện hành). Nghiệp vụ hệ thống có 10 Modular và 82 trang hiện hành. Các mục UC-BCF trong bản lưu 00 và TL-00–03 không tính vào tổng.

## Đọc theo task

1. Tra cụm quyết định trong [OWNER_DECISIONS](OWNER_DECISIONS.md), mở đúng Modular và UC được giao. Phần cập nhật hiện hành trong UC có quyền ưu tiên trước nội dung lịch sử cùng trang. Khi bằng chứng mâu thuẫn, xác minh quyết định Owner theo đúng phạm vi.
2. Bảng bên dưới dẫn tới file Modular thật. Tìm đúng trang UC theo mã. Ví dụ từ Git root:
   ```bash
   find PosAdvance/docs/BUSINESS_SPECIFICATIONS -type f -name 'IVT-01 *.md'
   find PosAdvance/docs/BUSINESS_SPECIFICATIONS -type f -name 'INV-01 *.md'
   ```
3. Chỉ đọc [CHANGELOG](CHANGELOG.md) và checkpoint khi cần truy vết. Bản export và report không phải bằng chứng build/test/runtime. Các UC hiện hành có thể ở trạng thái cần review hoặc có chi tiết kỹ thuật đề xuất.

## Quản lý người dùng

[Trang tổng quan](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md)

| Modular | Mã UC | Trang | SUPERSEDED |
|---|---|---:|---|
| [Membership Member & WorkingContext](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/01%20%E2%80%94%20Membership%20Member%20%26%20WorkingContext%20432185022afc815c8d42e025a2536475.md) | MEM-01–14 | 14 | MEM-07 |
| [Invitation](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/02%20%E2%80%94%20Invitation%20432185022afc815ab1abe87281835bd7.md) | INV-01–07 | 7 | — |
| [Working Renewal](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/03%20%E2%80%94%20Working%20Renewal%20432185022afc810aa35cd8f563271794.md) | REN-01–07 | 7 | — |
| [Merchant](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/04%20%E2%80%94%20Merchant%20432185022afc81809efaf5b291580bbc.md) | MER-01–06 | 6 | — |
| [Store](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/05%20%E2%80%94%20Store%20432185022afc81ea97b6c809b64f9bf4.md) | STO-01–04 | 4 | — |
| [Group](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/06%20%E2%80%94%20Group%20432185022afc81d9b14af52d0214843e.md) | GRP-01–06 | 6 | — |
| [Authorization Role & Permission](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/07%20%E2%80%94%20Authorization%20Role%20%26%20Permission%20432185022afc81509f74c107329e6fdf.md) | AUTH-01–11 | 11 | AUTH-07 |
| [Common Workflow, Scheduler & Notification](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/08%20%E2%80%94%20Common%20Workflow%2C%20Scheduler%20%26%20Notification%20432185022afc81548bcbed6ef55c4e86.md) | COM-01–07 | 7 | — |

## Nghiệp vụ hệ thống

[Trang tổng quan](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng%20433185022afc808cbae9e177722c3778.md)

| Modular | Mã UC | Trang | SUPERSEDED |
|---|---|---:|---|
| [Modular Category](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/01%20%C2%B7%20Modular%20Category%20433185022afc817289dec631d2f884e5.md) | CAT-01–10 | 10 | — |
| [Modular Product](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/02%20%C2%B7%20Modular%20Product%20433185022afc81658667e1cdcedd4031.md) | PRD-01–06 | 6 | — |
| [Modular Price & Promotion](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/03%20%C2%B7%20Modular%20Price%20%26%20Promotion%20433185022afc81e1b036dfc45bcaafd2.md) | PRI-01–04, PRO-01–04 | 8 | — |
| [Modular Stock](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/04%20%C2%B7%20Modular%20Stock%20433185022afc81c19666e3fd68fb6649.md) | STK-01–07 | 7 | — |
| [Modular Inventory](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/05%20%C2%B7%20Modular%20Inventory%20433185022afc81e1b71edbf782a52b1f.md) | IVT-01–07 | 7 | — |
| [Modular Order](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/06%20%C2%B7%20Modular%20Order%20433185022afc81598482dfe0280b4dfa.md) | ORD-01–09 | 9 | — |
| [Finance & Payment — Phạm vi liên quan](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/07%20%C2%B7%20Finance%20%26%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan%20433185022afc8140a5c2fa31428d5310.md) | FIN-01–09 | 9 | — |
| [Modular Accounting & Tax](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/08%20%C2%B7%20Modular%20Accounting%20%26%20Tax%20433185022afc81e5be1bdd4b9e58e547.md) | ACC-01–09, TAX-01–02 | 11 | — |
| [Modular Document](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/09%20%C2%B7%20Modular%20Document%20433185022afc81718d4aed4b61502ca1.md) | DOC-01–07 | 7 | — |
| [E-Invoice — Phạm vi hóa đơn điện tử](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/10%20%C2%B7%20E-Invoice%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20h%C3%B3a%20%C4%91%C6%A1n%20%C4%91i%E1%BB%87n%20t%E1%BB%AD%20433185022afc815093fbee458271bfe2.md) | EIV-01–08 | 8 | — |

## Lịch sử và bằng chứng

- [MEM-07](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/01%20%E2%80%94%20Membership%20Member%20%26%20WorkingContext/MEM-07%20%E2%80%94%20%5BSUPERSEDED%5D%20N%C3%A2ng%20c%E1%BA%A5p%20Owner%20l%C3%AAn%20Group%20%28l%E1%BB%8B%20432185022afc813a8d55d7bcc0846f1c.md), [AUTH-07](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/07%20%E2%80%94%20Authorization%20Role%20%26%20Permission/AUTH-07%20%E2%80%94%20%5BSUPERSEDED%5D%20Chuy%E1%BB%83n%20ownership%20Role%20khi%20n%20432185022afc81a2b671d2be51a4bff3.md) chỉ giữ để truy vết. Không triển khai lại quy trình upgrade Owner hoặc chuyển ownership Role từ hai trang này.
- [Trang 00](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/00%20%E2%80%94%20Business%20Architecture%20%26%20Configuration%20Foundat%20433185022afc8177b829cebdc829d231.md) và [TL-00](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/C%C3%A1c%20ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%89nh%20s%E1%BB%ADa%20nghi%E1%BB%87p%20v%E1%BB%A5%20ch%E1%BB%89%20l%C3%A0%20giai%20%C4%91o%E1%BA%A1n/TL-00%20%E2%80%94%20Quy%E1%BA%BFt%20%C4%91%E1%BB%8Bnh%20n%E1%BB%81n%20t%E1%BA%A3ng%20%C4%91%C3%A3%20th%E1%BB%91ng%20nh%E1%BA%A5t%20433185022afc8158b4d2d29289b260a1.md), [TL-01](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/C%C3%A1c%20ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%89nh%20s%E1%BB%ADa%20nghi%E1%BB%87p%20v%E1%BB%A5%20ch%E1%BB%89%20l%C3%A0%20giai%20%C4%91o%E1%BA%A1n/TL-01%20%E2%80%94%20Setup%20Wizard%20v%C3%A0%20kh%E1%BB%9Fi%20t%E1%BA%A1o%20c%E1%BA%A5u%20tr%C3%BAc%20kinh%20doa%20433185022afc8196b2ccd8d64cbf4a79.md), [TL-02](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/C%C3%A1c%20ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%89nh%20s%E1%BB%ADa%20nghi%E1%BB%87p%20v%E1%BB%A5%20ch%E1%BB%89%20l%C3%A0%20giai%20%C4%91o%E1%BA%A1n/TL-02%20%E2%80%94%20Business%20Configuration%20%26%20View%20Resolution%20433185022afc8188a20bf57a9c4a5ae8.md), [TL-03](Ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%A9c%20n%C4%83ng/C%C3%A1c%20ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%89nh%20s%E1%BB%ADa%20nghi%E1%BB%87p%20v%E1%BB%A5%20ch%E1%BB%89%20l%C3%A0%20giai%20%C4%91o%E1%BA%A1n/TL-03%20%E2%80%94%20Category%2C%20Product%20%26%20Service%20433185022afc819294e1df1aba47b3af.md) lưu nguồn tổng hợp và trao đổi. Mở khi cần truy vết quyết định, theo đặc tả hiện hành trong Modular/UC cho implementation.
- [Checkpoint 06](../TASK_REPORTS/2026-12-10/22-35-31_CODEX_INVITATION_WORKING_CONTINUE/06_FINAL_BACKEND_INTEGRATION_2026-12-11.md) là bằng chứng source ngày 11/12. Không chứng minh source đã áp dụng delta nghiệp vụ 12/12.

## Đặc tả IAM/RBAC 13/12/2026

D01–D08 được ghi trong [Owner Decisions](OWNER_DECISIONS.md). IAM-RBAC-02 là đặc tả implementation, chưa là chứng cứ runtime.

[Hồ sơ IAM-RBAC-02](../../../../06_TASK_MANAGEMENT/TASK_REPORTS/IAM-RBAC-02/00_FINAL_HANDOVER.md)
