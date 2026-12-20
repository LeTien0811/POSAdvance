"""Capability có bằng chứng; không bật TAX_RAG chỉ vì model CHAT đã chạy."""
TAX_RAG_AVAILABLE = False


def assistant_capabilities() -> dict:
    # Chỉ chuyển True khi có ingestion embedding, retrieval và worker RAG đã nghiệm thu.
    return {"taxRag": TAX_RAG_AVAILABLE}
