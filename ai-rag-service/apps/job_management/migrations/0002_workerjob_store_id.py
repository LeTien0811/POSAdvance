from django.db import migrations, models


class Migration(migrations.Migration):

    dependencies = [
        ('job_management', '0001_initial'),
    ]

    operations = [
        migrations.AddField(
            model_name='workerjob',
            name='store_id',
            field=models.CharField(blank=True, max_length=128, null=True),
        ),
    ]
