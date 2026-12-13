from django.apps import AppConfig


class RuleGovernanceConfig(AppConfig):
    """Cấu hình Django app rule_governance; mỗi module chỉ ghi bảng của chính nó."""

    default_auto_field = "django.db.models.BigAutoField"
    name = "apps.rule_governance"
    label = "rule_governance"
