from django.apps import AppConfig


class InferenceRuntimeConfig(AppConfig):
    """Cấu hình Django app inference_runtime; mỗi module chỉ ghi bảng của chính nó."""

    default_auto_field = "django.db.models.BigAutoField"
    name = "apps.inference_runtime"
    label = "inference_runtime"
