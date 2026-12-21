"""API legal_knowledge (MCS-05–08, 26, 28, 32) v1 + delta v1.1.

v1.1 (DEC-17/18/24, BUG-007): GET list/detail/filter/pagination cho
legal-documents/revisions/relations/index-releases/knowledge-units,
relation review, index build, Knowledge Unit lifecycle, as-of query.
Tạo đồng bộ 201; transition đồng bộ 200 (202 chỉ async admission).
Scope: văn bản hệ thống (merchant rỗng) hiện cho actor có quyền đọc;
văn bản của merchant chỉ hiện cho đúng merchant đã xác minh, detail
ngoài scope trả 404 che tenant. APPROVE != PUBLISH.
"""
from datetime import date

from django.conf import settings
from django.db import models
from rest_framework import serializers, status
from rest_framework.permissions import AllowAny
from rest_framework.throttling import SimpleRateThrottle
from rest_framework.parsers import FormParser, JSONParser, MultiPartParser
from rest_framework.views import APIView

from apps.common.authorization import require_permission, scope_allows
from apps.common.errors import MachineServiceError, not_found
from apps.common.responses import (data_response, paginate_queryset,
                                   parse_limit)

from .corpus_review import review_embedding_status, revision_chunk_digest
from .models import (KnowledgeUnit, LegalDocument, LegalDocumentRevision,
                     LegalIndexRelease, LegalRelation)
from .qa_question import QA_MAX_QUESTION_CHARS, test_revision_question
from .services import (activate_index_release, build_index_release,
                       create_knowledge_unit, create_legal_document,
                       create_legal_revision, create_relation,
                       published_chunks_as_of, published_knowledge_units_as_of,
                       request_retraction, review_knowledge_unit,
                       review_legal_revision, review_relation,
                       revisions_as_of, rollback_index_release)


class ReviewLegalRevisionRequestDTO(serializers.Serializer):
    decision = serializers.ChoiceField(
        choices=["APPROVE", "PUBLISH", "REJECT", "RETRACT"])
    note = serializers.CharField(required=False, allow_blank=True, default="")
    expectedChunkDigest = serializers.RegexField(r"^[a-f0-9]{64}$", required=False, max_length=64)


class LegalRevisionQuestionDTO(serializers.Serializer):
    question = serializers.CharField(max_length=QA_MAX_QUESTION_CHARS)
    expectedChunkDigest = serializers.RegexField(r"\A[a-f0-9]{64}\Z", max_length=64)


class _RevisionQuestionThrottle(SimpleRateThrottle):
    scope = "legal_revision_qa"
    rate = "6/min"

    def get_cache_key(self, request, view):
        return self.cache_format % {"scope": self.scope, "ident": view.verified_subject}


class CreateRelationRequestDTO(serializers.Serializer):
    fromRevisionId = serializers.UUIDField()
    toRevisionId = serializers.UUIDField()
    relationType = serializers.ChoiceField(
        choices=["AMENDS", "REPLACES", "REPEALS", "REFERENCES"])
    effectiveAt = serializers.DateField(required=False, allow_null=True, default=None)
    sourceSectionId = serializers.UUIDField(required=False, allow_null=True, default=None)


class ReviewRelationRequestDTO(serializers.Serializer):
    decision = serializers.ChoiceField(choices=["PUBLISH", "REJECT"])
    note = serializers.CharField(required=False, allow_blank=True, default="")


class IndexReleaseCommandDTO(serializers.Serializer):
    expectedCurrentReleaseId = serializers.UUIDField(
        required=True, allow_null=True)
    reason = serializers.CharField(required=False, allow_blank=True, default="")


class BuildIndexReleaseRequestDTO(serializers.Serializer):
    embeddingModel = serializers.CharField(max_length=128)


class CreateKnowledgeUnitRequestDTO(serializers.Serializer):
    unitType = serializers.ChoiceField(choices=KnowledgeUnit.UnitType.values)
    title = serializers.CharField(max_length=512)
    definition = serializers.CharField()
    sourceSectionIds = serializers.ListField(child=serializers.UUIDField())
    applicability = serializers.DictField(required=False, default=dict)
    effectiveFrom = serializers.DateField(required=False, allow_null=True, default=None)
    effectiveTo = serializers.DateField(required=False, allow_null=True, default=None)
    knowledgeKind = serializers.ChoiceField(
        choices=["LEGAL", "BUSINESS_RULE", "SYSTEM", "DOCUMENT"],
        required=False, default="LEGAL")
    policyVersionRef = serializers.CharField(
        required=False, allow_blank=True, default="")


