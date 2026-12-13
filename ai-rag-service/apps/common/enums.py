"""Enum canonical Machine Service (DEC-24): một nguồn tên trạng thái duy nhất.

Module nghiệp vụ giữ TextChoices riêng cho DB, nhưng mọi DTO/contract ra
ngoài phải dùng đúng các giá trị canonical dưới đây; giá trị legacy chỉ được
map một chiều về canonical, không bao giờ phát ngược ra client.
"""
from __future__ import annotations

from django.db import models


class AvailabilityStatus(models.TextChoices):
    """Khả dụng của worker/model do Machine Service sở hữu (DEC-16.1)."""

    READY = "READY"
    BUSY = "BUSY"
    STARTING = "STARTING"
    SLEEPING = "SLEEPING"
    OFFLINE = "OFFLINE"
    MAINTENANCE = "MAINTENANCE"
    DEGRADED = "DEGRADED"


# Nhãn thân thiện cho Merchant Portal; chi tiết kỹ thuật chỉ cho System.
AVAILABILITY_FRIENDLY_LABEL = {
    AvailabilityStatus.READY: "AI đang sẵn sàng",
    AvailabilityStatus.BUSY: "AI đang bận",
    AvailabilityStatus.STARTING: "AI đang khởi động",
    AvailabilityStatus.SLEEPING: "AI đang ngủ",
    AvailabilityStatus.OFFLINE: "AI đang ngoại tuyến",
    AvailabilityStatus.MAINTENANCE: "AI đang bảo trì",
    AvailabilityStatus.DEGRADED: "AI đang hoạt động hạn chế",
}

# Map legacy -> canonical (DEC-24). UNKNOWN/LOADING của vòng trước không còn
# được phát ra ngoài: LOADING là STARTING, mất heartbeat là OFFLINE.
LEGACY_AVAILABILITY_MAP = {
    "ONLINE": AvailabilityStatus.READY,
    "READY": AvailabilityStatus.READY,
    "BUSY": AvailabilityStatus.BUSY,
    "LOADING": AvailabilityStatus.STARTING,
    "STARTING": AvailabilityStatus.STARTING,
    "SLEEPING": AvailabilityStatus.SLEEPING,
    "SLEEP": AvailabilityStatus.SLEEPING,
    "OFFLINE": AvailabilityStatus.OFFLINE,
    "UNKNOWN": AvailabilityStatus.OFFLINE,
    "MAINTENANCE": AvailabilityStatus.MAINTENANCE,
    "DEGRADED": AvailabilityStatus.DEGRADED,
}


def canonical_availability(value: str | None) -> AvailabilityStatus | None:
    """Chuẩn hóa giá trị cũ về canonical; giá trị lạ trả None, không đoán."""
    if not value:
        return None
    return LEGACY_AVAILABILITY_MAP.get(str(value).strip().upper())


class WorkerHealth(models.TextChoices):
    """Sức khỏe tiến trình worker, tách khỏi độ sẵn sàng của model."""

    HEALTHY = "HEALTHY"
    DEGRADED = "DEGRADED"
    UNHEALTHY = "UNHEALTHY"
    UNKNOWN = "UNKNOWN"


class ModelReadiness(models.TextChoices):
    """Model đã load xong hay chưa, tách khỏi health/capacity/lịch ngủ."""

    READY = "READY"
    LOADING = "LOADING"
    UNLOADED = "UNLOADED"
    DEGRADED = "DEGRADED"
    FAILED = "FAILED"
    UNKNOWN = "UNKNOWN"


class DesiredWorkerState(models.TextChoices):
    """Trạng thái mong muốn có bằng chứng (lịch/operator), không suy từ mất mạng."""

    RUNNING = "RUNNING"
    SLEEPING = "SLEEPING"
    MAINTENANCE = "MAINTENANCE"
