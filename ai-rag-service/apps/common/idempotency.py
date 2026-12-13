"""Ghi nhận khóa tạo tài nguyên theo actor và WorkingContext canonical."""
import hashlib
import json

from apps.common.errors import MachineServiceError, conflict


def actor_scope(context):
    return {"owner_subject": context.subject, "group_id": context.group_id or "",
            "merchant_id": context.merchant_id or "", "store_id": context.store_id or ""}


def create_scoped_resource(model, verified_context, key, payload, **values):
    """Mỗi bảng đại diện một lệnh tạo; unique constraint xử lý retry đồng thời."""
    if len(key or "") > 256:
        raise MachineServiceError("INVALID_IDEMPOTENCY_KEY",
                                  "Idempotency-Key vượt quá 256 ký tự.")
    canonical = json.dumps(payload, sort_keys=True, ensure_ascii=False,
                           separators=(",", ":"), allow_nan=False)
    values["payload_hash"] = hashlib.sha256(canonical.encode("utf-8")).hexdigest()
    scope = actor_scope(verified_context)
    if not key:
        return model.objects.create(**scope, **values), True
    resource, created = model.objects.get_or_create(
        **scope, idempotency_key=key, defaults=values)
    if not created and resource.payload_hash != values["payload_hash"]:
        raise conflict("IDEMPOTENCY_CONFLICT",
                       "Cùng Idempotency-Key nhưng payload khác.")
    return resource, created
