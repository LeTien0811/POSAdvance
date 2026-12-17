# WP-AI-01 — authenticated business CHAT transport

Source candidate; isolated worker unit tests executed (see evidence below). Full build, database tests and integration UAT NOT_RUN. Common baseline 437970c, port 6967ae9. No deployment or merge. Java Core changes owned by Platform; this branch has only the consuming contract.

## Scope
Plain CHAT (not RAG, public AI, business data or multi-turn context). Core issues a short-lived signed request-bound proof after live user authorization; cloud Machine uses a separate confidential service identity, validates the same actor context and current create permission at claim and publish. No JWT is persisted or forwarded to Ollama. SERVICE_ONLY classifications unchanged.

## Required configuration and deployment gates
- Core: machine.chat.delegation-secret (base64url random >=32 bytes, Core only), machine.chat.service-client-id, machine.chat.service-subject, machine.chat.service-audience, machine.chat.delegation-ttl-seconds (at least the configured CHAT request deadline, default 900 seconds; keep short).
- Machine: CORE_AUTH_URL ending /api/v1/internal/machine/authorization; CORE_CHAT_TOKEN_URL HTTPS, CORE_CHAT_CLIENT_ID, CORE_CHAT_SECRET_FILE (0600), client credentials scopes machine.ai.request.execute and machine.ai.result.publish. Separate from Fedora worker identity. Existing JWT issuer/audience and worker identity settings remain mandatory.
- Gateway: app.machine.chat.enabled=true and gateway.machine-uri (private Machine URI). Authenticated same-origin BFF TokenRelay, CSRF remains enforced, verify actual routing/issuer/audience in deployed profile. app.worker.enabled and worker identity/ingress separately configured as already documented. Keep internal routes private.
- Merchant Angular: NG_APP_MACHINE_SERVICE_URL=same-origin. Required permissions from existing catalog: machine.availability.read, machine.ai.request.create/read/cancel, machine.ai.result.read, and for conversations machine.conversation.create/read/use/message.create. No grant changes.
- Apply additive Django migration 0002_chat_result_and_delegation after review/backup; existing standalone results with no persisted answer cannot be reconstructed. Legacy queued CHAT without a valid proof fails closed.
- Supervise cloud process: python manage.py maintain_chat_requests --loop. It settles deadlines and expired leases independently of laptop; do not omit this process. Existing worker starts with its normal secret/lock/private HTTPS configuration.
- Existing Ollama context/output limit remains unchanged in this WP; truncated output is now reported as failure, not success. Tune runtime profiles in WP-AI-06.
- System actors are intentionally not delegated by this business CHAT contract; public and system chat are not accepted as completed scope.

## Verification
1. Build Java Core and Gateway, Angular Merchant. Run existing tests plus MachineChatDelegationServiceTest and MachineAuthorizationControllerTest.
2. On isolated PostgreSQL/pgvector run Django migrate, check, and python manage.py test apps.ai_orchestration apps.common apps.conversation apps.inference_runtime.
3. Sign in as authorized business actor, submit standalone CHAT and a conversation CHAT. Verify 202 -> GPU_READY -> GPU_RUNNING -> COMPLETED -> nonempty result; exactly one USER/ASSISTANT per conversation request, duplicate key returns same request.
4. Verify real Keycloak user JWT -> BFF -> Machine -> Core -> signed proof -> service identity -> claim/publish -> local Ollama. No direct DB/Kafka from laptop. Revoke permission/change working context before claim and publish; no answer released. Wrong scope/identity/signature/request ID denied. Check CSRF and internal URL denial.
5. Cancel queued and running jobs; model error/truncated output, stale lease, worker offline and deadline; restart maintenance and reconnect Merchant page without resubmitting. Confirm stored results/history still readable offline and unrelated POS available.
6. No release acceptance before actual runtime evidence. Full history pagination, context-aware prompts and legal RAG remain follow-up.

