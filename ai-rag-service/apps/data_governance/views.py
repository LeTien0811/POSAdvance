"""API data_governance (MCS-34) v1 + delta v1.1 (DEC-18/24, BUG-007).

v1.1: GET list/detail/filter/pagination cho data-policies + revisions,
endpoint approve/reject/activate tách bước (APPROVE != ACTIVATE). Tạo
đồng bộ 201, transition đồng bộ 200. List/detail scope theo
scope_allows: policy SYSTEM chỉ system actor, policy tenant chỉ đúng
group/merchant/store đã xác minh; ngoài scope 404/không đếm.
"""
from django.db import models
from rest_framework import status
from rest_framework.views import APIView

from apps.common.authorization import require_permission, scope_allows
from apps.common.errors import MachineServiceError, not_found
from apps.common.responses import (data_response, paginate_queryset,
                                   parse_limit)

from .models import DataPolicy, DataPolicyRevision
from .serializers import CreateDataPolicyRequestDTO
from .services import (activate_policy_revision, approve_policy_revision,
                       create_policy_revision, reject_policy_revision)


def _policy_payload(policy: DataPolicy) -> dict:
    """Chuyển policy + revision mới nhất thành DTO camelCase."""
    revision = policy.revisions.order_by("-revision_no").first()
    return {
        "policyId": str(policy.id), "policyKey": policy.policy_key,
        "scopeType": policy.scope_type, "scopeRef": policy.scope_ref,
        "revisionNo": revision.revision_no if revision else None,
        "status": revision.status if revision else None,
        "retentionDays": revision.retention_days if revision else None,
    }


def _revision_payload(revision: DataPolicyRevision) -> dict:
    """DTO revision chính sách kèm vết duyệt/kích hoạt."""
    return {"policyId": str(revision.policy_id),
            "revisionNo": revision.revision_no, "status": revision.status,
            "retentionDays": revision.retention_days,
            "maskingRules": revision.masking_rules,
            "createdBySubject": revision.created_by_subject,
            "approvedBySubject": revision.approved_by_subject or None,
            "activatedBySubject": revision.activated_by_subject or None}


def _paginate(request, queryset, payload_fn):
    return paginate_queryset(request, queryset, payload_fn)


def _visible_policies(context):
    """Policy hiện theo scope đã xác minh, không lộ tenant khác."""
    scope_q = models.Q()
    if context.is_system_actor:
        scope_q |= models.Q(scope_type="SYSTEM")
    if context.group_id:
        scope_q |= models.Q(scope_type="GROUP", scope_ref=context.group_id)
    if context.merchant_id:
        scope_q |= models.Q(scope_type="MERCHANT",
                            scope_ref=context.merchant_id)
    if context.store_id:
        scope_q |= models.Q(scope_type="STORE", scope_ref=context.store_id)
    if not scope_q:
        return DataPolicy.objects.none()
    return DataPolicy.objects.filter(scope_q)


def _get_visible_policy(context, policy_id) -> DataPolicy:
    """Lấy policy trong scope; ngoài scope 404 che tenant."""
    policy = _visible_policies(context).filter(id=policy_id).first()
    if policy is None:
        raise not_found("Không tìm thấy chính sách dữ liệu.")
    # Kiểm chéo bằng scope_allows dùng chung để không lệch ngữ nghĩa scope.
    allowed = scope_allows(
        context,
        policy.scope_ref if policy.scope_type == "GROUP" else None,
        policy.scope_ref if policy.scope_type == "MERCHANT" else None,
        policy.scope_ref if policy.scope_type == "STORE" else None)
    if not allowed:
        raise not_found("Không tìm thấy chính sách dữ liệu.")
    return policy


def _filter_enum(request, param, allowed):
    """Filter enum theo allowlist; giá trị lạ là 400."""
    value = request.query_params.get(param)
    if value and value not in allowed:
        raise MachineServiceError(
            "VALIDATION_ERROR", f"{param} không thuộc enum canonical.",
            http_status=400)
    return value


