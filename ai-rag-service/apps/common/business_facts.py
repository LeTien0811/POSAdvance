"""Business Facts qua Core API có phạm vi (DEC-15/20, MCS-24/33).

Machine Service không đọc DB nghiệp vụ và không tự tính số chính thức:
số liệu lấy từ Core API bằng danh tính dịch vụ tin cậy + actor gốc, kèm
provenance và ngày hiệu lực. Thiếu dữ liệu là MISSING (value=None),
tuyệt đối không biến thành 0. Chưa cấu hình endpoint/danh tính dịch vụ
thì fail-closed 503, không bịa số.
"""
from __future__ import annotations

import json
import urllib.error
import urllib.request
from dataclasses import dataclass
from typing import Protocol

from django.conf import settings

from .authorization import VerifiedContext
from .errors import MachineServiceError

PERMISSION_BUSINESS_FACTS_READ = "machine.business_facts.read"


@dataclass(frozen=True)
class BusinessFact:
    """Một số liệu nghiệp vụ kèm nguồn gốc; value=None nghĩa là thiếu."""

    key: str
    value: str | None  # Chuỗi thập phân từ Core, không float cho tiền.
    unit: str = ""
    currency: str = ""
    as_of: str = ""  # Ngày hiệu lực ISO do Core cấp.
    source: str = ""  # Provenance: module/báo cáo nguồn của Core.
    status: str = "PRESENT"  # PRESENT | MISSING

    @property
    def is_missing(self) -> bool:
        return self.status == "MISSING" or self.value is None

    def to_payload(self) -> dict:
        """DTO giữ nguyên thiếu dữ liệu, không điền 0."""
        return {"key": self.key, "value": self.value, "unit": self.unit,
                "currency": self.currency, "asOf": self.as_of or None,
                "source": self.source or None, "status": self.status}


def _unavailable(detail: str) -> MachineServiceError:
    """503: không lấy được Business Facts, caller phải abstain/chờ, không đoán."""
    return MachineServiceError("BUSINESS_FACTS_UNAVAILABLE", detail,
                               http_status=503)


def _validate_fact(raw: dict, requested_keys: set) -> BusinessFact:
    """Kiểm một fact từ Core: thiếu provenance/asOf là contract lỗi, fail-closed."""
    key = str(raw.get("key") or "")
    if key not in requested_keys:
        raise _unavailable("Core trả Business Fact ngoài yêu cầu.")
    status_value = str(raw.get("status") or "PRESENT").upper()
    if status_value not in ("PRESENT", "MISSING"):
        raise _unavailable("Business Fact có trạng thái không canonical.")
    if status_value == "MISSING":
        return BusinessFact(key=key, value=None, status="MISSING",
                            as_of=str(raw.get("asOf") or ""),
                            source=str(raw.get("source") or ""))
    value = raw.get("value")
    if value is None or not raw.get("asOf") or not raw.get("source"):
        raise _unavailable("Business Fact thiếu value/asOf/provenance.")
    return BusinessFact(key=key, value=str(value),
                        unit=str(raw.get("unit") or ""),
                        currency=str(raw.get("currency") or ""),
                        as_of=str(raw["asOf"]), source=str(raw["source"]))


def normalize_business_facts(payload: dict, requested_keys: list[str],
                             expected_merchant_id: str, expected_group_id: str = "",
                             expected_store_id: str = "") -> list[BusinessFact]:
    """Chuẩn hóa phản hồi Core; key không được trả về thành MISSING, không 0."""
    if str(payload.get("merchantId") or "") != (expected_merchant_id or ""):
        raise _unavailable("Business Facts không khớp phạm vi merchant đã xác minh.")
    if (str(payload.get("groupId") or "") != (expected_group_id or "")
            or str(payload.get("storeId") or "") != (expected_store_id or "")):
        raise _unavailable("Business Facts không khớp phạm vi group/store đã xác minh.")
    requested = set(requested_keys)
    by_key = {}
    for raw in payload.get("facts") or []:
        fact = _validate_fact(raw, requested)
        if fact.key in by_key:
            raise _unavailable("Business Facts trùng key.")
        by_key[fact.key] = fact
    return [by_key.get(key) or BusinessFact(key=key, value=None, status="MISSING")
            for key in requested_keys]


