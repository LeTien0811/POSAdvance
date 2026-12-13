from django.apps import AppConfig


class ConversationConfig(AppConfig):
    """Cấu hình Django app conversation; mỗi module chỉ ghi bảng của chính nó."""

    default_auto_field = "django.db.models.BigAutoField"
    name = "apps.conversation"
    label = "conversation"
