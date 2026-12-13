"""DTO camelCase cho data_governance (Contract v1: MCS-34)."""
from rest_framework import serializers


class CreateDataPolicyRequestDTO(serializers.Serializer):
    policyKey = serializers.CharField(max_length=128)
    scopeType = serializers.ChoiceField(
        choices=["SYSTEM", "GROUP", "MERCHANT", "STORE"],
        required=False, default="SYSTEM")
    scopeRef = serializers.CharField(max_length=128, required=False, allow_blank=True, default="")
    retentionDays = serializers.IntegerField(required=False, allow_null=True, default=None)
    maskingRules = serializers.DictField(required=False, default=dict)
    reason = serializers.CharField(required=False, allow_blank=True, default="")
