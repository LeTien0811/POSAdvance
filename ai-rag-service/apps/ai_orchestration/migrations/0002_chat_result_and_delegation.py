from django.db import migrations, models


class Migration(migrations.Migration):
    dependencies = [("ai_orchestration", "0001_initial")]
    operations = [
        migrations.AddField(model_name="airequest", name="chat_delegation",
                            field=models.TextField(blank=True, default="")),
        migrations.AddField(model_name="airequest", name="standalone_answer",
                            field=models.TextField(blank=True, default="")),
    ]
