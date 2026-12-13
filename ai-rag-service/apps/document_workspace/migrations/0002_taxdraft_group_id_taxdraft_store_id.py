from django.db import migrations, models


class Migration(migrations.Migration):

    dependencies = [
        ('document_workspace', '0001_initial'),
    ]

    operations = [
        migrations.AddField(
            model_name='taxdraft',
            name='group_id',
            field=models.CharField(blank=True, max_length=128, null=True),
        ),
        migrations.AddField(
            model_name='taxdraft',
            name='store_id',
            field=models.CharField(blank=True, max_length=128, null=True),
        ),
    ]