class ReviewKnowledgeUnitRequestDTO(serializers.Serializer):
    decision = serializers.ChoiceField(
        choices=["SUBMIT", "APPROVE", "PUBLISH", "REJECT"])


def _parse_date(value):
    """Đọc ngày ISO từ form/DTO; sai định dạng là lỗi validation 400."""
    if not value:
        return None
    try:
        return date.fromisoformat(str(value))
    except ValueError as exc:
        raise MachineServiceError("VALIDATION_ERROR", "Ngày không đúng định dạng ISO.",
                                  http_status=400) from exc


def _revision_payload(revision) -> dict:
    return {"documentId": str(revision.document_id),
            "revisionId": str(revision.id), "revisionNo": revision.revision_no,
            "reviewStatus": revision.review_status,
            "effectiveFrom": revision.effective_from.isoformat()
            if revision.effective_from else None,
            "effectiveTo": revision.effective_to.isoformat()
            if revision.effective_to else None,
            "createdBySubject": revision.created_by_subject,
            "indexStatus": "PENDING_INDEX"}


def _document_payload(document) -> dict:
    latest = document.revisions.order_by("-revision_no").first()
    return {"documentId": str(document.id), "title": document.title,
            "documentType": document.document_type,
            "documentNumber": document.document_number,
            "issuingAuthority": document.issuing_authority,
            "jurisdiction": document.jurisdiction,
            "knowledgeKind": document.knowledge_kind,
            "merchantId": document.merchant_id or None,
            "latestRevisionNo": latest.revision_no if latest else None,
            "latestReviewStatus": latest.review_status if latest else None}


def _relation_payload(relation) -> dict:
    return {"relationId": str(relation.id),
            "fromRevisionId": str(relation.from_revision_id),
            "toRevisionId": str(relation.to_revision_id),
            "relationType": relation.relation_type,
            "effectiveAt": relation.effective_at.isoformat()
            if relation.effective_at else None,
            "sourceSectionId": str(relation.source_section_id)
            if relation.source_section_id else None,
            "status": relation.status,
            "createdBySubject": relation.created_by_subject,
            "reviewedBySubject": relation.reviewed_by_subject or None}


def _release_payload(release) -> dict:
    return {"releaseId": str(release.id), "status": release.status,
            "embeddingModel": release.embedding_model,
            "chunkCount": release.chunk_count,
            "corpusHash": release.corpus_hash,
            "previousReleaseId": str(release.previous_release_id)
            if release.previous_release_id else None,
            "activatedAt": release.activated_at.isoformat()
            if release.activated_at else None}


def _unit_payload(unit) -> dict:
    return {"knowledgeUnitId": str(unit.id), "unitType": unit.unit_type,
            "knowledgeKind": unit.knowledge_kind, "title": unit.title,
            "status": unit.status,
            "effectiveFrom": unit.effective_from.isoformat()
            if unit.effective_from else None,
            "effectiveTo": unit.effective_to.isoformat()
            if unit.effective_to else None,
            "merchantId": unit.merchant_id or None,
            "sourceSectionIds": [str(s.id) for s in unit.source_sections.all()]}


def _paginate(request, queryset, payload_fn):
    return paginate_queryset(request, queryset, payload_fn)


def _filter_enum(request, param, allowed):
    """Filter enum theo allowlist; giá trị lạ là 400."""
    value = request.query_params.get(param)
    if value and value not in allowed:
        raise MachineServiceError(
            "VALIDATION_ERROR", f"{param} không thuộc enum canonical.",
            http_status=400)
    return value


def _visible_documents(context):
    """Văn bản hệ thống + văn bản đúng merchant đã xác minh."""
    scope_q = models.Q(merchant_id="")
    if context.merchant_id:
        scope_q |= models.Q(merchant_id=context.merchant_id)
    return LegalDocument.objects.filter(scope_q)