## Review hardening and remaining gates
- External worker admission accepts CHAT only, with READY GPU/BOTH worker and advertised CHAT task.
- Repeated CANCEL_REQUESTED does not release the generation slot before fenced acknowledgement or expiry; NEEDS_REVIEW is terminal. Same fenced result/error replay acknowledges saved state without republishing content. Result hash is required on worker HTTP API. Worker retries the identical payload on transient result transport failures (bounded three attempts); lease expiry remains the recovery path after exhaustion.
- CHAT user turn has a request-linked reserved message key; CHAT conversations require exact actor scope. Poll/read result and history must continue using live authorization.
- UI refreshes availability periodically; conversation and message loads have independent generations, stale messages suppressed; transient result GET retry does not re-submit.
- Platform dependency: confirm signed CHAT_V1 proof response and /api/v1/internal/machine/chat-continuation, exact scope and user create permission revalidation. Distinguish actor denial from invalid service configuration (currently Core HTTP 401/403 treated as denial; confirm stable error contract before release). Validate TokenRelay audience and Core transport over approved private network/TLS.
- Offline admission remains subject to Owner policy DEC-16.1: existing Portal blocks new submits during OFFLINE/SLEEPING/MAINTENANCE, direct API accepts bounded durable jobs; do not claim policy approved until Owner resolves this difference. Queue timeout, quota, retry ceilings are candidate defaults (DEC-19). No changes to Core or shared capability catalog.
- Runtime evidence: verify 202 and exact USER/ASSISTANT linkage, repeated cancel, NEEDS_REVIEW terminal, stale fences, model output hash, lost result ACK replay, authorization outage and revocation, cross-context history denial, retry after transient result GET, availability recovery and page teardown. Confirm Kafka relay/consumer operation separately: durable CHAT claim is independent of Kafka, no Kafka E2E asserted.

## Local and integrated UAT handover (not executed)
Run on isolated test database and test identities only, after reviewing Platform contract and environment. Do not place secrets in Git, frontend environment, logs or worker payload.
- Cloud Machine: install requirements in isolated virtualenv, configure private PostgreSQL/pgvector, Keycloak issuer/audience/JWKS, Core URL/service credential file, worker identity mapping. Run python manage.py check; python manage.py makemigrations --check --dry-run; python manage.py migrate; python manage.py test apps.ai_orchestration apps.common apps.conversation apps.inference_runtime. Then run the existing approved WSGI/ASGI service and supervise maintain_chat_requests --loop independently.
- Fedora Worker: set HYBRID_WORKER_URL (HTTPS .../worker/v1), HYBRID_WORKER_TOKEN_URL (HTTPS Keycloak token endpoint), HYBRID_WORKER_CLIENT_ID, HYBRID_WORKER_SECRET_FILE (0600), HYBRID_WORKER_LOCK (private path), HYBRID_OLLAMA_URL=http://127.0.0.1:11434, HYBRID_OLLAMA_MODEL (installed exact tag). Run python -m worker.hybrid_chat from ai-rag-service. Worker does not receive Core proof, database or Kafka credentials.
- Gateway/Portal: verify conditional CHAT route enablement with existing Worker ingress, same-origin BFF, CSRF, TokenRelay user audience and authorized context headers. No changes to SecurityConfig or Core in this branch.
- Acceptance matrix: authorized standalone/conversation result; exact result hash; idempotency conflict; repeat cancellation; completion after lease expiry rejected; stale fence rejected; model failure and truncated result; retry same result after lost ACK; proof missing/wrong context; authorization denial vs outage; offline queue expiry; Kafka ACK failure; reconnect without duplicate POST; workspace switch during message/result load; revoked session clears displayed CHAT. Record actual branch/HEAD, trace IDs, state/version transitions and redacted logs; no JWT/proof/prompt/secret dumps.
- Known limit: full history pagination and multi-tab selection beyond the latest recovered CHAT remain follow-up. Model token budget/quality, RAG, public assistant and multi-turn context are not accepted in this WP.


## Isolated worker regression evidence
- Parent: d6d972a96eadafa7696efe6d048221702b661446. The original two files were reconstructed from GitHub file content and git hash-object verified against their exact blobs before execution.
- Python 3.13, standard library unittest, isolated environment with mocked Cloud and Ollama boundaries. Original 4 tests PASS (0.044 s).
- Added seven lifecycle cases. Before patch: 11 tests, 2 errors (malformed model response AttributeError and unavailable local Ollama OSError instead of DEGRADED heartbeat).
- After patch: 11 tests PASS (0.160 s). Executed command from the isolated source root: python -m unittest -v apps.common.test_hybrid_worker.
- Tested worker blob: b727dd1fef2f0c0250eb6d07ec540732a62c697e. Tested test-suite blob: 7a29ef60ef920ef411932e8c8e50c47751880c0f.
- This is WORKER_UNIT_TEST_PASS only, not integrated system TEST_PASS. Full repository clone blocked by DNS in the execution environment; Django, DRF, psycopg and pgvector unavailable there. No real Keycloak, PostgreSQL, Kafka, Gateway or Ollama integration exercised. Platform/mobile/integration branches not modified.
