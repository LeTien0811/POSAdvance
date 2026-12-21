"""Kiểm quyền qua Gateway/Authorization của Java Core (nguồn cấp quyền duy nhất).

Nguyên tắc bắt buộc (DEC-15, MCS-38/46):
- Permission canonical dạng machine.*; Core Authorization là nguồn duy nhất.
- Server-to-server: danh tính dịch vụ tin cậy + actor/context gốc; không
  bao giờ tin role/tenant header do client tự khai, không đọc các header đó.
- Membership projection KHÔNG phải nguồn cấp quyền.
- Revalidate tại submit, claim/execute, Business Facts, publish và khi đọc
  kết quả nhạy cảm; thu hồi quyền thì dừng việc hoặc suppress kết quả.
- Phân biệt rõ: Core từ chối = 403 FORBIDDEN; Core không liên lạc được /
  chưa cấu hình = 503 AUTHORIZATION_UNAVAILABLE. Cả hai đều fail-closed,
  không fallback sang projection/JWT claim.

Contract HTTP là đề xuất ứng viên chờ Java Core chốt path/payload
(BLOCKED_DECISION). Chưa cấu hình thì từ chối mọi thao tác.
"""
from __future__ import annotations

import json
import urllib.error
import urllib.request
from pathlib import Path
from urllib.parse import urlencode, urlsplit
from dataclasses import dataclass, field
from typing import Protocol

from django.conf import settings
from rest_framework import status

from .errors import MachineServiceError

# Permission canonical dùng ở các bước revalidate của worker (DEC-15/24).
PERMISSION_AI_REQUEST_CREATE = "machine.ai.request.create"
PERMISSION_AI_REQUEST_EXECUTE = "machine.ai.request.execute"
PERMISSION_AI_RESULT_READ = "machine.ai.result.read"
PERMISSION_AI_RESULT_PUBLISH = "machine.ai.result.publish"
PERMISSION_JOB_EXECUTE = "machine.job.execute"


@dataclass(frozen=True)
class VerifiedContext:
    """Phạm vi đã được Authorization xác minh cho một action cụ thể."""

    subject: str
    group_id: str | None = None
    merchant_id: str | None = None
    store_id: str | None = None
    permissions: frozenset = field(default_factory=frozenset)
    is_system_actor: bool = False
    # Phiên bản WorkingContext/authorization tại thời điểm xác minh (nếu Core
    # cấp) để phát hiện context cũ; rỗng nghĩa là Core chưa cấp, không đoán.
    context_version: str = ""
    chat_delegation: str = field(default="", repr=False, compare=False)

    owner_self_review_allowed: bool = False

    def has(self, permission: str) -> bool:
        return permission in self.permissions


class AuthorizationDenied(Exception):
    """Core chủ động từ chối (403): actor không có quyền hiện thời."""


class AuthorizationUnavailable(Exception):
    """Không xác minh được với Core (503): outage/chưa cấu hình, fail-closed."""


def _parse_context(body: dict, expected_subject: str = "") -> VerifiedContext:
    """Dựng VerifiedContext từ phản hồi Core; subject lệch là từ chối 403."""
    if not isinstance(body, dict):
        raise AuthorizationUnavailable("Phản hồi Authorization không hợp lệ")
    subject = body.get("subject")
    if not isinstance(subject, str) or not subject.strip():
        raise AuthorizationUnavailable("Phản hồi Authorization thiếu subject")
    if expected_subject and subject != expected_subject:
        raise AuthorizationDenied("Subject Authorization không khớp actor gốc")
    raw_permissions = body.get("permissions")
    if not isinstance(raw_permissions, list) or any(not isinstance(p, str) for p in raw_permissions):
        raise AuthorizationUnavailable("Phản hồi Authorization thiếu permission hợp lệ")
    for key in ("groupId", "merchantId", "storeId", "chatDelegation"):
        if body.get(key) is not None and not isinstance(body[key], str):
            raise AuthorizationUnavailable("Phản hồi Authorization sai kiểu dữ liệu")
    if not isinstance(body.get("isSystemActor", False), bool):
        raise AuthorizationUnavailable("Phản hồi Authorization sai actor type")
    if not isinstance(body.get("ownerSelfReviewAllowed", False), bool):
        raise AuthorizationUnavailable("Phản hồi Authorization sai cờ tự duyệt")
    permissions = frozenset(p for p in raw_permissions if p.startswith("machine."))
    return VerifiedContext(
        subject=subject,
        group_id=body.get("groupId") or None,
        merchant_id=body.get("merchantId") or None,
        store_id=body.get("storeId") or None,
        permissions=permissions,
        is_system_actor=bool(body.get("isSystemActor")),
        context_version=str(body.get("contextVersion") or ""),
        chat_delegation=str(body.get("chatDelegation") or ""),
        owner_self_review_allowed=(body.get("isSystemActor") is True
                                   and body.get("ownerSelfReviewAllowed") is True
                                   and "machine.legal.approve" in permissions))