def _get_visible_document(context, document_id):
    """Lấy văn bản trong scope; ngoài scope 404 che tenant."""
    document = _visible_documents(context).filter(id=document_id).first()
    if document is None:
        raise not_found("Không tìm thấy văn bản pháp lý.")
    return document


def _resolve_merchant_scope(context, requested_merchant_id):
    """Merchant đích do client khai phải khớp phạm vi đã xác minh.

    Không khai: system actor tạo nguồn hệ thống, actor merchant tạo nguồn
    của chính merchant mình (không thành nguồn hệ thống).
    """
    requested = (requested_merchant_id or "").strip()
    if requested and requested != (context.merchant_id or ""):
        raise MachineServiceError(
            "FORBIDDEN", "merchantId không thuộc phạm vi đã xác minh.",
            http_status=403)
    if requested:
        return requested
    return "" if context.is_system_actor else (context.merchant_id or "")


class LegalDocumentListView(APIView):
    """GET/POST /api/v1/legal-documents (MCS-05 + v1.1 list/as-of)."""

    parser_classes = [MultiPartParser, FormParser, JSONParser]

    def get(self, request):
        context = require_permission(request, "machine.legal.search")
        queryset = _visible_documents(context).order_by("-created_at")
        kind = _filter_enum(request, "knowledgeKind",
                            ["LEGAL", "BUSINESS_RULE", "SYSTEM", "DOCUMENT"])
        if kind:
            queryset = queryset.filter(knowledge_kind=kind)
        review_status = _filter_enum(
            request, "reviewStatus",
            LegalDocumentRevision.ReviewStatus.values)
        if review_status:
            queryset = queryset.filter(
                revisions__review_status=review_status).distinct()
        effective_at = _parse_date(request.query_params.get("effectiveAt"))
        if effective_at is not None:
            # As-of: chỉ văn bản có revision PUBLISHED đúng hiệu lực tại ngày hỏi.
            as_of_ids = revisions_as_of(
                effective_at, context.merchant_id).values_list(
                "document_id", flat=True)
            queryset = queryset.filter(id__in=as_of_ids)
        search = request.query_params.get("q", "").strip()
        if search:
            queryset = queryset.filter(
                models.Q(title__icontains=search)
                | models.Q(document_number__icontains=search))
        return data_response(_paginate(request, queryset, _document_payload))

    def post(self, request):
        context = require_permission(request, "machine.legal.create")
        upload = request.FILES.get("file")
        if upload is None:
            raise MachineServiceError(
                "VALIDATION_ERROR", "Cần file văn bản gốc để nạp căn cứ pháp lý.",
                http_status=400)
        merchant_id = _resolve_merchant_scope(
            context, request.data.get("merchantId", ""))
        revision = create_legal_document(
            context.subject,
            title=request.data.get("title", upload.name),
            document_type=request.data.get("documentType", "LEGAL"),
            issuing_authority=request.data.get("issuingAuthority", ""),
            document_number=request.data.get("documentNumber", ""),
            source_url=request.data.get("sourceUrl", ""),
            raw=upload.read(),
            content_type=upload.content_type or "application/octet-stream",
            filename=upload.name,
            effective_from=_parse_date(request.data.get("effectiveFrom")),
            effective_to=_parse_date(request.data.get("effectiveTo")),
            knowledge_kind=request.data.get("knowledgeKind", "LEGAL"),
            merchant_id=merchant_id)
        return data_response(_revision_payload(revision), status.HTTP_201_CREATED)


class LegalRevisionListView(APIView):
    """GET/POST /api/v1/legal-documents/{documentId}/revisions (MCS-06)."""

    parser_classes = [MultiPartParser, FormParser, JSONParser]

    def get(self, request, document_id):
        context = require_permission(request, "machine.legal.search",
                                     "legal_document", str(document_id))
        _get_visible_document(context, document_id)
        queryset = LegalDocumentRevision.objects.filter(
            document_id=document_id).order_by("-revision_no")
        review_status = _filter_enum(
            request, "reviewStatus",
            LegalDocumentRevision.ReviewStatus.values)
        if review_status:
            queryset = queryset.filter(review_status=review_status)
        effective_at = _parse_date(request.query_params.get("effectiveAt"))
        if effective_at is not None:
            queryset = queryset.filter(
                models.Q(effective_from__isnull=True)
                | models.Q(effective_from__lte=effective_at),
                models.Q(effective_to__isnull=True)
                | models.Q(effective_to__gt=effective_at))
        return data_response(_paginate(request, queryset, _revision_payload))

    def post(self, request, document_id):
        context = require_permission(request, "machine.legal.update",
                                     "legal_document", str(document_id))
        _get_visible_document(context, document_id)
        upload = request.FILES.get("file")
        if upload is None:
            raise MachineServiceError("VALIDATION_ERROR",
                                      "Cần file revision mới.", http_status=400)
        revision = create_legal_revision(
            context.subject, document_id, upload.read(),
            upload.content_type or "application/octet-stream", upload.name,
            request.data.get("sourceUrl", ""),
            _parse_date(request.data.get("effectiveFrom")),
            _parse_date(request.data.get("effectiveTo")))
        return data_response(_revision_payload(revision), status.HTTP_201_CREATED)


