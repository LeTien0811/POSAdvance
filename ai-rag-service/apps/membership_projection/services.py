"""Áp sự kiện membership vào projection: dedupe, version guard, tombstone.

Event cũ không ghi đè event mới và không tái kích hoạt membership đã thu hồi.
Schema event nguồn chưa chốt (BLOCKED_DECISION): hàm nhận dict đã validate
ở tầng consumer; consumer Kafka thật chưa chạy trong ứng viên này.
"""
from __future__ import annotations

from django.db import transaction

from apps.ai_orchestration.models import EventInbox
from apps.data_governance.services import record_audit

from .models import MemberProjection, MembershipReconciliation, MembershipSyncCursor

CONSUMER_GROUP = "machine-membership-projection"


@transaction.atomic
def apply_membership_event(source: str, event: dict) -> dict:
    """Áp một sự kiện merchant/system membership (MCS-09–12), replay-safe."""
    event_id = str(event.get("eventId") or "")
    membership_id = str(event.get("membershipId") or "")
    source_version = int(event.get("sourceVersion") or 0)
    if source not in MemberProjection.Source.values:
        return {"applied": False, "reason": "EVENT_SCHEMA_INVALID"}
    if int(event.get("schemaVersion") or 1) != 1:
        return {"applied": False, "reason": "EVENT_SCHEMA_UNSUPPORTED"}
    if not event_id or not membership_id:
        return {"applied": False, "reason": "EVENT_SCHEMA_INVALID"}
    inbox, created = EventInbox.objects.get_or_create(
        event_id=event_id, consumer_group=CONSUMER_GROUP,
        defaults={"topic": f"{source.lower()}.membership"})
    if not created:
        return {"applied": False, "reason": "DUPLICATE_EVENT"}
    projection = MemberProjection.objects.filter(
        source=source, membership_id=membership_id).first()
    if projection is not None and source_version <= projection.source_version:
        return {"applied": False, "reason": "STALE_VERSION"}
    status_value = str(event.get("status") or "ACTIVE").upper()
    if status_value not in MemberProjection.Status.values:
        return {"applied": False, "reason": "EVENT_SCHEMA_INVALID"}
    if projection is None:
        projection = MemberProjection(source=source, membership_id=membership_id)
    projection.user_id = str(event.get("userId") or projection.user_id)
    projection.group_id = str(event.get("groupId") or "")
    projection.merchant_id = str(event.get("merchantId") or "")
    projection.store_id = str(event.get("storeId") or "")
    projection.role_refs = event.get("roleRefs") or []
    projection.status = status_value
    projection.source_version = source_version
    projection.save()
    MembershipSyncCursor.objects.update_or_create(
        source=source, defaults={"last_event_id": event_id,
                                 "last_source_version": source_version})
    record_audit("membership_projection.applied", merchant_id=projection.merchant_id,
                 resource_type="membership_projection",
                 resource_id=membership_id,
                 detail={"source": source, "sourceVersion": source_version,
                         "status": status_value})
    return {"applied": True, "projectionVersion": source_version,
            "status": status_value}


def request_reconciliation(actor_subject: str, source: str, scope_id: str,
                           mode: str) -> MembershipReconciliation:
    """Tạo yêu cầu đối soát (MCS-31); worker đọc nguồn qua signed internal API
    là phần chờ contract nguồn, không tự mở quyền khi đồng bộ thất bại."""
    if mode not in MembershipReconciliation.Mode.values:
        mode = MembershipReconciliation.Mode.DIFF_ONLY
    reconciliation = MembershipReconciliation.objects.create(
        source=source, scope_id=scope_id or "", mode=mode or "DIFF_ONLY",
        requested_by_subject=actor_subject)
    record_audit("membership_projection.reconciliation_requested",
                 actor_subject=actor_subject,
                 resource_type="membership_reconciliation",
                 resource_id=reconciliation.id, detail={"source": source})
    return reconciliation
