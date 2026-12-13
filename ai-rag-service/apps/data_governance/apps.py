from django.apps import AppConfig


class DataGovernanceConfig(AppConfig):
    """Cấu hình Django app data_governance; mỗi module chỉ ghi bảng của chính nó."""

    default_auto_field = "django.db.models.BigAutoField"
    name = "apps.data_governance"
    label = "data_governance"
