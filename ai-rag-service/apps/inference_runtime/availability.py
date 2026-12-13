"""Suy ra availability canonical từ bằng chứng worker (DEC-16.1).

Machine Service sở hữu trạng thái này, Gateway/Portal không tự đoán.
Phân biệt rõ năm chiều: worker health, model readiness, capacity,
desired schedule (ngủ/bảo trì có bằng chứng) và độ tươi heartbeat.
Mất kết nối chỉ là OFFLINE, tuyệt đối không suy thành SLEEPING.
"""
from __future__ import annotations

from dataclasses import dataclass
from datetime import datetime

from apps.common.enums import (AVAILABILITY_FRIENDLY_LABEL, AvailabilityStatus,
                               DesiredWorkerState, ModelReadiness,
                               WorkerHealth)


@dataclass(frozen=True)
class AvailabilityView:
    """Availability của một worker kèm các chiều cấu thành và lý do."""

    status: AvailabilityStatus
    reason: str
    last_heartbeat_at: datetime | None
    heartbeat_age_seconds: float | None
    model_revision: str
    supported_tasks: tuple
    capacity_total: int
    capacity_in_use: int
    worker_health: str
    model_readiness: str
    desired_state: str

    def to_payload(self, include_detail: bool = False) -> dict:
        """DTO Merchant chỉ thấy nhãn thân thiện; System thấy chi tiết."""
        payload = {
            "status": self.status,
            "label": AVAILABILITY_FRIENDLY_LABEL[self.status],
            "reason": self.reason,
            "lastHeartbeatAt": self.last_heartbeat_at.isoformat()
            if self.last_heartbeat_at else None,
            "modelRevision": self.model_revision or None,
            "supportedTasks": list(self.supported_tasks),
        }
        if include_detail:
            payload.update({
                "heartbeatAgeSeconds": self.heartbeat_age_seconds,
                "capacityTotal": self.capacity_total,
                "capacityInUse": self.capacity_in_use,
                "workerHealth": self.worker_health,
                "modelReadiness": self.model_readiness,
                "desiredState": self.desired_state,
            })
        return payload


def derive_availability(*, desired_state: str, desired_evidence: bool,
                        last_heartbeat_at, now, stale_after_seconds: float,
                        worker_health: str, model_readiness: str,
                        capacity_total: int, capacity_in_use: int,
                        model_revision: str = "",
                        supported_tasks=()) -> AvailabilityView:
    """Hàm thuần suy availability; thứ tự ưu tiên theo DEC-16.1.

    SLEEPING/MAINTENANCE chỉ khi có bằng chứng chủ đích (lịch/operator ghi
    desired_state kèm người/lý do/thời điểm); thiếu bằng chứng thì coi như
    RUNNING để heartbeat quyết định, không tự nhận là đang ngủ.
    """
    age = None
    if last_heartbeat_at is not None:
        age = max(0.0, (now - last_heartbeat_at).total_seconds())
    fresh = age is not None and age <= stale_after_seconds

    if desired_evidence and desired_state == DesiredWorkerState.MAINTENANCE:
        status, reason = AvailabilityStatus.MAINTENANCE, "DESIRED_MAINTENANCE"
    elif desired_evidence and desired_state == DesiredWorkerState.SLEEPING:
        status, reason = AvailabilityStatus.SLEEPING, "DESIRED_SLEEP_SCHEDULE"
    elif not fresh:
        status = AvailabilityStatus.OFFLINE
        reason = "NO_HEARTBEAT" if age is None else "HEARTBEAT_STALE"
    elif worker_health in (WorkerHealth.DEGRADED, WorkerHealth.UNHEALTHY):
        status, reason = AvailabilityStatus.DEGRADED, "WORKER_HEALTH_DEGRADED"
    elif model_readiness == ModelReadiness.LOADING:
        status, reason = AvailabilityStatus.STARTING, "MODEL_LOADING"
    elif model_readiness in (ModelReadiness.DEGRADED, ModelReadiness.FAILED,
                             ModelReadiness.UNLOADED, ModelReadiness.UNKNOWN):
        status, reason = AvailabilityStatus.DEGRADED, "MODEL_NOT_READY"
    elif capacity_total > 0 and capacity_in_use >= capacity_total:
        status, reason = AvailabilityStatus.BUSY, "NO_GENERATION_SLOT"
    elif model_readiness == ModelReadiness.READY and capacity_total > 0:
        status, reason = AvailabilityStatus.READY, "MODEL_READY_WITH_SLOT"
    else:
        # Heartbeat tươi nhưng không khai capacity/model rõ ràng: không giả READY.
        status, reason = AvailabilityStatus.DEGRADED, "CAPACITY_NOT_REPORTED"
    return AvailabilityView(
        status=status, reason=reason, last_heartbeat_at=last_heartbeat_at,
        heartbeat_age_seconds=age, model_revision=model_revision or "",
        supported_tasks=tuple(supported_tasks or ()),
        capacity_total=capacity_total, capacity_in_use=capacity_in_use,
        worker_health=worker_health, model_readiness=model_readiness,
        desired_state=desired_state)


# Thứ tự tổng hợp nhiều worker: còn một worker READY là hệ READY.
_AGGREGATE_PRIORITY = [
    AvailabilityStatus.READY, AvailabilityStatus.BUSY,
    AvailabilityStatus.STARTING, AvailabilityStatus.DEGRADED,
    AvailabilityStatus.SLEEPING, AvailabilityStatus.MAINTENANCE,
    AvailabilityStatus.OFFLINE]


def aggregate_availability(views: list[AvailabilityView]) -> AvailabilityStatus:
    """Tổng hợp availability toàn hệ; chưa có worker nào là OFFLINE."""
    if not views:
        return AvailabilityStatus.OFFLINE
    present = {view.status for view in views}
    for status_value in _AGGREGATE_PRIORITY:
        if status_value in present:
            return status_value
    return AvailabilityStatus.OFFLINE
