# WP03 R3 — Consumer evidence, business role templates, reference catalogue
Parent c11aa8223d9d8594544e4fbdb65d9fdc9f55de5c. Owner requests consumer-first authorization and more system-owned business templates/reference data. Status IMPLEMENTED_PARTIAL / NOT_RUN.

## Evidence matrix (verified slice, not entire system)
| Screen/operation | Actual FE/Backend consumer | Canonical/legacy permission | Scope | R3 |
|---|---|---|---|---|
| Category read | dashboard.navigation.ts / CategoryController.search | CATEGORY_READ / CATEGORY_CATALOG | MERCHANT | R1 guard; SYSTEM initial categories in merchant list |
| Category create/adopt | CategoryController.create/useInitialCategory | CATEGORY_CREATE / CATEGORY_ADOPTION | MERCHANT | Existing exact codes |
| Product list | product-management-query.service.ts GET /api/v1/pricing-management/prices and /matrix; PricingManagementController | PRICING_READ / PRICE_CATALOG | MERCHANT | Add read alias at consumer; no mutation alias |
| Product read/create | ProductController.list/detail/create | PRODUCT_READ / PRODUCT_CREATE | MERCHANT | R1 guard |
| Product templates | product-templates.page.ts calls category service and template service; ProductTemplateController.list/adopt | CATEGORY_READ, PRODUCT_READ; PRODUCT_ADOPTION for adopt | MERCHANT | Read only alias; adopt stays separate |
| Pricing history | PriceHistoryController GET and PricingManagementController GET | PRICING_READ / PRICE_CATALOG | MERCHANT | Read-only alias |
| Promotion list/detail | PromotionController GET | PROMOTION_READ / PROMOTION_CATALOG | MERCHANT | Read-only alias |
| Supplier | SupplierController GET/POST | SUPPLIER_DIRECTORY/OPERATION | MERCHANT | Existing exact code |
| Customer | CustomerController lookup/resolve | CUSTOMER_DIRECTORY/OPERATION | MERCHANT | Existing exact code; service UAT pending |
| Accounting report/reconciliation | AccountingReadController / PostingObligationController GET | ACCOUNTING_REPORT / ACCOUNTING_RECONCILIATION | MERCHANT | No posting retry |
| POS order create/own lookup | POS_ACCESS_POLICY ORDER_CREATE, OrderController and OwnOrderReadController | ORDER_CREATE / ORDER_READ_OWN | STORE | No payment confirmation, no broad read |
| Inventory balance | InventoryBalanceController / InventoryBalanceService / InventoryBalanceResponse | INVENTORY_OVERVIEW | STORE | OPEN: returns averageUnitCost; do NOT alias INVENTORY_READ until cost and Store scope checked |
| Stock count | StockTakeController GET and POST | STOCK_DOCUMENT_HISTORY and STOCKTAKE_MANAGEMENT | STORE | OPEN: history classification/delegation and workflow checks |
| All other menu/action/endpoint combinations | dashboard.navigation.ts, permissions.ts, ViewActionCatalogue.java and actual consumers | per-code | per scope | OPEN; no inference from constant alone |

FE permission aliases are documented in permissions.ts; ViewActionCatalogue is projection, not authorization. New templates only grant explicitly listed ACTIVE REDELEGABLE permissions with exact scope, no protected/system/worker rights. Six new templates (existing five untouched): PRESET_CATALOG_ADOPTION, PRESET_PRICE_VIEWER, PRESET_SUPPLIER_OPERATOR, PRESET_CUSTOMER_OPERATOR, PRESET_LEDGER_VIEWER, PRESET_SALES_CLERK. They are SYSTEM-owned initial Business Roles, not System Role; no automatic staff assignment or mutation of copied roles. UI workflows, copy and runtime UAT are required. Supplier/Customer may be embedded workflows, not guaranteed standalone menu.

## Reference data
V4.0 originally seeds 10 SYSTEM categories in catalog_schema.product_categories and 41 product templates. V5.7 moved templates to product_schema; V5.61 creates category_schema.categories, and CategoryRepository reads the latter. V5.115 migrates the ten explicit V4.0 SYSTEM IDs into canonical Category table if absent, never overwrites existing rows, then adds four categories and twelve generic goods/food reference templates. Existing IDs and adoption links preserved. No price, VAT, SKU, barcode, stock, tenant Product or fake transaction. New business activity codes are existing FOOD_BEVERAGE and RETAIL_SALES (not the unverified RETAIL_GROCERY subdivisions from V5.99). Expected on pristine baseline: 14 system categories, 53 published templates if all relevant categories active. Actual DB count to verify; inactive data remains inactive.
## Gates
- Run targeted test CanonicalReadConsumerContractTest and existing R1/R2 tests. No compile or runtime test run here.
- V5.114/115 dry run on isolated DB, fresh migration from empty fixture, upgrade on copy, idempotency, same-ID/code conflict and inactive-link negative tests; verify canonical category IDs resolve for existing templates.
- UAT as Owner: category list, product list, pricing, template filters/adoption. As copied role: positive and negative exact endpoint tests, Store/tenant isolation; verify UI gates. Do not claim all RBAC reconciled.
- Inventory average cost and Store scope, role/permission consumers, order/finance/stock/AI/sensitive permissions, all remaining routes and button gates and frontend messaging still OPEN. Do not grant a permission merely because a menu exists. No changes to V5.112/113 or production. 

## R3 startup correction
LOC04 startup confirmed V5.114 was reached, then V5.115 failed SQLState 23514 on FOOD_BEVERAGE and rolled back. V5.104 CHECK ck_product_templates_business_activity accepts FNB and other industry codes (or NULL); V5.107 validates it. Category registry and template industry code namespaces are distinct. Preserve category FOOD_BEVERAGE/RETAIL_SALES, seed nine food-service templates as FNB and three cross-industry packaging templates as NULL. Correct V5.115 only on this unmerged candidate before successful application; if another DB already applied original V5.115, stop and reconcile, do not repair checksum. V5.112–114 and constraints untouched. Runtime verification pending.
