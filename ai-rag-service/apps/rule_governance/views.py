"""API rule_governance (MCS-01–04) Contract v1 + delta v1.1 (DEC-18/24).

v1.1 bổ sung GET list/detail/filter/pagination cho rules/revisions/bundles
và endpoint build/activate/rollback bundle; submit đã có từ trước. Tạo mới
đồng bộ trả 201, transition đồng bộ trả 200 (202 chỉ cho async admission).
Rules thuộc scope SYSTEM: list/detail chỉ hiện cho system actor đã xác
minh, tenant khác không thấy kể cả số lượng (BUG-007).
"""
from rest_framework import serializers, status
from rest_framework.views import APIView

from apps.common.authorization import require_permission, scope_allows
from apps.common.errors import MachineServiceError, not_found
from apps.common.responses import (data_response, paginate_queryset,
                                   parse_limit)

from .models import RuleBundle, RuleDefinition, RuleRevision
from .services import (activate_bundle, build_bundle, create_rule,
                       get_active_bundle, review_rule_revision,
                       rollback_bundle, submit_rule_revision,
                       update_rule_revision)


class CreateRuleRequestDTO(serializers.Serializer):
    ruleKey = serializers.CharField(max_length=128)
    ruleType = serializers.CharField(max_length=64)
    name = serializers.CharField(max_length=256)
    content = serializers.DictField()
    priority = serializers.IntegerField(required=False, default=0)
    modelCompatibility = serializers.ListField(
        child=serializers.CharField(), required=False, default=list)
    reason = serializers.CharField(required=False, allow_blank=True, default="")


class UpdateRuleRevisionRequestDTO(serializers.Serializer):
    content = serializers.DictField()
    priority = serializers.IntegerField(required=False, default=0)
    reason = serializers.CharField(required=False, allow_blank=True, default="")


class ReviewRuleRevisionRequestDTO(serializers.Serializer):
    # APPROVE != ACTIVATE: duyệt revision không bật runtime (DEC-18/24).
    decision = serializers.ChoiceField(choices=["APPROVE", "REJECT"])
    comment = serializers.CharField(required=False, allow_blank=True, default="")


class BuildRuleBundleRequestDTO(serializers.Serializer):
    capability = serializers.CharField(max_length=64)


def _revision_payload(revision) -> dict:
    return {"ruleId": str(revision.definition_id),
            "revisionNo": revision.revision_no, "status": revision.status,
            "priority": revision.priority,
            "createdBySubject": revision.created_by_subject,
            "etag": f"v{revision.revision_no}-{revision.content_hash[:12]}"}


def _rule_payload(definition) -> dict:
    latest = definition.revisions.order_by("-revision_no").first()
    return {"ruleId": str(definition.id), "ruleKey": definition.rule_key,
            "ruleType": definition.rule_type, "scope": definition.scope,
            "name": definition.name,
            "latestRevisionNo": latest.revision_no if latest else None,
            "latestStatus": latest.status if latest else None}


def _bundle_payload(bundle) -> dict:
    return {"bundleId": str(bundle.id), "capability": bundle.capability,
            "version": bundle.version, "status": bundle.status,
            "contentHash": bundle.content_hash,
            "itemCount": bundle.items.count(),
            "previousBundleId": str(bundle.previous_bundle_id)
            if bundle.previous_bundle_id else None,
            "activatedAt": bundle.activated_at.isoformat()
            if bundle.activated_at else None}


def _paginate(request, queryset, payload_fn):
    return paginate_queryset(request, queryset, payload_fn)


def _visible_rules(context):
    """Rules SYSTEM chỉ hiện cho system actor; còn lại queryset rỗng."""
    if not scope_allows(context, None, None, None):
        return RuleDefinition.objects.none()
    return RuleDefinition.objects.all()


