"""Phân loại nguồn phản hồi từ bằng chứng đã lưu, không suy từ nội dung model."""
import re

from .models import AiAnswerValidation, AiRequest


def answer_contract(request, answer: str, citations: list, validation=None) -> dict:
    if request is None:
        return {"answer": answer, "citations": citations}
    if request.request_type == AiRequest.RequestType.CHAT:
        response = {"requestType": "CHAT", "responseKind": "GENERAL", "answer": answer, "citations": []}
        if validation and "DETERMINISTIC_SYSTEM_GREETING" in validation.quality_flags:
            response["answerOrigin"] = "SYSTEM_GREETING"
        return response
    if request.request_type != AiRequest.RequestType.TAX_RAG:
        return {"requestType": request.request_type, "answer": answer, "citations": citations}

    status = validation.validation_status if validation else None
    snapshot = validation.evidence_snapshot if validation else None
    items = snapshot.items if snapshot else []
    def is_verified_citation(citation):
        i = citation.get("index")
        if type(i) is not int or not 1 <= i <= len(items):
            return False
        source = items[i - 1]
        return all(source.get(field) and source[field] == citation.get(field)
                   for field in ("legalRevisionId", "legalSectionId", "sourceUrl"))

    used = {int(index) for index in re.findall(r"\[(\d+)\]", answer)}
    citation_indices = [citation.get("index") for citation in citations]
    expected = list(range(1, len(citations) + 1))
    grounded = (
        status == AiAnswerValidation.ValidationStatus.PASS and snapshot is not None
        and request.index_release_id is not None
        and snapshot.index_release_id == request.index_release_id
        and bool(answer.strip()) and 1 <= len(citations) <= 5
        and citation_indices == expected and used == set(expected) and len(items) == len(citations)
        and all(map(is_verified_citation, citations))
    )
    return {
        "requestType": "TAX_RAG",
        "responseKind": "GROUNDED" if grounded else "INSUFFICIENT_EVIDENCE",
        "validationStatus": status,
        "indexReleaseId": str(request.index_release_id) if grounded else None,
        "answer": answer if grounded else "",
        "citations": citations if grounded else [],
    }
