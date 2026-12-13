import django.db.models.deletion
import uuid
from django.db import migrations, models


class Migration(migrations.Migration):

    initial = True

    dependencies = [
    ]

    operations = [
        migrations.CreateModel(
            name='AuditEvent',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('action', models.CharField(db_index=True, max_length=128)),
                ('actor_subject', models.CharField(blank=True, max_length=256)),
                ('group_id', models.CharField(blank=True, max_length=128)),
                ('merchant_id', models.CharField(blank=True, max_length=128)),
                ('store_id', models.CharField(blank=True, max_length=128)),
                ('resource_type', models.CharField(blank=True, max_length=128)),
                ('resource_id', models.CharField(blank=True, max_length=256)),
                ('trace_id', models.CharField(blank=True, db_index=True, max_length=64)),
                ('detail', models.JSONField(default=dict)),
            ],
            options={
                'ordering': ['-created_at'],
            },
        ),
        migrations.CreateModel(
            name='DataAccessRequest',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('kind', models.CharField(choices=[('ACCESS', 'Access'), ('EXPORT', 'Export'), ('DELETE', 'Delete')], max_length=16)),
                ('requester_subject', models.CharField(max_length=256)),
                ('merchant_id', models.CharField(blank=True, max_length=128)),
                ('status', models.CharField(default='PENDING', max_length=32)),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='LegalHold',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('resource_type', models.CharField(db_index=True, max_length=128)),
                ('resource_id', models.CharField(db_index=True, max_length=256)),
                ('status', models.CharField(choices=[('ACTIVE', 'Active'), ('RELEASED', 'Released')], default='ACTIVE', max_length=16)),
                ('reason', models.TextField()),
                ('placed_by_subject', models.CharField(max_length=256)),
                ('released_by_subject', models.CharField(blank=True, max_length=256)),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='DataPolicy',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('policy_key', models.CharField(max_length=128)),
                ('scope_type', models.CharField(default='SYSTEM', max_length=32)),
                ('scope_ref', models.CharField(blank=True, max_length=128)),
            ],
            options={
                'constraints': [models.UniqueConstraint(fields=('policy_key', 'scope_type', 'scope_ref'), name='uniq_data_policy_key_scope')],
            },
        ),
        migrations.CreateModel(
            name='DataPolicyRevision',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('revision_no', models.PositiveIntegerField()),
                ('retention_days', models.PositiveIntegerField(blank=True, null=True)),
                ('masking_rules', models.JSONField(default=dict)),
                ('effective_from', models.DateTimeField(blank=True, null=True)),
                ('status', models.CharField(choices=[('DRAFT', 'Draft'), ('APPROVED', 'Approved'), ('ACTIVE', 'Active'), ('RETIRED', 'Retired'), ('REJECTED', 'Rejected')], db_index=True, default='DRAFT', max_length=16)),
                ('created_by_subject', models.CharField(max_length=256)),
                ('approved_by_subject', models.CharField(blank=True, max_length=256)),
                ('activated_by_subject', models.CharField(blank=True, max_length=256)),
                ('reason', models.TextField(blank=True)),
                ('policy', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='revisions', to='data_governance.datapolicy')),
            ],
        ),
        migrations.CreateModel(
            name='RetentionExecution',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('owner_module', models.CharField(max_length=64)),
                ('dry_run', models.BooleanField(default=True)),
                ('processed', models.PositiveIntegerField(default=0)),
                ('purged', models.PositiveIntegerField(default=0)),
                ('skipped_hold', models.PositiveIntegerField(default=0)),
                ('status', models.CharField(default='COMPLETED', max_length=32)),
                ('policy_revision', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='executions', to='data_governance.datapolicyrevision')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.AddConstraint(
            model_name='datapolicyrevision',
            constraint=models.UniqueConstraint(fields=('policy', 'revision_no'), name='uniq_policy_revision_no'),
        ),
        migrations.AddConstraint(
            model_name='datapolicyrevision',
            constraint=models.UniqueConstraint(condition=models.Q(('status', 'ACTIVE')), fields=('policy',), name='uniq_active_policy_revision'),
        ),
    ]
