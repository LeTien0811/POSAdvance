# Owner decision register — selected effective rules
Sources: [DEC-V2](https://app.notion.com/p/434185022afc81758b88df84bc065445), [DEC-ORD/ARCH](https://app.notion.com/p/437185022afc81059658db3a88b72083), latest Owner conversation 2026-12-17.
Not an exhaustive register; consult Notion for full decision text and unlisted IDs.

## Approved latest QA decisions (conversation)
| ID | Binding decision |
|---|---|
| DEC-QA-10 | Cashier default read scope is own orders only, creator identity verified; broad administrative read is independent of payment authority. |
| DEC-QA-11 | Group Owner manages child Merchants through Group Membership, no redundant automatic Merchant Owner membership. |
| DEC-QA-12 | Create Merchant without initial Store; zero-Store Merchant is valid management workspace. |
| DEC-QA-13 | Inherit Group capability selection; verify each Merchant readiness independently. |
| DEC-QA-14 | Custom GROUP roles permitted subject to backend grant ceiling. |
| DEC-QA-15 | Merchant unlink/transfer between Groups designed separately, excluded from current batch. |
| DEC-QA-16 | Frontend permission metadata first; no label metadata migration this batch. |
| DEC-QA-17 | Dedicated operational POS product/price API, minimal DTO. |

## Existing approved decisions relevant to review
- DEC-V2-02: one permission catalogue; system roles vs system-owned business presets distinct; backend View/Action projection. DEC-V2-05: Group-first onboarding supersedes legacy upgrade as new onboarding. DEC-V2-06/21: separate system/business authority, no fake tenant.
- DEC-V2-07: product, exactly one category, initial price and tax selection atomic; SKU/barcode optional, unique per Merchant when present; canonical units and accounting classification separate from category.
- DEC-V2-08: default listed price VAT-inclusive; explicit pre-tax basis supported; preserve snapshots; multiple pricebooks with consistent tax handling.
- DEC-ARCH-08–12: Store activity subset; Group aggregates activities; Group selects capabilities, child scopes configure; activity suggests only; guard disable/narrow against obligations.
- DEC-ORD-02/07/11: own vs broad read/assignee projections; subject identity; baseline operational rights only via validated policy; no administrative catalogue overgrant. Earlier literal action labels are not evidence of canonical grant semantics.
- DEC-ORD-03/04/05: money movement on confirmed actual receipt/disbursement, order/payment/service/debt obligations independent, service tasks per item.
- DEC-ORD-06/12: real work queues, timezone/business date, today + carryover; no automatic midnight completion/cancellation.
- DEC-ORD-14–21: shift requirement, explicit exemption, manager opens/closes and counts, deadline/audit, outside-shift business operations blocked, manual override permission/limit/reason/approval, no default stacking auto and coupon on same target, shift is not HR/payroll.

## Not yet approved as implementation
Adaptive single-store/multi-chain workspace design, exact aggregation API contracts, role migration strategy, transfer/unlink lifecycle. User discussed hierarchy and dashboard needs; design review remains required. Do not treat suggested routes/DTOs as verified existing APIs.
