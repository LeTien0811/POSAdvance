from django.apps import AppConfig


class AiOrchestrationConfig(AppConfig):
    """Cấu hình Django app ai_orchestration; mỗi module chỉ ghi bảng của chính nó."""

    default_auto_field = "django.db.models.BigAutoField"
    name = "apps.ai_orchestration"
    label = "ai_orchestration"
