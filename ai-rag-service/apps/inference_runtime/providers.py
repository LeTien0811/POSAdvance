"""Cổng provider embedding/reranker/LLM và adapter (MCS-23, 24, 41, 42).

Baseline: BGE-M3 (embedding 1024), BGE-Reranker-v2-m3, Qwen3-4B,
Gemma 3 4B QAT. Ollama/GPT-OSS/cloud chỉ qua adapter; thiếu cấu hình thì
ném ProviderNotConfigured, tuyệt đối không sinh vector/câu trả lời giả.
Giữ abstraction của ứng viên vòng trước, đổi mặc định sang baseline đặc tả.
"""
from __future__ import annotations

import hashlib
import json
import math
import urllib.request
from abc import ABC, abstractmethod

from django.conf import settings


class ProviderNotConfigured(Exception):
    """Provider chưa cấu hình/không tới được: fail rõ ràng, không fake inference."""


class EmbeddingProvider(ABC):
    """Cổng embedding; implementation thật là BGE-M3 qua runtime nội bộ."""

    dimensions = 1024

    @abstractmethod
    def embed(self, texts: list[str]) -> list[list[float]]:
        ...


class RerankerProvider(ABC):
    """Cổng rerank (BGE-Reranker-v2-m3): chỉ xếp hạng đoạn đã được phép."""

    @abstractmethod
    def rerank(self, query: str, texts: list[str]) -> list[float]:
        ...


class LlmProvider(ABC):
    """Cổng sinh văn bản; model cụ thể do runtime profile/release quyết định."""

    @abstractmethod
    def complete(self, system_prompt: str, user_prompt: str,
                 max_tokens: int = 1024) -> str:
        ...


def _post_json(url: str, payload: dict, headers: dict | None = None,
               timeout: float = 60) -> dict:
    """POST JSON có timeout giới hạn; lỗi mạng để caller xử lý retry/DLQ."""
    request = urllib.request.Request(
        url, data=json.dumps(payload).encode(),
        headers={"Content-Type": "application/json", **(headers or {})},
        method="POST")
    with urllib.request.urlopen(request, timeout=timeout) as response:
        return json.loads(response.read().decode())


class OllamaEmbeddingProvider(EmbeddingProvider):
    """Adapter Ollama cho embedding local (model do env cấu hình)."""

    def __init__(self, base_url: str, model: str):
        self.base_url = base_url.rstrip("/")
        self.model = model

    def embed(self, texts):
        vectors = []
        for text in texts:
            data = _post_json(f"{self.base_url}/api/embeddings",
                              {"model": self.model, "prompt": text})
            vectors.append([float(value) for value in data["embedding"]])
        return vectors


class OllamaLlmProvider(LlmProvider):
    """Adapter Ollama cho LLM local (Qwen/Gemma/GPT-OSS tùy artifact đã duyệt)."""

    def __init__(self, base_url: str, model: str):
        self.base_url = base_url.rstrip("/")
        self.model = model

    def complete(self, system_prompt, user_prompt, max_tokens=1024):
        data = _post_json(f"{self.base_url}/api/chat", {
            "model": self.model, "stream": False,
            "options": {"num_predict": max_tokens},
            "messages": [{"role": "system", "content": system_prompt},
                         {"role": "user", "content": user_prompt}]})
        return data["message"]["content"]


class CloudLlmProvider(LlmProvider):
    """Adapter cloud tương thích OpenAI; key chỉ từ env, thiếu key thì từ chối."""

    def __init__(self, base_url: str, api_key: str, model: str):
        self.base_url = base_url.rstrip("/")
        self.api_key = api_key
        self.model = model

    def complete(self, system_prompt, user_prompt, max_tokens=1024):
        if not (self.base_url and self.api_key):
            raise ProviderNotConfigured("Chưa cấu hình cloud LLM (thiếu endpoint/key).")
        data = _post_json(f"{self.base_url}/chat/completions", {
            "model": self.model, "max_tokens": max_tokens,
            "messages": [{"role": "system", "content": system_prompt},
                         {"role": "user", "content": user_prompt}]},
            {"Authorization": f"Bearer {self.api_key}"})
        return data["choices"][0]["message"]["content"]


class LocalRuntimeLlmProvider(LlmProvider):
    """Cổng tới GPU worker nội bộ (llama.cpp/Transformers) qua HTTP nội bộ.

    Worker thật chưa triển khai trong ứng viên; chưa cấu hình URL thì từ chối
    thay vì giả lập inference.
    """

    def __init__(self, base_url: str, model: str):
        self.base_url = base_url.rstrip("/")
        self.model = model

    def complete(self, system_prompt, user_prompt, max_tokens=1024):
        if not self.base_url:
            raise ProviderNotConfigured("Chưa cấu hình GPU runtime nội bộ.")
        data = _post_json(f"{self.base_url}/v1/chat/completions", {
            "model": self.model, "max_tokens": max_tokens,
            "messages": [{"role": "system", "content": system_prompt},
                         {"role": "user", "content": user_prompt}]})
        return data["choices"][0]["message"]["content"]


class HashEmbeddingTestDouble(EmbeddingProvider):
    """TEST DOUBLE: vector hash xác định cho unit test, không phải embedding thật."""

    def __init__(self, dimensions: int = 1024):
        self.dimensions = dimensions

    def embed(self, texts):
        vectors = []
        for text in texts:
            digest = hashlib.sha256(text.encode()).digest()
            vector = [(digest[i % len(digest)] / 255.0) - 0.5
                      for i in range(self.dimensions)]
            norm = math.sqrt(sum(v * v for v in vector)) or 1.0
            vectors.append([v / norm for v in vector])
        return vectors


class EchoLlmTestDouble(LlmProvider):
    """TEST DOUBLE: trả marker rõ ràng, không phải câu trả lời LLM."""

    def complete(self, system_prompt, user_prompt, max_tokens=1024):
        return "[TEST DOUBLE - không phải inference thật] " + user_prompt[:200]


def get_embedding_provider() -> EmbeddingProvider:
    """Chọn embedding provider theo env; mặc định BGE-M3 qua Ollama local."""
    if settings.EMBEDDING_PROVIDER == "ollama":
        return OllamaEmbeddingProvider(settings.OLLAMA_BASE_URL,
                                       settings.EMBEDDING_MODEL)
    raise ProviderNotConfigured(
        f"Embedding provider chưa hỗ trợ: {settings.EMBEDDING_PROVIDER}")


def get_llm_provider() -> LlmProvider:
    """Chọn LLM provider theo env; test double không bao giờ là mặc định."""
    if settings.LLM_PROVIDER == "ollama":
        return OllamaLlmProvider(settings.OLLAMA_BASE_URL, settings.LLM_MODEL)
    if settings.LLM_PROVIDER == "cloud":
        return CloudLlmProvider(settings.CLOUD_LLM_BASE_URL,
                                settings.CLOUD_LLM_API_KEY, settings.LLM_MODEL)
    if settings.LLM_PROVIDER == "local_runtime":
        return LocalRuntimeLlmProvider(settings.GPU_RUNTIME_URL, settings.LLM_MODEL)
    raise ProviderNotConfigured(f"LLM provider chưa hỗ trợ: {settings.LLM_PROVIDER}")


def get_reranker_provider() -> RerankerProvider:
    """Reranker BGE-Reranker-v2-m3 chờ runtime CPU; chưa cấu hình thì báo rõ
    để pipeline bỏ qua rerank có kiểm soát thay vì bịa điểm số."""
    raise ProviderNotConfigured("Chưa cấu hình reranker BGE-Reranker-v2-m3.")
