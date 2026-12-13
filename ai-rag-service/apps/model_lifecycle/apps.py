from django.apps import AppConfig


class ModelLifecycleConfig(AppConfig):
    """Cấu hình Django app model_lifecycle; mỗi module chỉ ghi bảng của chính nó."""

    default_auto_field = "django.db.models.BigAutoField"
    name = "apps.model_lifecycle"
    label = "model_lifecycle"
