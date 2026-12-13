from django.apps import AppConfig


class MembershipProjectionConfig(AppConfig):
    """Cấu hình Django app membership_projection; mỗi module chỉ ghi bảng của chính nó."""

    default_auto_field = "django.db.models.BigAutoField"
    name = "apps.membership_projection"
    label = "membership_projection"
