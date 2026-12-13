import uuid
from django.db import migrations, models


class Migration(migrations.Migration):

    initial = True

    dependencies = [
    ]

    operations = [
        migrations.CreateModel(
            name='IdempotencyRecord',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('actor_subject', models.CharField(db_index=True, max_length=256)),
                ('endpoint', models.CharField(max_length=256)),
                ('idempotency_key', models.CharField(max_length=256)),
                ('payload_hash', models.CharField(max_length=64)),
                ('resource_id', models.CharField(blank=True, max_length=256)),
                ('response_status', models.PositiveIntegerField(default=0)),
            ],
            options={
                'constraints': [models.UniqueConstraint(fields=('actor_subject', 'endpoint', 'idempotency_key'), name='uniq_idempotency_actor_endpoint_key')],
            },
        ),
    ]
