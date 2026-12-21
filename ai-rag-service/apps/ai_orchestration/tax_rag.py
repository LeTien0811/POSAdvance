"""Local Merchant TAX_RAG pilot. No access to tenant overlays or business facts."""
import hashlib
import logging
from urllib.parse import urlsplit
from uuid import UUID

from django.db import connection, transaction
from django.utils import timezone

from apps.common.errors import MachineServiceError
from apps.common.idempotency import actor_scope
from apps.conversation.models import Conversation

from .models import AiRequest, AiRequestStage, EvidenceSnapshot

logger = logging.getLogger(__name__)


def validate_tax_scope(context):
    if context.is_system_actor or not context.merchant_id:
        raise MachineServiceError("FORBIDDEN", "Tra cứu có nguồn cần ngữ cảnh bán hàng.", http_status=403)


def _set_state(row, state, error=""):
    from .services import _record_delivery
    row.status = state
    row.error_code = error
    row.version += 1
    row.save(update_fields=["status", "error_code", "version", "updated_at"])
    _record_delivery(row)
    return row


def _stop(row, state, code):
    AiRequestStage.objects.filter(request=row, status__in=[
        AiRequestStage.Status.PENDING, AiRequestStage.Status.RUNNING
    ]).update(status=AiRequestStage.Status.SKIPPED, finished_at=timezone.now())
    return _set_state(row, state, code)


def _conversation_active(row):
    return Conversation.objects.select_for_update().filter(
        pk=row.conversation_id, owner_subject=row.owner_subject,
        group_id=row.group_id, merchant_id=row.merchant_id, store_id=row.store_id,
        status=Conversation.Status.ACTIVE, purpose=Conversation.Purpose.CHAT).exists()


@transaction.atomic
def _claim(request_id):
    row = AiRequest.objects.select_for_update().get(pk=request_id)
    if row.status != AiRequest.Status.ROUTED or row.request_type != AiRequest.RequestType.TAX_RAG:
        return row, False
    if row.deadline_at and timezone.now() >= row.deadline_at:
        return _stop(row, AiRequest.Status.TIMED_OUT, "AI_REQUEST_TIMEOUT"), False
    if not _conversation_active(row):
        return _stop(row, AiRequest.Status.CANCELLED, "CONVERSATION_UNAVAILABLE"), False
    if connection.vendor == "postgresql":
        # Serialize global admissions for the single local RAG model, not CHAT workers.
        with connection.cursor() as cursor:
            cursor.execute("SELECT pg_advisory_xact_lock(hashtextextended(%s, 0))",
                           ["posadvance:tax-rag-inline-run:v1"])
    if AiRequest.objects.filter(request_type=AiRequest.RequestType.TAX_RAG,
            status__in=[AiRequest.Status.CPU_RUNNING, AiRequest.Status.CANCEL_REQUESTED],
            deadline_at__gt=timezone.now()).exclude(pk=row.pk).exists():
        return _stop(row, AiRequest.Status.FAILED, "RAG_BUSY"), False
    return _set_state(row, AiRequest.Status.CPU_RUNNING), True


@transaction.atomic
def expire_tax_rag(request_id):
    row = AiRequest.objects.select_for_update().get(pk=request_id)
    if (row.request_type == AiRequest.RequestType.TAX_RAG
            and row.status in [AiRequest.Status.ACCEPTED, AiRequest.Status.ROUTED,
                               AiRequest.Status.CPU_RUNNING, AiRequest.Status.CANCEL_REQUESTED]
            and row.deadline_at and timezone.now() >= row.deadline_at):
        if row.status == AiRequest.Status.CANCEL_REQUESTED:
            return _stop(row, AiRequest.Status.CANCELLED, "")
        return _stop(row, AiRequest.Status.TIMED_OUT, "AI_REQUEST_TIMEOUT")
    return row


