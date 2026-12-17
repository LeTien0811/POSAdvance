# Open findings — reverify against latest source
Prior review at 168e30692488e6b63df8f22b088ccda798474912; latest 2a560ab0b88c9d72f08b9225052c04832e0431eb claims corrections, not yet independently verified. All below are historical confirmed findings or outstanding checks, not claims of persistence at latest HEAD.

| ID | Severity | Historical evidence / required recheck |
|---|---|---|
| ICR-B01-001 | P0 | AuthorizationFacade constructor requestedStoreId out of scope; ensureLoaded ignored target. Verify compile/target headers. |
| ICR-B01-002 | P0 | Partial coordinator; recursive loads/guard/refresh/supersession lifecycle. Test deferred responses, Group/Merchant/Store and zero-store. |
| ICR-B02-001 | P0 | ViewActionCatalogue maps create and confirm to POS_OPERATION; distinguish entry and operation. Confirm-only denied create. |
| ICR-B03-001 | P0 review | PricingManagementController dedicated POS DTO and PosService mapping; verify store availability, typed units, pagination, checkout. |
| ICR-B04-001 | P0 | OrderServiceImpl isOwnOrderOnly inferred from payment grants; summary path lacked own filter. Explicit own read policy and compatibility review. |
| ICR-B04-002 | P1 | OrderCreatePage still used listAccounts, new pos-cash-accounts not wired. Verify minimal authorized lookup. |
| ICR-B05-001 | P0 | RoleManagement template referenced removed resourceLabels; verify shared labels and build. |
| ICR-B06-001 | P1 | BusinessPage create Merchant integration partial; DTO/idempotency/readiness/cache and unsupported KPIs require review. |
| ICR-B07-001 | P0 | Group role DTO/UI models inconsistent; verify entire backend grant/assignment lifecycle. |

Also retain prior release risks: Finance effective capability enforcement, MoneyAccount store scope, migration compatibility (V5_85/V5_109), refund/debt/returns, checkout and tenant isolation. Negative security UAT ambiguous, no exploit established. Use [ICR-V2](../governance/INDEPENDENT_CODE_REVIEW_V2.md) full finding format for new reviews.