class LegalDocumentDetailView(APIView):
    """GET/DELETE /api/v1/legal-documents/{documentId} (v1.1 detail, MCS-07)."""

    def get(self, request, document_id):
        context = require_permission(request, "machine.legal.search",
                                     "legal_document", str(document_id))
        return data_response(
            _document_payload(_get_visible_document(context, document_id)))

    def delete(self, request, document_id):
        context = require_permission(request, "machine.legal.retract",
                                     "legal_document", str(document_id))
        _get_visible_document(context, document_id)
        revision = request_retraction(context.subject, document_id,
                                      str(request.data.get("reason", "")))
        payload = _revision_payload(revision)
        payload["status"] = revision.review_status
        # Transition đồng bộ đã hoàn tất: 200, không phải 202 async.
        return data_response(payload)


class LegalRevisionDetailView(APIView):
    """GET .../revisions/{revisionId} kèm section cấu trúc nguyên văn."""

    def get(self, request, document_id, revision_id):
        context = require_permission(request, "machine.legal.search",
                                     "legal_document", str(document_id))
        _get_visible_document(context, document_id)
        revision = LegalDocumentRevision.objects.filter(
            id=revision_id, document_id=document_id).first()
        if revision is None:
            raise not_found("Không tìm thấy revision văn bản.")
        payload = _revision_payload(revision)
        sections = list(revision.sections.all())
        if context.is_system_actor:
            payload["isCurrentActorCreator"] = revision.created_by_subject == context.subject
        if context.is_system_actor and request.query_params.get("preview") == "review":
            reviewer = require_permission(request, "machine.legal.approve",
                                          "legal_document", str(document_id))
            if not reviewer.is_system_actor or reviewer.subject != context.subject:
                raise MachineServiceError("FORBIDDEN", "Không có quyền xem nội dung để duyệt.", http_status=403)
            payload["ownerSelfReviewAllowed"] = (payload["isCurrentActorCreator"]
                                                and reviewer.owner_self_review_allowed)
            payload["sourceUrl"] = revision.source_url
            # Bound preview size and do not expose unpublished text to merchant readers.
            if sections:
                preview = sections[0].verbatim_text
                payload["preview"] = preview[:4000]
                payload["previewMayBePartial"] = len(preview) > 4000 or len(sections) > 1
        payload["sections"] = [{
            "sectionId": str(section.id), "sectionKind": section.section_kind,
            "citationLabel": section.citation_label,
            "heading": section.heading, "ordinal": section.ordinal,
            "parentSectionId": str(section.parent_id)
            if section.parent_id else None,
            "charStart": section.char_start, "charEnd": section.char_end,
        } for section in sections]
        return data_response(payload)


def _system_review_revision(request, document_id, revision_id):
    context = require_permission(request, "machine.legal.search", "legal_document", str(document_id))
    if not context.is_system_actor:
        raise not_found("Không tìm thấy revision văn bản.")
    _get_visible_document(context, document_id)
    revision = LegalDocumentRevision.objects.filter(id=revision_id, document_id=document_id).first()
    if revision is None:
        raise not_found("Không tìm thấy revision văn bản.")
    if revision.created_by_subject != context.subject:
        reviewer = require_permission(request, "machine.legal.approve", "legal_document", str(document_id))
        if not reviewer.is_system_actor or reviewer.subject != context.subject:
            raise MachineServiceError("FORBIDDEN", "Không có quyền xem các đoạn để duyệt.", http_status=403)
    return context, revision


