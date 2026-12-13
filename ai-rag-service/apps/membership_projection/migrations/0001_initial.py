import uuid
from django.db import migrations, models


class Migration(migrations.Migration):

    initial = True

    dependencies = [
    ]

    operations = [
        migrations.CreateModel(
            name='MembershipReconciliation',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('source', models.CharField(max_length=16)),
                ('scope_id', models.CharField(blank=True, max_length=256)),
                ('mode', models.CharField(choices=[('DIFF_ONLY', 'Diff Only'), ('REPAIR', 'Repair')], default='DIFF_ONLY', max_length=32)),
                ('status', models.CharField(choices=[('QUEUED', 'Queued'), ('RUNNING', 'Running'), ('COMPLETED', 'Completed'), ('FAILED', 'Failed')], db_index=True, default='QUEUED', max_length=32)),
                ('differences', models.PositiveIntegerField(default=0)),
                ('requested_by_subject', models.CharField(max_length=256)),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='MembershipSyncCursor',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('source', models.CharField(max_length=64, unique=True)),
                ('last_event_id', models.CharField(blank=True, max_length=256)),
                ('last_source_version', models.BigIntegerField(default=0)),
                ('updated_at', models.DateTimeField(auto_now=True)),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='MemberProjection',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('source', models.CharField(choices=[('MERCHANT', 'Merchant'), ('SYSTEM', 'System')], db_index=True, max_length=16)),
                ('membership_id', models.CharField(db_index=True, max_length=256)),
                ('user_id', models.CharField(db_index=True, max_length=256)),
                ('group_id', models.CharField(blank=True, db_index=True, max_length=128)),
                ('merchant_id', models.CharField(blank=True, db_index=True, max_length=128)),
                ('store_id', models.CharField(blank=True, max_length=128)),
                ('role_refs', models.JSONField(default=list)),
                ('status', models.CharField(choices=[('ACTIVE', 'Active'), ('INACTIVE', 'Inactive'), ('REVOKED', 'Revoked')], default='ACTIVE', max_length=16)),
                ('source_version', models.BigIntegerField(default=0)),
                ('synced_at', models.DateTimeField(auto_now=True)),
            ],
            options={
                'constraints': [models.UniqueConstraint(fields=('source', 'membership_id'), name='uniq_projection_source_member')],
            },
        ),
    ]
