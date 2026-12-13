"""API membership_projection: chỉ ops đọc snapshot + yêu cầu đối soát.

Không có endpoint public để client tự gắn/sửa membership (MCS-09–12, 31).
"""
from rest_framework import serializers, status
from rest_framework.views import APIView

from apps.common.authorization import require_permission
from apps.common.errors import not_found
from apps.common.responses import data_response, list_response

from .models import MemberProjection
from .services import request_reconciliation


class ReconciliationRequestDTO(serializers.Serializer):
    source = serializers.ChoiceField(choices=["MERCHANT", "SYSTEM"])
    scopeId = serializers.CharField(required=False, allow_blank=True, default="")
    mode = serializers.CharField(required=False, default="DIFF_ONLY")


class ProjectionDetailView(APIView):
    """GET /api/v1/internal/membership-projections/{source}/{membershipId} (ops)."""

    def get(self, request, source, membership_id):
        require_permission(request, "machine.membership.read",
                           "membership_projection", membership_id)
        projection = MemberProjection.objects.filter(
            source=source.upper(), membership_id=membership_id).first()
        if projection is None:
            raise not_found("Không có snapshot membership.")
        return data_response({
            "membershipId": projection.membership_id,
            "userId": projection.user_id, "merchantId": projection.merchant_id,
            "status": projection.status,
            "projectionVersion": projection.source_version,
            "syncedAt": projection.synced_at.isoformat(),
            "note": "Snapshot chỉ để đối soát, không phải nguồn cấp quyền."})


class ReconciliationView(APIView):
    """GET/POST /api/v1/internal/membership-projections/reconciliations."""

    def get(self, request):
        return ReconciliationListView().get(request)

    def post(self, request):
        context = require_permission(request, "machine.membership.reconcile")
        serializer = ReconciliationRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        reconciliation = request_reconciliation(
            context.subject, data["source"], data["scopeId"], data["mode"])
        return data_response({
            "reconciliationRunId": str(reconciliation.id),
            "status": reconciliation.status}, status.HTTP_202_ACCEPTED)


def _projection_payload(projection: MemberProjection) -> dict:
    """DTO snapshot kèm cảnh báo không cấp quyền (DEC-15)."""
    return {"source": projection.source,
            "membershipId": projection.membership_id,
            "userId": projection.user_id,
            "groupId": projection.group_id or None,
            "merchantId": projection.merchant_id or None,
            "storeId": projection.store_id or None,
            "status": projection.status,
            "projectionVersion": projection.source_version,
            "syncedAt": projection.synced_at.isoformat(),
            "note": "Snapshot chỉ để đối soát, không phải nguồn cấp quyền."}


class ProjectionListView(APIView):
    """GET /api/v1/internal/membership-projections (ops, BUG-007).

    Lọc source/status/merchantId; danh sách này không bao giờ dùng để
    cấp quyền, chỉ đối soát/định tuyến.
    """

    def get(self, request):
        from apps.common.responses import parse_limit

        require_permission(request, "machine.membership.read")
        projections = MemberProjection.objects.all().order_by("-synced_at")
        source = request.query_params.get("source", "").upper()
        if source:
            projections = projections.filter(source=source)
        status_filter = request.query_params.get("status", "").upper()
        if status_filter:
            projections = projections.filter(status=status_filter)
        merchant_id = request.query_params.get("merchantId", "")
        if merchant_id:
            projections = projections.filter(merchant_id=merchant_id)
        return list_response([_projection_payload(item) for item in
                              projections[:parse_limit(request)]],
                             request, total=projections.count())


class ReconciliationListView(APIView):
    """GET /api/v1/internal/membership-projections/reconciliations (ops)."""

    def get(self, request):
        from apps.common.responses import parse_limit

        from .models import MembershipReconciliation

        require_permission(request, "machine.membership.read")
        runs = MembershipReconciliation.objects.all().order_by("-created_at")
        status_filter = request.query_params.get("status", "").upper()
        if status_filter:
            runs = runs.filter(status=status_filter)
        return list_response([{
            "reconciliationRunId": str(run.id), "source": run.source,
            "scopeId": run.scope_id or None, "mode": run.mode,
            "status": run.status, "differences": run.differences,
            "createdAt": run.created_at.isoformat()}
            for run in runs[:parse_limit(request)]], request,
                             total=runs.count())


class ReconciliationDetailView(APIView):
    """GET .../reconciliations/{runId}: trạng thái đối soát (MCS-31)."""

    def get(self, request, run_id):
        from .models import MembershipReconciliation

        require_permission(request, "machine.membership.read",
                           "membership_reconciliation", str(run_id))
        run = MembershipReconciliation.objects.filter(id=run_id).first()
        if run is None:
            raise not_found("Không tìm thấy lần đối soát.")
        return data_response({
            "reconciliationRunId": str(run.id), "source": run.source,
            "scopeId": run.scope_id or None, "mode": run.mode,
            "status": run.status, "differences": run.differences,
            "createdAt": run.created_at.isoformat(),
            "updatedAt": run.updated_at.isoformat()})