class LegalRevisionChunkListView(APIView):
    """Đọc đoạn nguyên văn đã chuẩn bị; không tạo embedding từ endpoint đọc."""

    def get(self, request, document_id, revision_id):
        _, revision = _system_review_revision(request, document_id, revision_id)
        digest = revision_chunk_digest(revision)
        payload = _paginate(
            request, revision.chunks.select_related("section").order_by("ordinal", "id"),
            lambda chunk: {
                "chunkId": str(chunk.id), "ordinal": chunk.ordinal,
                "text": chunk.verbatim_text, "charStart": chunk.char_start, "charEnd": chunk.char_end,
                "citationLabel": chunk.section.citation_label if chunk.section else "",
                "pageNumber": chunk.section.page_number if chunk.section else None,
            })
        payload.update(chunkDigest=digest, embeddingStatus=review_embedding_status(revision, digest),
                       sourceUrl=revision.source_url, sourceSha256=revision.source_sha256,
                       qaQuestionEnabled=settings.LEGAL_QA_QUESTION_ENABLED)
        return data_response(payload)


class LegalRevisionTestQuestionView(APIView):
    """POST without writes, limited to the approved revision visible to the verified System actor."""
    parser_classes = [JSONParser]

    def post(self, request, document_id, revision_id):
        context, revision = _system_review_revision(request, document_id, revision_id)
        serializer = LegalRevisionQuestionDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        self.verified_subject = context.subject
        throttle = _RevisionQuestionThrottle()
        if not throttle.allow_request(request, self):
            self.throttled(request, throttle.wait())
        payload = test_revision_question(
            revision, serializer.validated_data["expectedChunkDigest"], serializer.validated_data["question"])
        response = data_response(payload)
        response["Cache-Control"] = "no-store"
        return response


class LegalRevisionReviewView(APIView):
    """POST .../revisions/{revisionId}/reviews (MCS-08, APPROVE != PUBLISH)."""

    def post(self, request, document_id, revision_id):
        context = require_permission(request, "machine.legal.approve",
                                     "legal_document", str(document_id))
        _get_visible_document(context, document_id)
        serializer = ReviewLegalRevisionRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        review = review_legal_revision(
            context.subject, document_id, revision_id,
            serializer.validated_data["decision"],
            serializer.validated_data["note"],
            expected_chunk_digest=serializer.validated_data.get("expectedChunkDigest"),
            owner_self_review_allowed=context.owner_self_review_allowed)
        payload = _revision_payload(review.revision)
        payload["reviewId"] = str(review.id)
        payload["status"] = review.revision.review_status
        return data_response(payload)


class LegalRelationView(APIView):
    """GET/POST /api/v1/legal-documents/{documentId}/relations (MCS-28)."""

    def get(self, request, document_id):
        context = require_permission(request, "machine.legal.search",
                                     "legal_document", str(document_id))
        _get_visible_document(context, document_id)
        queryset = LegalRelation.objects.filter(
            models.Q(from_revision__document_id=document_id)
            | models.Q(to_revision__document_id=document_id)
        ).order_by("-created_at")
        relation_status = _filter_enum(
            request, "status", LegalRelation.Status.values)
        if relation_status:
            queryset = queryset.filter(status=relation_status)
        relation_type = _filter_enum(
            request, "relationType", LegalRelation.RelationType.values)
        if relation_type:
            queryset = queryset.filter(relation_type=relation_type)
        return data_response(_paginate(request, queryset, _relation_payload))

    def post(self, request, document_id):
        context = require_permission(request, "machine.legal.relations.manage",
                                     "legal_document", str(document_id))
        _get_visible_document(context, document_id)
        serializer = CreateRelationRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        relation = create_relation(
            context.subject, document_id, data["fromRevisionId"],
            data["toRevisionId"], data["relationType"], data["effectiveAt"],
            data["sourceSectionId"])
        return data_response(_relation_payload(relation),
                             status.HTTP_201_CREATED)


class LegalRelationReviewView(APIView):
    """POST .../relations/{relationId}/reviews (v1.1, MCS-28)."""

    def post(self, request, document_id, relation_id):
        context = require_permission(request, "machine.legal.relations.manage",
                                     "legal_document", str(document_id))
        _get_visible_document(context, document_id)
        serializer = ReviewRelationRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        relation = review_relation(
            context.subject, document_id, relation_id,
            serializer.validated_data["decision"],
            serializer.validated_data["note"])
        return data_response(_relation_payload(relation))