def _filter_enum(request, param, allowed):
    """Đọc filter enum theo allowlist; giá trị lạ là 400, không bỏ qua lặng."""
    value = request.query_params.get(param)
    if value and value not in allowed:
        raise MachineServiceError(
            "VALIDATION_ERROR", f"{param} không thuộc enum canonical.",
            http_status=400)
    return value


class RuleListView(APIView):
    """GET/POST /api/v1/rules (MCS-01 + v1.1 list)."""

    def get(self, request):
        context = require_permission(request, "machine.rule.read")
        queryset = _visible_rules(context).order_by("rule_key")
        rule_type = request.query_params.get("ruleType")
        if rule_type:
            queryset = queryset.filter(rule_type=rule_type)
        status_filter = _filter_enum(
            request, "status", RuleRevision.Status.values)
        if status_filter:
            queryset = queryset.filter(
                revisions__status=status_filter).distinct()
        search = request.query_params.get("q", "").strip()
        if search:
            queryset = queryset.filter(rule_key__icontains=search)
        return data_response(_paginate(request, queryset, _rule_payload))

    def post(self, request):
        context = require_permission(request, "machine.rule.create")
        serializer = CreateRuleRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        revision = create_rule(context.subject, data["ruleKey"], data["ruleType"],
                               data["name"], data["content"], data["priority"],
                               data["modelCompatibility"], data["reason"])
        return data_response(_revision_payload(revision), status.HTTP_201_CREATED)


class RuleDetailView(APIView):
    """GET /api/v1/rules/{ruleId} (v1.1); ngoài scope trả 404 che tenant."""

    def get(self, request, rule_id):
        context = require_permission(request, "machine.rule.read",
                                     "rule", str(rule_id))
        definition = _visible_rules(context).filter(id=rule_id).first()
        if definition is None:
            raise not_found("Không tìm thấy quy tắc.")
        return data_response(_rule_payload(definition))


class RuleRevisionListView(APIView):
    """GET /api/v1/rules/{ruleId}/revisions (v1.1 list + filter status)."""

    def get(self, request, rule_id):
        context = require_permission(request, "machine.rule.read",
                                     "rule", str(rule_id))
        if not _visible_rules(context).filter(id=rule_id).exists():
            raise not_found("Không tìm thấy quy tắc.")
        queryset = RuleRevision.objects.filter(
            definition_id=rule_id).order_by("-revision_no")
        status_filter = _filter_enum(
            request, "status", RuleRevision.Status.values)
        if status_filter:
            queryset = queryset.filter(status=status_filter)
        return data_response(_paginate(request, queryset, _revision_payload))


class RuleRevisionView(APIView):
    """GET/PATCH /api/v1/rules/{ruleId}/revisions/{revisionNo} (MCS-02)."""

    def get(self, request, rule_id, revision_no):
        context = require_permission(request, "machine.rule.read",
                                     "rule", str(rule_id))
        if not _visible_rules(context).filter(id=rule_id).exists():
            raise not_found("Không tìm thấy quy tắc.")
        revision = RuleRevision.objects.filter(
            definition_id=rule_id, revision_no=revision_no).first()
        if revision is None:
            raise not_found("Không tìm thấy revision quy tắc.")
        payload = _revision_payload(revision)
        payload["isCurrentActorCreator"] = revision.created_by_subject == context.subject
        payload["content"] = revision.content
        return data_response(payload)

    def patch(self, request, rule_id, revision_no):
        context = require_permission(request, "machine.rule.update",
                                     "rule", str(rule_id))
        serializer = UpdateRuleRevisionRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        revision = update_rule_revision(context.subject, rule_id, revision_no,
                                        data["content"], data["priority"],
                                        data["reason"])
        return data_response(_revision_payload(revision))


class RuleRevisionSubmitView(APIView):
    """POST .../submit: DRAFT -> PENDING_APPROVAL (v1.1, đồng bộ 200)."""

    def post(self, request, rule_id, revision_no):
        context = require_permission(request, "machine.rule.update",
                                     "rule", str(rule_id))
        revision = submit_rule_revision(context.subject, rule_id, revision_no)
        return data_response(_revision_payload(revision))