class CoreAuthorizationClient(Protocol):
    """Cổng kiểm quyền; implementation thật gọi Java Core server-to-server."""

    def verify(self, bearer_token: str, permission: str,
               resource_type: str = "", resource_id: str = "",
               requested_merchant_id: str | None = None) -> VerifiedContext:
        ...

    def verify_for_actor(self, actor_subject: str, permission: str,
                         resource_type: str = "", resource_id: str = "",
                         merchant_id: str | None = None,
                         group_id: str | None = None,
                         store_id: str | None = None) -> VerifiedContext:
        ...


class DenyAllCoreAuthorizationClient:
    """Mặc định khi chưa cấu hình CORE_AUTH_URL: 503, không cấp quyền giả."""

    def verify(self, bearer_token, permission, resource_type="",
               resource_id="", requested_merchant_id=None):
        raise AuthorizationUnavailable(
            "Chưa cấu hình endpoint Authorization của Java Core")

    def verify_for_actor(self, actor_subject, permission, resource_type="",
                         resource_id="", merchant_id=None, group_id=None,
                         store_id=None):
        raise AuthorizationUnavailable(
            "Chưa cấu hình endpoint Authorization của Java Core")


class HttpCoreAuthorizationClient:
    """Gọi Java Core kiểm action + resource + phạm vi chọn (nếu có).

    Đường user: chuyển tiếp bearer của actor đã xác minh JWT.
    Đường worker (verify_for_actor): không có token user còn hạn, dùng danh
    tính dịch vụ tin cậy (CORE_SERVICE_IDENTITY_TOKEN) kèm actor/context gốc
    trong payload; thiếu danh tính dịch vụ thì 503 fail-closed, tuyệt đối
    không suy quyền từ membership projection hay header client khai.
    """

    def __init__(self, url: str, timeout: float = 5.0,
                 service_token: str = ""):
        self.url = url
        self.timeout = timeout
        self.service_token = service_token
        self.selector_headers = {}

    def _post(self, bearer_token: str, payload: dict, *, url=None, selectors=False) -> dict:
        """POST kiểm quyền; không redirect bearer/proof sang host khác."""
        request = urllib.request.Request(
            url or self.url, data=json.dumps(payload).encode(),
            headers={"Content-Type": "application/json",
                     "Authorization": f"Bearer {bearer_token}",
                     **(self.selector_headers if selectors else {})},
            method="POST")
        try:
            with _private_opener().open(request, timeout=self.timeout) as response:
                return json.loads(response.read(1_048_577).decode())
        except urllib.error.HTTPError as exc:
            if exc.code in (401, 403):
                raise AuthorizationDenied(
                    "Java Core từ chối quyền hiện thời") from exc
            raise AuthorizationUnavailable(
                "Java Core Authorization không khả dụng") from exc
        except Exception as exc:  # Mạng lỗi, JSON sai: không xác minh được.
            raise AuthorizationUnavailable(
                "Không xác minh được quyền với Java Core") from exc

    def verify(self, bearer_token, permission, resource_type="",
               resource_id="", requested_merchant_id=None):
        payload = {
            "requiredPermission": permission,
            "resourceType": resource_type or None,
            "resourceId": resource_id or None,
            # Chỉ là yêu cầu chọn phạm vi; Core phải xác minh membership hiện thời.
            "requestedMerchantId": requested_merchant_id,
        }
        if (permission == PERMISSION_AI_REQUEST_CREATE and resource_type == "ai_request"
                and resource_id):
            payload["delegationMode"] = "CHAT_V1"
        return _parse_context(self._post(bearer_token, payload, selectors=True))

    def verify_for_actor(self, actor_subject, permission, resource_type="",
                         resource_id="", merchant_id=None, group_id=None,
                         store_id=None):
        if not self.service_token:
            raise AuthorizationUnavailable(
                "Chưa cấu hình danh tính dịch vụ tới Java Core")
        if not actor_subject:
            raise AuthorizationDenied("Thiếu actor gốc để revalidate")
        payload = {
            "requiredPermission": permission,
            "resourceType": resource_type or None,
            "resourceId": resource_id or None,
            # Actor/context gốc của request bền vững; Core kiểm quyền hiện
            # thời của actor này, không tin role nào do worker/client khai.
            "originalActorSubject": actor_subject,
            "requestedMerchantId": merchant_id,
            # WorkingContext bền vững của request gốc; Core phải xác minh
            # delegation + membership hiện thời của actor trong đúng
            # Group/Merchant/Store này. Service token + subject trong body
            # tự nó KHÔNG đủ để cấp quyền (Gate 02).
            "workingContext": {"groupId": group_id,
                               "merchantId": merchant_id,
                               "storeId": store_id},
            "delegationMode": "VERIFIED_BACKGROUND",
        }
        return _parse_context(self._post(self.service_token, payload),
                              expected_subject=actor_subject)