class DataPolicyListView(APIView):
    """GET/POST /api/v1/data-policies (MCS-34 + v1.1 list)."""

    def get(self, request):
        context = require_permission(request, "machine.data_policy.manage")
        queryset = _visible_policies(context).order_by("policy_key")
        scope_type = _filter_enum(
            request, "scopeType", ["SYSTEM", "GROUP", "MERCHANT", "STORE"])
        if scope_type:
            queryset = queryset.filter(scope_type=scope_type)
        revision_status = _filter_enum(
            request, "status", DataPolicyRevision.Status.values)
        if revision_status:
            queryset = queryset.filter(
                revisions__status=revision_status).distinct()
        search = request.query_params.get("q", "").strip()
        if search:
            queryset = queryset.filter(policy_key__icontains=search)
        return data_response(_paginate(request, queryset, _policy_payload))

    def post(self, request):
        context = require_permission(request, "machine.data_policy.manage")
        serializer = CreateDataPolicyRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        # Scope đích phải thuộc phạm vi đã xác minh, client khai không đủ.
        if data["scopeType"] == "SYSTEM" and not context.is_system_actor:
            raise MachineServiceError(
                "FORBIDDEN", "Chỉ system actor tạo policy SYSTEM.",
                http_status=403)
        if data["scopeType"] != "SYSTEM" and not scope_allows(
                context,
                data["scopeRef"] if data["scopeType"] == "GROUP" else None,
                data["scopeRef"] if data["scopeType"] == "MERCHANT" else None,
                data["scopeRef"] if data["scopeType"] == "STORE" else None):
            raise MachineServiceError(
                "FORBIDDEN", "scopeRef không thuộc phạm vi đã xác minh.",
                http_status=403)
        revision = create_policy_revision(
            context.subject, data["policyKey"], data["scopeType"], data["scopeRef"],
            data["retentionDays"], data["maskingRules"], data["reason"])
        payload = _policy_payload(revision.policy)
        payload["status"] = revision.status
        return data_response(payload, status.HTTP_201_CREATED)


class DataPolicyDetailView(APIView):
    """GET /api/v1/data-policies/{policyId} (MCS-34, scoped)."""

    def get(self, request, policy_id):
        context = require_permission(request, "machine.data_policy.manage",
                                     "data_policy", str(policy_id))
        return data_response(
            _policy_payload(_get_visible_policy(context, policy_id)))


class DataPolicyRevisionListView(APIView):
    """GET /api/v1/data-policies/{policyId}/revisions (v1.1)."""

    def get(self, request, policy_id):
        context = require_permission(request, "machine.data_policy.manage",
                                     "data_policy", str(policy_id))
        _get_visible_policy(context, policy_id)
        queryset = DataPolicyRevision.objects.filter(
            policy_id=policy_id).order_by("-revision_no")
        revision_status = _filter_enum(
            request, "status", DataPolicyRevision.Status.values)
        if revision_status:
            queryset = queryset.filter(status=revision_status)
        return data_response(_paginate(request, queryset, _revision_payload))


class DataPolicyRevisionDetailView(APIView):
    """GET /api/v1/data-policies/{policyId}/revisions/{revisionNo} (v1.1)."""

    def get(self, request, policy_id, revision_no):
        context = require_permission(request, "machine.data_policy.manage",
                                     "data_policy", str(policy_id))
        _get_visible_policy(context, policy_id)
        revision = DataPolicyRevision.objects.filter(
            policy_id=policy_id, revision_no=revision_no).first()
        if revision is None:
            raise not_found("Không tìm thấy revision chính sách dữ liệu.")
        return data_response(_revision_payload(revision))


class _PolicyTransitionView(APIView):
    """Base transition approve/reject/activate; subclass chọn service."""

    service = None

    def post(self, request, policy_id, revision_no):
        context = require_permission(request, "machine.data_policy.manage",
                                     "data_policy", str(policy_id))
        _get_visible_policy(context, policy_id)
        revision = self.service(context.subject, policy_id, revision_no)
        return data_response(_revision_payload(revision))


class DataPolicyApproveView(_PolicyTransitionView):
    """POST .../revisions/{revisionNo}/approve: DRAFT -> APPROVED (v1.1)."""

    service = staticmethod(approve_policy_revision)


class DataPolicyRejectView(_PolicyTransitionView):
    """POST .../revisions/{revisionNo}/reject: DRAFT -> REJECTED (v1.1)."""

    service = staticmethod(reject_policy_revision)


class DataPolicyActivateView(_PolicyTransitionView):
    """POST .../revisions/{revisionNo}/activate: APPROVED -> ACTIVE (v1.1)."""

    service = staticmethod(activate_policy_revision)
