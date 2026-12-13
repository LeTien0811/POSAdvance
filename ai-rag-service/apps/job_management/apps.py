from django.apps import AppConfig


class JobManagementConfig(AppConfig):
    """Cấu hình Django app job_management; mỗi module chỉ ghi bảng của chính nó."""

    default_auto_field = "django.db.models.BigAutoField"
    name = "apps.job_management"
    label = "job_management"