class BusinessFactsClient(Protocol):
    """Cổng lấy Business Facts; implementation thật gọi Core server-to-server."""

    def fetch(self, context: VerifiedContext, fact_keys: list[str],
              as_of: str) -> list[BusinessFact]:
        ...


class DenyAllBusinessFactsClient:
    """Chưa cấu hình Core Business Facts API: từ chối, không cấp số giả."""

    def fetch(self, context, fact_keys, as_of):
        raise _unavailable("Chưa cấu hình Core Business Facts API.")


class HttpBusinessFactsClient:
    """Gọi Core bằng danh tính dịch vụ + actor/context gốc đã xác minh.

    Contract đề xuất chờ Core chốt path/payload (BLOCKED_DECISION):
    POST {originalActorSubject, merchantId, storeId, factKeys, asOf}
    -> {groupId, merchantId, storeId, facts:[{key,value,unit,currency,asOf,source,status}]}.
    """

    def __init__(self, url: str, service_token: str, timeout: float = 5.0):
        self.url = url
        self.service_token = service_token
        self.timeout = timeout

    def fetch(self, context, fact_keys, as_of):
        if not self.service_token:
            raise _unavailable("Chưa cấu hình danh tính dịch vụ tới Core.")
        payload = {"originalActorSubject": context.subject,
                   "merchantId": context.merchant_id,
                   "storeId": context.store_id,
                   "groupId": context.group_id,
                   "factKeys": list(fact_keys), "asOf": as_of or None}
        request = urllib.request.Request(
            self.url, data=json.dumps(payload).encode(),
            headers={"Content-Type": "application/json",
                     "Authorization": f"Bearer {self.service_token}"},
            method="POST")
        try:
            with urllib.request.urlopen(request, timeout=self.timeout) as response:
                body = json.loads(response.read().decode())
        except urllib.error.HTTPError as exc:
            if exc.code in (401, 403):
                raise MachineServiceError(
                    "FORBIDDEN", "Core từ chối truy xuất Business Facts.",
                    http_status=403) from exc
            raise _unavailable("Core Business Facts API không khả dụng.") from exc
        except Exception as exc:
            raise _unavailable("Không liên lạc được Core Business Facts API.") from exc
        return normalize_business_facts(body, list(fact_keys),
                                        context.merchant_id or "",
                                        context.group_id or "", context.store_id or "")


def get_business_facts_client() -> BusinessFactsClient:
    """Chọn client theo cấu hình; thiếu cấu hình thì deny-all (fail-closed).

    Tên setting là đề xuất cho chủ cấu hình (DEC-19), đọc bằng getattr để
    không sửa config trong phạm vi này.
    """
    url = getattr(settings, "CORE_BUSINESS_FACTS_URL", "")
    if not url:
        return DenyAllBusinessFactsClient()
    return HttpBusinessFactsClient(
        url, getattr(settings, "CORE_SERVICE_IDENTITY_TOKEN", ""),
        getattr(settings, "CORE_AUTH_TIMEOUT_SECONDS", 5.0))


def fetch_business_facts(context: VerifiedContext, fact_keys: list[str],
                         as_of: str = "",
                         client: BusinessFactsClient | None = None
                         ) -> list[BusinessFact]:
    """Lấy Business Facts sau khi chắc chắn context có quyền đọc facts.

    Caller ở bước execute/publish phải revalidate quyền với Core trước
    (revalidate_actor_permission) rồi mới gọi hàm này bằng context mới.
    """
    if not context.has(PERMISSION_BUSINESS_FACTS_READ):
        raise MachineServiceError(
            "FORBIDDEN", "Thiếu quyền đọc Business Facts.", http_status=403)
    if not fact_keys:
        return []
    return (client or get_business_facts_client()).fetch(context, fact_keys, as_of)
