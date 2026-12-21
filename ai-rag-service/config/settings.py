"""Cấu hình Machine Service: env-driven, fail-closed.

Không secret thật trong source. Thiếu Keycloak/Authorization thì API từ
chối (fail-closed), không cấp quyền giả. Model baseline theo đặc tả:
BGE-M3 + BGE-Reranker-v2-m3 + Qwen3-4B / Gemma 3 4B QAT (chưa chọn thắng).
"""
import json
import os
from pathlib import Path
from urllib.parse import unquote, urlparse

BASE_DIR = Path(__file__).resolve().parent.parent
SECRET_KEY = os.environ.get("DJANGO_SECRET_KEY", "")
DEBUG = os.environ.get("DJANGO_DEBUG", "false").lower() == "true"
ALLOWED_HOSTS = [host for host in
                 os.environ.get("DJANGO_ALLOWED_HOSTS", "localhost").split(",")
                 if host]

INSTALLED_APPS = [
    "django.contrib.contenttypes",
    "django.contrib.auth",
    "rest_framework",
    "pgvector.django",
    "apps.common",
    "apps.rule_governance",
    "apps.legal_knowledge",
    "apps.ai_orchestration",
    "apps.model_lifecycle",
    "apps.inference_runtime",
    "apps.job_management",
    "apps.membership_projection",
    "apps.document_workspace",
    "apps.conversation",
    "apps.data_governance",
]
MIDDLEWARE = [
    "apps.common.context.MachineTraceMiddleware",
    "django.middleware.common.CommonMiddleware",
]
ROOT_URLCONF = "config.urls"
WSGI_APPLICATION = "config.wsgi.application"
ASGI_APPLICATION = "config.asgi.application"
USE_TZ = True
DEFAULT_AUTO_FIELD = "django.db.models.BigAutoField"


def _database():
    """PostgreSQL + pgvector là đích; sqlite chỉ cho kiểm tra tĩnh local,
    không bao giờ chứa tài liệu tenant thật."""
    url = os.environ.get("DATABASE_URL", "")
    if not url:
        return {"default": {"ENGINE": "django.db.backends.sqlite3",
                            "NAME": BASE_DIR / "db.local.sqlite3"}}
    parsed = urlparse(url)
    return {"default": {
        "ENGINE": "django.db.backends.postgresql",
        "NAME": unquote(parsed.path.lstrip("/")),
        "USER": unquote(parsed.username or ""),
        "PASSWORD": unquote(parsed.password or ""),
        "HOST": parsed.hostname or "",
        "PORT": str(parsed.port or 5432)}}


DATABASES = _database()

REST_FRAMEWORK = {
    "DEFAULT_AUTHENTICATION_CLASSES": [
        "apps.common.authentication.KeycloakJWTAuthentication"],
    "DEFAULT_PERMISSION_CLASSES": ["rest_framework.permissions.IsAuthenticated"],
    "DEFAULT_RENDERER_CLASSES": ["rest_framework.renderers.JSONRenderer"],
    "EXCEPTION_HANDLER": "apps.common.errors.machine_exception_handler",
}

# Identity (Keycloak) và Authorization (Java Core) — nguồn cấp quyền duy nhất.
KEYCLOAK_ISSUER = os.environ.get("KEYCLOAK_ISSUER", "")
KEYCLOAK_AUDIENCE = os.environ.get("KEYCLOAK_AUDIENCE", "")
KEYCLOAK_JWKS_URL = os.environ.get("KEYCLOAK_JWKS_URL", "")
CORE_AUTH_URL = os.environ.get("CORE_AUTH_URL", "")
CORE_AUTH_TIMEOUT_SECONDS = float(os.environ.get("CORE_AUTH_TIMEOUT_SECONDS", "5"))
CORE_CHAT_TOKEN_URL = os.environ.get("CORE_CHAT_TOKEN_URL", "")
CORE_CHAT_CLIENT_ID = os.environ.get("CORE_CHAT_CLIENT_ID", "")
CORE_CHAT_SECRET_FILE = os.environ.get("CORE_CHAT_SECRET_FILE", "")
# Bind từng client worker với subject service account đã được xác minh.
WORKER_SERVICE_IDENTITIES = json.loads(os.environ.get("WORKER_SERVICE_IDENTITIES", "{}"))
WORKER_HEARTBEAT_STALE_SECONDS = int(os.environ.get("WORKER_HEARTBEAT_STALE_SECONDS", "90"))
AI_REQUEST_LEASE_SECONDS = int(os.environ.get("AI_REQUEST_LEASE_SECONDS", "300"))

# Kafka: chưa cấu hình thì outbox chờ retry, không đánh dấu SENT giả.
KAFKA_BOOTSTRAP_SERVERS = os.environ.get("KAFKA_BOOTSTRAP_SERVERS", "")

# Model baseline nghiên cứu; đổi embedding model phải re-index (MCS-32).
EMBEDDING_PROVIDER = os.environ.get("EMBEDDING_PROVIDER", "ollama")
EMBEDDING_MODEL = os.environ.get("EMBEDDING_MODEL", "bge-m3")
EMBEDDING_DIMENSIONS = int(os.environ.get("EMBEDDING_DIMENSIONS", "1024"))
RERANKER_MODEL = os.environ.get("RERANKER_MODEL", "bge-reranker-v2-m3")
LLM_PROVIDER = os.environ.get("LLM_PROVIDER", "ollama")
LLM_MODEL = os.environ.get("LLM_MODEL", "qwen3:4b")
OLLAMA_BASE_URL = os.environ.get("OLLAMA_BASE_URL", "http://localhost:11434")
TAX_RAG_RUNTIME_ENABLED = os.environ.get("TAX_RAG_RUNTIME_ENABLED", "false").lower() == "true"
LEGAL_QA_QUESTION_ENABLED = os.environ.get("LEGAL_QA_QUESTION_ENABLED", "false").lower() == "true"
GPU_RUNTIME_URL = os.environ.get("GPU_RUNTIME_URL", "")
CLOUD_LLM_BASE_URL = os.environ.get("CLOUD_LLM_BASE_URL", "")
CLOUD_LLM_API_KEY = os.environ.get("CLOUD_LLM_API_KEY", "")

# Vận hành: giá trị mặc định ứng viên, chờ Owner chốt quota/threshold.
AI_MAX_PROMPT_CHARS = int(os.environ.get("AI_MAX_PROMPT_CHARS", "20000"))
AI_MAX_QUEUED_PER_MERCHANT = int(os.environ.get("AI_MAX_QUEUED_PER_MERCHANT", "5"))
AI_REQUEST_TIMEOUT_SECONDS = int(os.environ.get("AI_REQUEST_TIMEOUT_SECONDS", "900"))
GPU_MAX_CONCURRENT_GENERATIONS = int(
    os.environ.get("GPU_MAX_CONCURRENT_GENERATIONS", "1"))
GPU_LEASE_SECONDS = int(os.environ.get("GPU_LEASE_SECONDS", "300"))
JOB_MAX_ATTEMPTS = int(os.environ.get("JOB_MAX_ATTEMPTS", "3"))
JOB_RETRY_BASE_SECONDS = float(os.environ.get("JOB_RETRY_BASE_SECONDS", "5"))
JOB_RETRY_MAX_SECONDS = float(os.environ.get("JOB_RETRY_MAX_SECONDS", "300"))
RULE_FOUR_EYES = os.environ.get("RULE_FOUR_EYES", "true").lower() == "true"
LEGAL_FOUR_EYES = os.environ.get("LEGAL_FOUR_EYES", "true").lower() == "true"
