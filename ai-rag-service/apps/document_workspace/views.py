"""API document_workspace (MCS-13–16, 25) theo Contract v1."""
from rest_framework import serializers, status
from rest_framework.views import APIView

from apps.common.authorization import require_permission
from apps.common.errors import MachineServiceError, not_found
from apps.common.responses import (data_response, list_response,
                                   parse_limit)

from .models import DocumentPurgeRun
from .services import (authorize_document_download, create_document,
                       create_document_revision, create_tax_draft,
                       get_document, get_document_revision, get_tax_draft,
                       list_document_revisions, list_documents,
                       list_tax_drafts, request_document_deletion)


class CreateDocumentRequestDTO(serializers.Serializer):
    title = serializers.CharField(max_length=512)
    documentType = serializers.CharField(required=False, default="UPLOAD")
    uploadId = serializers.CharField(max_length=512)
    contentBase64 = serializers.CharField(required=False, allow_blank=True, default="")


class CreateDocumentRevisionRequestDTO(serializers.Serializer):
    expectedRevisionNo = serializers.IntegerField()
    uploadId = serializers.CharField(max_length=512)
    reason = serializers.CharField(required=False, allow_blank=True, default="")


class TaxDraftRequestDTO(serializers.Serializer):
    taxPeriod = serializers.CharField(max_length=32)
    taxpayerType = serializers.CharField(max_length=64)
    templateKey = serializers.CharField(max_length=128)
    sourceRefs = serializers.ListField(child=serializers.CharField(),
                                       required=False, default=list)
    subjectRef = serializers.CharField(required=False, allow_blank=True, default="")
    calculationMethod = serializers.CharField(required=False, allow_blank=True,
                                              default="")
    templateVersion = serializers.CharField(required=False, allow_blank=True,
                                            default="")


def _document_payload(document) -> dict:
    """Payload tài liệu không chứa storage_ref/tenant nội bộ."""
    latest = document.revisions.order_by("-revision_no").first()
    return {"documentId": str(document.id), "title": document.title,
            "documentType": document.document_type, "status": document.status,
            "revisionNo": latest.revision_no if latest else None,
            "retentionUntil": document.retention_until.isoformat()
            if document.retention_until else None,
            "createdAt": document.created_at.isoformat(),
            "updatedAt": document.updated_at.isoformat()}


def _revision_payload(revision) -> dict:
    """Payload revision: checksum/mime/size, không lộ storage_ref."""
    return {"documentId": str(revision.document_id),
            "revisionNo": revision.revision_no, "sha256": revision.sha256,
            "mimeType": revision.mime_type, "sizeBytes": revision.size_bytes,
            "templateVersion": revision.template_version,
            "sourceCitationIds": revision.source_citation_ids,
            "createdAt": revision.created_at.isoformat()}


def _tax_draft_payload(draft) -> dict:
    """Khung thuế nháp: chủ thể/kỳ/phương pháp/nguồn, citation không bịa."""
    return {"taxDraftId": str(draft.id), "status": draft.review_state,
            "taxPeriod": draft.tax_period, "taxpayerType": draft.taxpayer_type,
            "subjectRef": draft.subject_ref,
            "calculationMethod": draft.calculation_method or None,
            "templateKey": draft.template_key,
            "templateVersion": draft.template_version,
            "sourceRefs": draft.source_refs, "citations": [],
            "missingFields": draft.missing_fields,
            "documentId": str(draft.document_id) if draft.document_id else None,
            "jobId": str(draft.job_id) if draft.job_id else None,
            "disclaimer": "Bản nháp chờ kiểm tra; không phải tờ khai đã nộp."}


class DocumentListView(APIView):
    """POST/GET /api/v1/documents (MCS-13, v1.1 BUG-007). uploadId là file
    đã xác thực/scan, không phải đường dẫn server tùy ý do client khai."""

    def get(self, request):
        context = require_permission(request, "machine.document.read")
        rows, next_cursor = list_documents(
            context, request.query_params.get("status", ""),
            request.query_params.get("documentType", ""),
            request.query_params.get("cursor", ""), parse_limit(request))
        return list_response([_document_payload(d) for d in rows], request,
                             next_cursor=next_cursor)

    def post(self, request):
        context = require_permission(request, "machine.document.create")
        serializer = CreateDocumentRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        document = create_document(
            context, data["title"], data["documentType"], data["uploadId"],
            data["contentBase64"].encode(), "application/octet-stream",
            request.headers.get("Idempotency-Key", ""))
        return data_response(_document_payload(document),
                             status.HTTP_201_CREATED)


class DocumentDetailView(APIView):
    """GET /api/v1/documents/{documentId} (v1.1); đọc khi model offline."""

    def get(self, request, document_id):
        context = require_permission(request, "machine.document.read",
                                     "document", str(document_id))
        return data_response(_document_payload(get_document(context, document_id)))