@transaction.atomic
def _publish(request_id, outcome=None, problem=None):
    from apps.legal_knowledge.models import LegalDocumentRevision, LegalIndexRelease
    from apps.legal_knowledge.services import published_chunks_as_of
    from .services import complete_request

    row = AiRequest.objects.select_for_update().get(pk=request_id)
    if row.status == AiRequest.Status.CANCEL_REQUESTED:
        return _stop(row, AiRequest.Status.CANCELLED, "")
    if row.status != AiRequest.Status.CPU_RUNNING:
        return row
    if row.deadline_at and timezone.now() >= row.deadline_at:
        return _stop(row, AiRequest.Status.TIMED_OUT, "AI_REQUEST_TIMEOUT")
    if not _conversation_active(row):
        return _stop(row, AiRequest.Status.CANCELLED, "CONVERSATION_UNAVAILABLE")
    if problem:
        return _stop(row, AiRequest.Status.FAILED, problem)
    release = LegalIndexRelease.objects.select_for_update().filter(status=LegalIndexRelease.Status.ACTIVE).first()
    if not release or str(release.id) != outcome.get("indexReleaseId") or release.corpus_hash != outcome.get("corpusHash"):
        return _stop(row, AiRequest.Status.FAILED, "RAG_NOT_AVAILABLE")
    answer, evidence = "", []
    if outcome.get("outcome") == "ANSWERED":
        refs = outcome.get("citations")
        if not isinstance(refs, list) or not 1 <= len(refs) <= 5:
            return _stop(row, AiRequest.Status.FAILED, "INVALID_CITATION")
        records = []
        seen = set()
        for i, ref in enumerate(refs, 1):
            try:
                if not isinstance(ref, dict) or type(ref.get("index")) is not int or ref["index"] != i:
                    raise ValueError
                revision_id = UUID(ref["documentRevisionId"])
                chunk_id = UUID(ref["chunkId"])
                start, end = ref.get("charStart"), ref.get("charEnd")
                if type(start) is not int or type(end) is not int or start >= end:
                    raise ValueError
                identity = (revision_id, start, end)
                if identity in seen:
                    raise ValueError
                seen.add(identity)
                records.append((i, revision_id, chunk_id, start, end, ref))
            except (ValueError, KeyError, TypeError, AttributeError):
                return _stop(row, AiRequest.Status.FAILED, "INVALID_CITATION")

        revision_ids = {record[1] for record in records}
        locked_revisions = set(LegalDocumentRevision.objects.select_for_update()
                .filter(pk__in=revision_ids).order_by("pk").values_list("pk", flat=True))
        if locked_revisions != revision_ids:
            return _stop(row, AiRequest.Status.FAILED, "INVALID_CITATION")
        chunks = {item.pk: item for item in published_chunks_as_of(row.effective_at, None).filter(
            pk__in={record[2] for record in records}, index_memberships__release_id=release.id,
            revision__document__merchant_id="", revision__document__knowledge_kind="LEGAL",
        )}
        numbered = []
        for i, revision_id, chunk_id, start, end, ref in records:
            chunk = chunks.get(chunk_id)
            excerpt = ref.get("excerpt") or ""
            try:
                source = urlsplit(ref.get("sourceUrl") or "")
                source_ok = (source.scheme in ("https", "http") and bool(source.hostname)
                             and not source.username and not source.password)
            except (TypeError, ValueError):
                source_ok = False
            if (not source_ok or chunk is None or not isinstance(excerpt, str) or not 12 <= len(excerpt) <= 600
                    or not chunk.section_id or not chunk.char_start <= start < end <= chunk.char_end
                    or chunk.revision_id != revision_id
                    or str(chunk.section_id) != ref.get("sectionId")
                    or chunk.revision.source_url != ref.get("sourceUrl")
                    or hashlib.sha256(chunk.verbatim_text.encode()).hexdigest() != chunk.text_hash
                    or chunk.verbatim_text[start - chunk.char_start:end - chunk.char_start] != excerpt):
                return _stop(row, AiRequest.Status.FAILED, "INVALID_CITATION")
            numbered.append(f"{excerpt} [{i}]")
            evidence.append({
                "legalChunkId": str(chunk.pk), "legalRevisionId": str(chunk.revision_id),
                "legalSectionId": str(chunk.section_id), "citationLabel": chunk.section.citation_label,
                "sourceUrl": chunk.revision.source_url, "textHash": chunk.text_hash,
                "charStart": start, "charEnd": end, "text": excerpt,
            })
        answer = "\n".join(numbered)
        if answer != outcome.get("answer"):
            return _stop(row, AiRequest.Status.FAILED, "INVALID_CITATION")
    elif outcome.get("outcome") != "INSUFFICIENT_EVIDENCE":
        return _stop(row, AiRequest.Status.FAILED, "RAG_NOT_AVAILABLE")

    EvidenceSnapshot.objects.create(request=row, index_release_id=release.id, corpus_hash=release.corpus_hash,
                                    merchant_id=row.merchant_id, items=evidence)
    row.index_release_id = release.id
    row.save(update_fields=["index_release_id", "updated_at"])
    finished = complete_request(row.pk, answer)
    AiRequestStage.objects.filter(request=row, stage__in=[
        AiRequestStage.Stage.EMBED, AiRequestStage.Stage.RETRIEVE
    ]).update(status=AiRequestStage.Status.SUCCEEDED, finished_at=timezone.now())
    AiRequestStage.objects.filter(request=row, stage__in=[
        AiRequestStage.Stage.RERANK, AiRequestStage.Stage.GENERATE
    ]).update(status=AiRequestStage.Status.SKIPPED, finished_at=timezone.now())
    AiRequestStage.objects.filter(request=row, stage=AiRequestStage.Stage.VERIFY).update(
        status=(AiRequestStage.Status.SUCCEEDED if finished.status == AiRequest.Status.COMPLETED
                else AiRequestStage.Status.FAILED), finished_at=timezone.now())
    return finished


def run_tax_rag(request_id, reauthorize):
    """Claim once under lock; model plus live Core verification run outside transactions."""
    from apps.legal_knowledge.tax_rag import answer_tax_rag

    row, claimed = _claim(request_id)
    if not claimed:
        return row
    try:
        outcome = answer_tax_rag(row.prompt, row.merchant_id, row.effective_at)
        context = reauthorize()
        if actor_scope(context) != {key: getattr(row, key) for key in actor_scope(context)}:
            return _publish(request_id, problem="FORBIDDEN")
        return _publish(request_id, outcome=outcome)
    except MachineServiceError as exc:
        return _publish(request_id, problem=exc.code if exc.http_status in (401, 403) else "RAG_NOT_AVAILABLE")
    except Exception:
        # Never log prompt/retrieved personal content or return exception details to the client.
        logger.warning("Merchant TAX_RAG execution failed")
        return _publish(request_id, problem="RAG_NOT_AVAILABLE")
