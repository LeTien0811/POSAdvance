"""Lưu fingerprint cho lần duyệt mới; không tự xác nhận các lượt duyệt lịch sử."""
from django.db import migrations, models


class Migration(migrations.Migration):
    dependencies = [("legal_knowledge", "0001_initial")]

    operations = [
        migrations.AddField(
            model_name="legalreview",
            name="chunk_digest",
            field=models.CharField(blank=True, default="", max_length=64),
        ),
    ]