class RuleRevisionReviewView(APIView):
    """POST /api/v1/rules/{ruleId}/revisions/{revisionNo}/reviews (MCS-03)."""

    def post(self, request, rule_id, revision_no):
        context = require_permission(request, "machine.rule.approve",
                                     "rule", str(rule_id))
        serializer = ReviewRuleRevisionRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        review = review_rule_revision(
            context.subject, rule_id, revision_no,
            serializer.validated_data["decision"],
            serializer.validated_data["comment"])
        payload = _revision_payload(review.revision)
        payload["reviewId"] = str(review.id)
        return data_response(payload)


class RuleBundleListView(APIView):
    """GET/POST /api/v1/rule-bundles (v1.1): list + build DRAFT (201)."""

    def get(self, request):
        context = require_permission(request, "machine.rule.read")
        if not scope_allows(context, None, None, None):
            queryset = RuleBundle.objects.none()
        else:
            queryset = RuleBundle.objects.all()
        queryset = queryset.order_by("-created_at")
        capability = request.query_params.get("capability")
        if capability:
            queryset = queryset.filter(capability=capability)
        status_filter = _filter_enum(
            request, "status", RuleBundle.Status.values)
        if status_filter:
            queryset = queryset.filter(status=status_filter)
        return data_response(_paginate(request, queryset, _bundle_payload))

    def post(self, request):
        context = require_permission(request, "machine.rule.approve")
        serializer = BuildRuleBundleRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        bundle = build_bundle(context.subject,
                              serializer.validated_data["capability"])
        return data_response(_bundle_payload(bundle), status.HTTP_201_CREATED)


class RuleBundleDetailView(APIView):
    """GET /api/v1/rule-bundles/{bundleId} (v1.1)."""

    def get(self, request, bundle_id):
        context = require_permission(request, "machine.rule.read",
                                     "rule_bundle", str(bundle_id))
        bundle = RuleBundle.objects.filter(id=bundle_id).first() \
            if scope_allows(context, None, None, None) else None
        if bundle is None:
            raise not_found("Không tìm thấy rule bundle.")
        payload = _bundle_payload(bundle)
        payload["isCurrentActorCreator"] = bundle.created_by_subject == context.subject
        payload["items"] = [
            {"ruleKey": item.revision.definition.rule_key,
             "revisionNo": item.revision.revision_no}
            for item in bundle.items.select_related("revision__definition")]
        return data_response(payload)


class RuleBundleActivateView(APIView):
    """POST /api/v1/rule-bundles/{bundleId}/activate (v1.1, đồng bộ 200)."""

    def post(self, request, bundle_id):
        context = require_permission(request, "machine.rule.approve",
                                     "rule_bundle", str(bundle_id))
        bundle = activate_bundle(context.subject, bundle_id)
        return data_response(_bundle_payload(bundle))


class RuleBundleRollbackView(APIView):
    """POST /api/v1/rule-bundles/{bundleId}/rollback (v1.1, đồng bộ 200)."""

    def post(self, request, bundle_id):
        context = require_permission(request, "machine.rule.approve",
                                     "rule_bundle", str(bundle_id))
        bundle = rollback_bundle(context.subject, bundle_id)
        return data_response(_bundle_payload(bundle))


class ActiveRuleBundleView(APIView):
    """GET /api/v1/rule-bundles/active?capability=TAX_QA (MCS-04)."""

    def get(self, request):
        require_permission(request, "machine.rule.read")
        capability = request.query_params.get("capability", "TAX_QA")
        bundle = get_active_bundle(capability)
        items = [{"ruleKey": item.revision.definition.rule_key,
                  "revisionNo": item.revision.revision_no,
                  "content": item.revision.content}
                 for item in bundle.items.select_related("revision__definition")]
        return data_response({
            "bundleId": str(bundle.id), "capability": bundle.capability,
            "version": bundle.version, "contentHash": bundle.content_hash,
            "rules": items})