class _NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def _private_opener():
    return urllib.request.build_opener(urllib.request.ProxyHandler({}), _NoRedirect())


def _chat_service_token() -> str:
    """Short-lived confidential cloud service credential; never sent to the worker."""
    try:
        url = settings.CORE_CHAT_TOKEN_URL
        uri = urlsplit(url)
        if (uri.scheme != "https" or not uri.hostname or uri.username or uri.password
                or uri.query or uri.fragment or not settings.CORE_CHAT_CLIENT_ID):
            raise ValueError("invalid service identity configuration")
        path = Path(settings.CORE_CHAT_SECRET_FILE)
        if path.stat().st_mode & 0o077:
            raise ValueError("service secret permissions")
        secret = path.read_text().strip()
        if not secret:
            raise ValueError("missing service secret")
        body = urlencode({"grant_type": "client_credentials",
                          "client_id": settings.CORE_CHAT_CLIENT_ID,
                          "client_secret": secret,
                          "scope": PERMISSION_AI_REQUEST_EXECUTE + " " + PERMISSION_AI_RESULT_PUBLISH})
        request = urllib.request.Request(url, data=body.encode(), headers={
            "Content-Type": "application/x-www-form-urlencoded"}, method="POST")
        with _private_opener().open(request, timeout=settings.CORE_AUTH_TIMEOUT_SECONDS) as response:
            token = json.loads(response.read(65536))["access_token"]
        if not isinstance(token, str) or not token:
            raise ValueError("missing token")
        return token
    except Exception:
        raise AuthorizationUnavailable("Không lấy được danh tính cloud Machine CHAT") from None


def revalidate_chat_request(ai_request, permission: str) -> VerifiedContext:
    """Core-signed request-bound proof; service action and live actor permission are independent."""
    if permission not in (PERMISSION_AI_REQUEST_EXECUTE, PERMISSION_AI_RESULT_PUBLISH):
        raise AuthorizationDenied("CHAT continuation action not allowed")
    if not ai_request.chat_delegation:
        raise AuthorizationDenied("CHAT request lacks authenticated delegation")
    client = get_core_authorization_client()
    if not isinstance(client, HttpCoreAuthorizationClient):
        raise AuthorizationUnavailable("Core CHAT authorization unavailable")
    if not client.url.rstrip("/").endswith("/authorization"):
        raise AuthorizationUnavailable("Core authorization URL is not canonical")
    url = client.url.rstrip("/").rsplit("/", 1)[0] + "/chat-continuation"
    context = _parse_context(client._post(_chat_service_token(), {
        "requestId": str(ai_request.id), "actorSubject": ai_request.owner_subject,
        "groupId": ai_request.group_id or None, "merchantId": ai_request.merchant_id or None,
        "storeId": ai_request.store_id or None, "permission": permission,
        "delegation": ai_request.chat_delegation,
    }, url=url), expected_subject=ai_request.owner_subject)
    if context.is_system_actor or not context.has(permission):
        raise AuthorizationDenied("Core did not authorize CHAT continuation")
    return context


