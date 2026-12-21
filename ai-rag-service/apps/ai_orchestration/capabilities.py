"""Capability follows verified merchant scope and a real eligible active corpus."""


def assistant_capabilities(context=None):
    if context is None or context.is_system_actor or not context.merchant_id:
        return {"taxRag": False}
    from apps.legal_knowledge.tax_rag import tax_rag_available
    return {"taxRag": tax_rag_available()}