class DocumentDownloadView(APIView):
    """GET /api/v1/documents/{documentId}/download (DEC-18).

    Revalidate quyền + scope + retention/legal hold tại thời điểm tải.
    Chưa có object-storage signer contract nên fail-closed 503 sau khi đã
    cấp quyền; không bịa signed URL, không lộ storage_ref/tenant.
    """

    def get(self, request, document_id):
        context = require_permission(request, "machine.document.download",
                                     "document", str(document_id))
        revision_no = request.query_params.get("revisionNo")
        authorize_document_download(
            context, document_id,
            int(revision_no) if revision_no and revision_no.isdigit() else None)
        raise MachineServiceError(
            "DOWNLOAD_STORAGE_UNAVAILABLE",
            "Chưa có contract ký URL tải file từ object storage.",
            status.HTTP_503_SERVICE_UNAVAILABLE)


class DocumentRevisionView(APIView):
    """POST/GET /api/v1/documents/{documentId}/revisions (MCS-14, v1.1)."""

    def get(self, request, document_id):
        context = require_permission(request, "machine.document.read",
                                     "document", str(document_id))
        rows, next_cursor = list_document_revisions(
            context, document_id, request.query_params.get("cursor", ""),
            parse_limit(request))
        return list_response([_revision_payload(r) for r in rows], request,
                             next_cursor=next_cursor)

    def post(self, request, document_id):
        context = require_permission(request, "machine.document.update",
                                     "document", str(document_id))
        serializer = CreateDocumentRevisionRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        revision = create_document_revision(
            context, document_id, data["expectedRevisionNo"], data["uploadId"],
            b"", "application/octet-stream", data["reason"])
        return data_response({"documentId": str(document_id),
                              "revisionNo": revision.revision_no,
                              "status": "ACTIVE"}, status.HTTP_201_CREATED)


class DocumentDeletionView(APIView):
    """POST /api/v1/documents/{documentId}/deletion-requests (MCS-15): 202."""

    def post(self, request, document_id):
        context = require_permission(request, "machine.document.delete",
                                     "document", str(document_id))
        document = request_document_deletion(
            context, document_id, str(request.data.get("reason", "")))
        return data_response({"documentId": str(document.id),
                              "status": document.status,
                              "purgeScheduled": True},
                             status.HTTP_202_ACCEPTED)


class DocumentRevisionDetailView(APIView):
    """GET /api/v1/documents/{documentId}/revisions/{revisionNo} (v1.1)."""

    def get(self, request, document_id, revision_no):
        context = require_permission(request, "machine.document.read",
                                     "document", str(document_id))
        return data_response(_revision_payload(
            get_document_revision(context, document_id, revision_no)))


class TaxDraftView(APIView):
    """POST/GET /api/v1/tax-drafts (MCS-25, v1.1): 202 bản nháp."""

    def get(self, request):
        context = require_permission(request, "machine.tax_draft.read")
        rows, next_cursor = list_tax_drafts(
            context, request.query_params.get("status", ""),
            request.query_params.get("taxPeriod", ""),
            request.query_params.get("cursor", ""), parse_limit(request))
        return list_response([_tax_draft_payload(d) for d in rows], request,
                             next_cursor=next_cursor)

    def post(self, request):
        context = require_permission(request, "machine.tax_draft.create")
        serializer = TaxDraftRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        draft = create_tax_draft(context, data["taxPeriod"],
                                 data["taxpayerType"], data["templateKey"],
                                 data["sourceRefs"], data["subjectRef"],
                                 data["calculationMethod"],
                                 data["templateVersion"])
        payload = _tax_draft_payload(draft)
        payload["statusUrl"] = f"/api/v1/jobs/{draft.job_id}"
        return data_response(payload, status.HTTP_202_ACCEPTED)


class DocumentPurgeRunView(APIView):
    """GET /api/v1/admin/document-purge-runs/{runId} (MCS-16, chỉ xem kết quả)."""

    def get(self, request, run_id):
        require_permission(request, "machine.document.purge.read")
        run = DocumentPurgeRun.objects.filter(id=run_id).first()
        if run is None:
            raise not_found("Không tìm thấy purge run.")
        return data_response({
            "runId": str(run.id), "status": run.status, "dryRun": run.dry_run,
            "processed": run.processed, "purged": run.purged,
            "skippedHold": run.skipped_hold})

class TaxDraftDetailView(APIView):
    """GET /api/v1/tax-drafts/{taxDraftId} (v1.1); khác tenant trả 404."""

    def get(self, request, tax_draft_id):
        context = require_permission(request, "machine.tax_draft.read",
                                     "tax_draft", str(tax_draft_id))
        return data_response(_tax_draft_payload(
            get_tax_draft(context, tax_draft_id)))
