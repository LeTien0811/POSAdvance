from django.apps import AppConfig


class CommonConfig(AppConfig):
    """Cấu hình Django app common; mỗi module chỉ ghi bảng của chính nó."""

    default_auto_field = "django.db.models.BigAutoField"
    name = "apps.common"
    label = "common"