class KnowledgeUnitListView(APIView):
    """GET/POST /api/v1/knowledge-units (KR-01/KR-02, v1.1).

    GET mặc định chỉ bản PUBLISHED đúng hiệu lực/scope; quản trị hệ thống
    lọc status khác để rà draft, draft không vào retrieval.
    """

    def get(self, request):
        context = require_permission(request, "machine.legal.search")
        effective_at = _parse_date(request.query_params.get("effectiveAt"))
        unit_status = _filter_enum(request, "status",
                                   KnowledgeUnit.Status.values)
        if unit_status and unit_status != KnowledgeUnit.Status.PUBLISHED:
            if not context.is_system_actor:
                raise MachineServiceError(
                    "FORBIDDEN", "Chỉ system actor rà Knowledge Unit chưa publish.",
                    http_status=403)
            queryset = KnowledgeUnit.objects.filter(
                status=unit_status).prefetch_related("source_sections")
        else:
            queryset = published_knowledge_units_as_of(
                effective_at, context.merchant_id)
        return data_response(_paginate(
            request, queryset.order_by("-created_at"), _unit_payload))

    def post(self, request):
        context = require_permission(request, "machine.legal.create")
        serializer = CreateKnowledgeUnitRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        merchant_id = _resolve_merchant_scope(
            context, request.data.get("merchantId", ""))
        unit = create_knowledge_unit(
            context.subject, data["unitType"], data["title"],
            data["definition"], data["sourceSectionIds"], data["applicability"],
            data["effectiveFrom"], data["effectiveTo"], data["knowledgeKind"],
            merchant_id, data["policyVersionRef"])
        return data_response(_unit_payload(unit), status.HTTP_201_CREATED)


class KnowledgeUnitReviewView(APIView):
    """POST /api/v1/knowledge-units/{unitId}/reviews (SUBMIT/APPROVE/...)."""

    def post(self, request, unit_id):
        context = require_permission(request, "machine.legal.approve",
                                     "knowledge_unit", str(unit_id))
        serializer = ReviewKnowledgeUnitRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        unit = review_knowledge_unit(
            context.subject, unit_id, serializer.validated_data["decision"])
        return data_response(_unit_payload(unit))


class LegalSearchView(APIView):
    """GET /api/v1/legal-search?q=&effectiveAt= (MCS-26, as-of).

    Chỉ chunk PUBLISHED thuộc index ACTIVE, đúng hiệu lực và scope; thiếu
    effectiveAt nghĩa là hôm nay. Hybrid dense+sparse + rerank ở MCS-41.
    """

    def get(self, request):
        context = require_permission(request, "machine.legal.search")
        query = request.query_params.get("q", "").strip()
        effective_at = _parse_date(request.query_params.get("effectiveAt"))
        chunks = published_chunks_as_of(effective_at, context.merchant_id)
        if query:
            chunks = chunks.filter(verbatim_text__icontains=query)
        limit = parse_limit(request)
        items = [{
            "documentRevisionId": str(chunk.revision_id),
            "sectionId": str(chunk.section_id) if chunk.section_id else None,
            "title": chunk.revision.document.title,
            "citation": chunk.section.citation_label if chunk.section else "",
            "excerpt": chunk.verbatim_text[:500],
            "charStart": chunk.char_start, "charEnd": chunk.char_end,
            "sourceUrl": chunk.revision.source_url,
        } for chunk in chunks[:limit]]
        return data_response(items)


class _PublicLegalSearchThrottle(SimpleRateThrottle):
    """Giới hạn tần suất cho endpoint anonymous, không cần cấu hình global."""

    scope = "public_legal_search"
    rate = "30/min"

    def get_cache_key(self, request, view):
        return self.cache_format % {
            "scope": self.scope, "ident": self.get_ident(request)}


