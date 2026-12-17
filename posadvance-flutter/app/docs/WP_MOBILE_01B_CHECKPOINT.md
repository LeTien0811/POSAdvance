# WP-MOBILE-01B — checkpoint B01/B02
Baseline 437970c; parent fe1c19d. Owner approved Authentication/Workspace workstream.
Source-only checkpoint. Test execution NOT_RUN. No Java, shared contract, migration or deployment changes.

## Implemented (unverified)
- Central API request epoch, serialized cookie writes/clear, stale responses rejected before cookie and 401 handling; all mutation methods share CSRF bootstrap.
- Authentication callback-bound code, pending state cleanup, failed bootstrap cleanup.
- Stable MobileApi instance, UI session invalidation subscription, logout navigation reset.
- Regression tests for late cookie, stale 401 and context change during CSRF bootstrap.

## Platform handover / contract verification
- MOB-DEP-01: Gateway public routes for Core MobileMe and WorkspaceViews. Core MobileSessionController maps GET /api/v1/mobile/me and POST /api/v1/mobile/me/working-context; Flutter uses /api/v1/me and /api/v1/me/working-context. Gateway application route config is absent from the inspected tracked tree. Platform must provide effective runtime routes/rewrite and response fixtures. No assumed URL change in this checkpoint.
- MOB-DEP-02: Group/Merchant/Store directory, selected membership and explicit target headers. WorkspaceViewController returns current identity, stores and views, not a complete group/merchant directory. Reconcile existing IAM directory APIs and web workspace coordinator before deciding missing endpoints. Core switch validates actor target, not arbitrary body IDs. Need verified full target identity, zero-store merchant and group-only cases, no fake merchant. Coordinate with Platform/Integration Lead; no new contract adopted.
- MOB-DEP-03: effective capabilities/action projection. WorkspaceViews includes view/action and identity; determine existing capability/readiness contract and verify target projection before enabling actions. No inferred permissions from role labels.

## Remaining Mobile work
Full workspace selection coordinator, /authorization/views synchronization, route-level action checks, business request blocking while context changes, app-level workspace and auth regressions, Android UAT. Epoch guard does not cancel mutations already transmitted. Server authorization remains mandatory. In-memory BFF session remains; no token persistence added. Review GET redirects and explicit CSRF bootstrap route in next contract checkpoint.
