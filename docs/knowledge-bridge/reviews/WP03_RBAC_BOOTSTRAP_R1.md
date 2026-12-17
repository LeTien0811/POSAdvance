# WP-03-RBAC-FINAL — bootstrap slice R1
Baseline: 48bb348dcb17756ac114e6ebeb075f39fa8e617e. Status: IMPLEMENTED_PARTIAL / NOT_RUN.
Owner approved comprehensive reconciliation; this slice is not an acceptance of the full RBAC matrix.
Evidence: LOC04 QA_02 lacked Group Owner and both Group permissions; temporary seed enabled Setup Wizard; Category GET then returned 403. Category/Product controllers used umbrella grants while ViewActionCatalogue projected canonical READ/CREATE as legacy UI actions. The migration uses the original IAM-RBAC-04 stable role identifier and orphan checks, four original Group/overview baseline permissions and two already enforced legacy management permissions explicitly present in GRADUATION-10. Newly inserted owner-only baseline codes remain unclassified for delegation. The operational allowlist is explicit and checks existing V5_83/84/85/98/102 classification/scope. No changes to prior migrations, other roles, inactive grants, system/service/AI permissions or capability state.
## Verification
- On fresh isolated DB apply Flyway through V5.112; check Group Owner and mandatory Group grants; repeat the seed SQL only inside a transaction on a disposable fixture and verify no duplicate links.
- On a copy of QA_02 verify existing GROUP_OWNER role ID and working context are preserved. Do not use Flyway clean/repair/reset. Review migration notices for unresolved codes.
- Run mvn test -Dtest=CanonicalCatalogEndpointPermissionTest,CategoryControllerSortTest,CategoryScopeSecurityTest,AuthoritativeMembershipRbacTest,MerchantBusinessViewsTest.
- UAT as verified Group Owner in Merchant context: categories list/read/create and products list/read/create; status changes still require legacy explicit management grants. Negative tests: read-only and create-only grants must not authorize unrelated writes, adoption or other tenant access.
## Residual (not complete)
- Endpoint-specific status transitions and transactional enforcement; avoid aliasing UPDATE to protected deactivate/delete.
- Remaining catalogue vs runtime consumers (Price/Promotion, Role/Staff/Store, POS/Order/Receipt/Returns, Inventory/Stock, Finance/Accounting/Tax, Customer/Supplier), precise canonical grant matrix including own-vs-store-vs-merchant and protected workflow actions.
- System role seed, DATA-01 and GRADUATION-09 actual local deployment files, full existing QA_02 inventory/assignment evidence, fresh/upgrade PostgreSQL tests, FE View/Action and 403/409 messaging. Local deployment files are not accessible through GitHub; do not pretend verified or run old GRADUATION-10 wholesale.
- No tests executed by ChatGPT; no merge or deployment. Complete on isolated working branch before acceptance.
