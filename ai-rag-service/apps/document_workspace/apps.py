from django.apps import AppConfig


class DocumentWorkspaceConfig(AppConfig):
    """Cấu hình Django app document_workspace; mỗi module chỉ ghi bảng của chính nó."""

    default_auto_field = "django.db.models.BigAutoField"
    name = "apps.document_workspace"
    label = "document_workspace"
