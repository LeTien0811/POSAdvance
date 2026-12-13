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

    def has(self, permission: str) -> bool:
        return permission in self.permissions


class AuthorizationDenied(Exception):
    """Core chủ động từ chối (403): actor không có quyền hiện thời."""


class AuthorizationUnavailable(Exception):
    """Không xác minh được với Core (503): outage/chưa cấu hình, fail-closed."""


def _parse_context(body: dict, expected_subject: str = "") -> VerifiedContext:
    """Dựng VerifiedContext từ phản hồi Core; subject lệch là từ chối 403."""
    subject = str(body.get("subject") or "")
    if not subject:
        raise AuthorizationUnavailable("Phản hồi Authorization thiếu subject")
    if expected_subject and subject != expected_subject:
        raise AuthorizationDenied("Subject Authorization không khớp actor gốc")
    permissions = frozenset(
        str(item) for item in (body.get("permissions") or [])
        if str(item).startswith("machine."))
    return VerifiedContext(
        subject=subject,
        group_id=body.get("groupId") or None,
        merchant_id=body.get("merchantId") or None,
        store_id=body.get("storeId") or None,
        permissions=permissions,
        is_system_actor=bool(body.get("isSystemActor")),
        context_version=str(body.get("contextVersion") or ""))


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

    def _post(self, bearer_token: str, payload: dict) -> dict:
        """POST kiểm quyền; 401/403 là deny, lỗi còn lại là unavailable."""
        request = urllib.request.Request(
            self.url, data=json.dumps(payload).encode(),
            headers={"Content-Type": "application/json",
                     "Authorization": f"Bearer {bearer_token}"},
            method="POST")
        try:
            with urllib.request.urlopen(request, timeout=self.timeout) as response:
                return json.loads(response.read().decode())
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
        return _parse_context(self._post(bearer_token, payload))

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
        context = get_core_authorization_client().verify(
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


def _allowed_worker_client_ids() -> set:
    """Allowlist client worker từ cấu hình; rỗng nghĩa là chưa cho worker nào."""
    raw = getattr(settings, "WORKER_CLIENT_IDS", "")
    if isinstance(raw, (list, tuple, set)):
        return {str(item).strip() for item in raw if str(item).strip()}
    return {item.strip() for item in str(raw).split(",") if item.strip()}


def require_worker_identity(request, capability: str = "") -> WorkerIdentity:
    """Xác minh worker pull/claim/heartbeat/result (DEC-16).

    Chỉ tin JWT service-account đã xác minh chữ ký (authentication.py) có
    azp/client_id nằm trong allowlist cấu hình; không tin header worker/role
    client khai. Chưa cấu hình allowlist thì 503 fail-closed.
    """
    principal = getattr(request, "user", None)
    claims = getattr(principal, "claims", None) or {}
    subject = getattr(principal, "subject", "") or ""
    if not subject:
        raise MachineServiceError(
            "AUTH_REQUIRED", "Worker cần danh tính dịch vụ đã xác minh.",
            status.HTTP_401_UNAUTHORIZED)
    allowed = _allowed_worker_client_ids()
    if not allowed:
        raise MachineServiceError(
            "WORKER_IDENTITY_NOT_CONFIGURED",
            "Chưa cấu hình allowlist danh tính worker; từ chối fail-closed.",
            status.HTTP_503_SERVICE_UNAVAILABLE)
    client_id = str(claims.get("azp") or claims.get("client_id") or "")
    if client_id not in allowed:
        raise MachineServiceError(
            "FORBIDDEN", "Danh tính này không phải worker được phép.",
            status.HTTP_403_FORBIDDEN)
    scopes = frozenset(str(claims.get("scope") or "").split())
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