def get_core_authorization_client() -> CoreAuthorizationClient:
    """Chọn client theo cấu hình; thiếu cấu hình thì deny-all (503).

    CORE_SERVICE_IDENTITY_TOKEN đọc bằng getattr: tên setting là đề xuất
    cho chủ cấu hình (DEC-19), phạm vi này không sửa config/env.
    """
    if not settings.CORE_AUTH_URL:
        return DenyAllCoreAuthorizationClient()
    return HttpCoreAuthorizationClient(
        settings.CORE_AUTH_URL, settings.CORE_AUTH_TIMEOUT_SECONDS,
        getattr(settings, "CORE_SERVICE_IDENTITY_TOKEN", ""))


def _require_canonical_permission(permission: str) -> None:
    """Chỉ chấp nhận permission canonical machine.* (DEC-15/24)."""
    if not permission.startswith("machine."):
        raise MachineServiceError(
            "FORBIDDEN", "Permission không thuộc miền machine.*.",
            status.HTTP_403_FORBIDDEN)


def require_permission(request, permission: str, resource_type: str = "",
                       resource_id: str = "",
                       requested_merchant_id: str | None = None) -> VerifiedContext:
    """Kiểm quyền cho view: Core deny -> 403, Core outage -> 503.

    Chỉ dùng danh tính JWT đã xác minh; mọi header role/tenant client tự
    khai đều bị bỏ qua hoàn toàn.
    """
    _require_canonical_permission(permission)
    principal = getattr(request, "user", None)
    token = getattr(principal, "bearer_token", "") or ""
    subject = getattr(principal, "subject", "") or ""
    if not token or not subject:
        raise MachineServiceError(
            "AUTH_REQUIRED", "Cần đăng nhập để thực hiện thao tác này.",
            status.HTTP_401_UNAUTHORIZED)
    try:
        client = get_core_authorization_client()
        if isinstance(client, HttpCoreAuthorizationClient):
            # Selectors are not authority; Core resolves them against the verified user JWT.
            headers = getattr(request, "headers", {})
            client.selector_headers = {name: headers[name] for name in
                ("X-Membership-Domain", "X-Membership-Id", "X-Merchant-Id", "X-Store-Id")
                if headers.get(name)}
        context = client.verify(
            token, permission, resource_type, resource_id, requested_merchant_id)
    except AuthorizationDenied as exc:
        raise MachineServiceError(
            "FORBIDDEN", "Không có quyền thực hiện thao tác này.",
            status.HTTP_403_FORBIDDEN) from exc
    except AuthorizationUnavailable as exc:
        raise MachineServiceError(
            "AUTHORIZATION_UNAVAILABLE",
            "Không xác minh được quyền; thao tác bị từ chối (fail-closed).",
            status.HTTP_503_SERVICE_UNAVAILABLE) from exc
    if context.subject != subject:
        raise MachineServiceError(
            "FORBIDDEN", "Ngữ cảnh quyền không khớp danh tính đăng nhập.",
            status.HTTP_403_FORBIDDEN)
    if not context.has(permission):
        raise MachineServiceError(
            "FORBIDDEN", "Thiếu quyền yêu cầu cho thao tác này.",
            status.HTTP_403_FORBIDDEN)
    return context


