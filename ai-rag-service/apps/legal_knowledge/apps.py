from django.apps import AppConfig


class LegalKnowledgeConfig(AppConfig):
    """Cấu hình Django app legal_knowledge; mỗi module chỉ ghi bảng của chính nó."""

    default_auto_field = "django.db.models.BigAutoField"
    name = "apps.legal_knowledge"
    label = "legal_knowledge"