class PublicLegalSearchView(APIView):
    """GET /api/v1/public/legal-search?q=&effectiveAt= (DEC-AUTH-09).

    Anonymous landing AI chỉ được tra cứu kiến thức công khai: chunk
    PUBLISHED thuộc index ACTIVE và scope hệ thống (merchant rỗng).
    Không nhận merchantId/tenant từ client, không dữ liệu nghiệp vụ,
    không mutation/tool. Endpoint authenticated legal-search giữ nguyên
    kiểm quyền machine.legal.search và scope merchant đã xác minh.
    """

    authentication_classes = []
    permission_classes = [AllowAny]
    throttle_classes = [_PublicLegalSearchThrottle]

    def get(self, request):
        query = request.query_params.get("q", "").strip()
        if not query:
            raise MachineServiceError(
                "VALIDATION_ERROR", "Thiếu từ khóa tra cứu q.",
                http_status=400)
        effective_at = _parse_date(request.query_params.get("effectiveAt"))
        # merchant_id=None: service chỉ trả scope hệ thống, không merchant.
        chunks = published_chunks_as_of(effective_at, None).filter(
            verbatim_text__icontains=query)
        limit = parse_limit(request, default=10, maximum=10)
        items = [{
            "documentRevisionId": str(chunk.revision_id),
            "sectionId": str(chunk.section_id) if chunk.section_id else None,
            "title": chunk.revision.document.title,
            "citation": chunk.section.citation_label if chunk.section else "",
            "excerpt": chunk.verbatim_text[:300],
            "sourceUrl": chunk.revision.source_url,
        } for chunk in chunks[:limit]]
        return data_response(items)


class IndexReleaseListView(APIView):
    """GET/POST /api/v1/legal-index-releases (v1.1 list + build STAGING).

    Build đồng bộ từ chunk đã có embedding trả 201; embedding async do
    worker đảm nhiệm ngoài endpoint này, không fake 202.
    """

    def get(self, request):
        context = require_permission(request, "machine.legal.index.release")
        queryset = LegalIndexRelease.objects.all() \
            if scope_allows(context, None, None, None) \
            else LegalIndexRelease.objects.none()
        queryset = queryset.order_by("-created_at")
        release_status = _filter_enum(
            request, "status", LegalIndexRelease.Status.values)
        if release_status:
            queryset = queryset.filter(status=release_status)
        return data_response(_paginate(request, queryset, _release_payload))

    def post(self, request):
        context = require_permission(request, "machine.legal.index.release")
        if not context.is_system_actor:
            raise MachineServiceError("FORBIDDEN", "Chỉ System được quản lý chỉ mục pháp lý.", http_status=403)
        serializer = BuildIndexReleaseRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        release = build_index_release(
            context.subject, serializer.validated_data["embeddingModel"])
        return data_response(_release_payload(release),
                             status.HTTP_201_CREATED)


class IndexReleaseDetailView(APIView):
    """GET /api/v1/legal-index-releases/{releaseId} (v1.1)."""

    def get(self, request, release_id):
        context = require_permission(request, "machine.legal.index.release",
                                     "legal_index_release", str(release_id))
        release = LegalIndexRelease.objects.filter(id=release_id).first() \
            if scope_allows(context, None, None, None) else None
        if release is None:
            raise not_found("Không tìm thấy index release.")
        return data_response(_release_payload(release))


class IndexReleaseActivateView(APIView):
    """POST /api/v1/legal-index-releases/{releaseId}/activate (MCS-32).

    Publish nguyên tử đồng bộ trả 200 (v1.1; 202 chỉ async admission).
    """

    def post(self, request, release_id):
        context = require_permission(request, "machine.legal.index.release")
        if not context.is_system_actor:
            raise MachineServiceError("FORBIDDEN", "Chỉ System được quản lý chỉ mục pháp lý.", http_status=403)
        serializer = IndexReleaseCommandDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        release = activate_index_release(
            context.subject, release_id,
            serializer.validated_data["expectedCurrentReleaseId"])
        return data_response(_release_payload(release))


class IndexReleaseRollbackView(APIView):
    """POST /api/v1/legal-index-releases/{releaseId}/rollback (MCS-32, 200)."""

    def post(self, request, release_id):
        context = require_permission(request, "machine.legal.index.release")
        if not context.is_system_actor:
            raise MachineServiceError("FORBIDDEN", "Chỉ System được quản lý chỉ mục pháp lý.", http_status=403)
        release = rollback_index_release(context.subject, release_id)
        return data_response(_release_payload(release))