def revalidate_actor_permission(actor_subject: str, permission: str,
                                resource_type: str = "", resource_id: str = "",
                                merchant_id: str | None = None,
                                group_id: str | None = None,
                                store_id: str | None = None,
                                client: CoreAuthorizationClient | None = None
                                ) -> VerifiedContext:
    """Revalidate quyền actor gốc ở bước worker (claim/execute/publish...).

    Ném AuthorizationDenied (403, thu hồi quyền: dừng/suppress) hoặc
    AuthorizationUnavailable (503, outage: không chạy, chờ retry) để caller
    phân biệt; không bao giờ fallback sang projection.
    """
    _require_canonical_permission(permission)
    context = (client or get_core_authorization_client()).verify_for_actor(
        actor_subject, permission, resource_type, resource_id, merchant_id,
        group_id, store_id)
    if not context.has(permission):
        raise AuthorizationDenied("Actor gốc không còn quyền yêu cầu")
    if merchant_id and context.merchant_id != merchant_id:
        raise AuthorizationDenied("Phạm vi merchant đã thay đổi hoặc bị thu hồi")
    if group_id and context.group_id != group_id:
        raise AuthorizationDenied("Phạm vi group đã thay đổi hoặc bị thu hồi")
    if store_id and context.store_id != store_id:
        raise AuthorizationDenied("Phạm vi store đã thay đổi hoặc bị thu hồi")
    return context


@dataclass(frozen=True)
class WorkerIdentity:
    """Danh tính worker local đã xác minh (service account Keycloak)."""

    subject: str
    client_id: str
    capabilities: frozenset = field(default_factory=frozenset)


def require_worker_identity(request, capability: str = "") -> WorkerIdentity:
    """Ràng buộc JWT đã xác minh với đúng cặp client và subject của worker."""
    principal = getattr(request, "user", None)
    claims = getattr(principal, "claims", None)
    subject = getattr(principal, "subject", None)
    if not isinstance(subject, str) or not subject or not isinstance(claims, dict):
        raise MachineServiceError(
            "AUTH_REQUIRED", "Worker cần danh tính dịch vụ đã xác minh.",
            status.HTTP_401_UNAUTHORIZED)
    identities = settings.WORKER_SERVICE_IDENTITIES
    if (not isinstance(identities, dict) or not identities
            or any(not isinstance(value, str) or not value.strip()
                   for value in identities.values())):
        raise MachineServiceError(
            "WORKER_IDENTITY_NOT_CONFIGURED",
            "Chưa cấu hình danh tính worker; từ chối fail-closed.",
            status.HTTP_503_SERVICE_UNAVAILABLE)
    client_id = claims.get("azp")
    if not isinstance(client_id, str) or identities.get(client_id) != subject:
        raise MachineServiceError(
            "FORBIDDEN", "Danh tính này không phải worker được phép.",
            status.HTTP_403_FORBIDDEN)
    scope = claims.get("scope")
    scopes = frozenset(scope.split()) if isinstance(scope, str) else frozenset()
    if capability and capability not in scopes:
        raise MachineServiceError(
            "FORBIDDEN", "Worker thiếu capability cho thao tác này.",
            status.HTTP_403_FORBIDDEN)
    return WorkerIdentity(subject=subject, client_id=client_id,
                          capabilities=scopes)


def scope_allows(context: VerifiedContext, group_id, merchant_id, store_id) -> bool:
    """Đối chiếu từng cấp của tài nguyên với phạm vi đã xác minh."""
    if group_id and group_id != context.group_id:
        return False
    if merchant_id and merchant_id != context.merchant_id:
        return False
    if store_id and store_id != context.store_id:
        # Quyền cấp Merchant được xác minh bao phủ các Store thuộc Merchant đó.
        return bool(merchant_id and not context.store_id)
    return bool(group_id or merchant_id or store_id or context.is_system_actor)


def owned_scope_filters(context: VerifiedContext) -> dict:
    """Lọc tài nguyên cá nhân theo phạm vi trước khi phân trang."""
    filters = {
        "owner_subject": context.subject,
        "group_id__in": ["", context.group_id] if context.group_id else [""],
        "merchant_id__in": ["", context.merchant_id] if context.merchant_id else [""],
    }
    if context.store_id or not context.merchant_id:
        filters["store_id__in"] = ["", context.store_id] if context.store_id else [""]
    return filters
