import django.db.models.deletion
import uuid
from django.db import migrations, models


class Migration(migrations.Migration):

    initial = True

    dependencies = [
    ]

    operations = [
        migrations.CreateModel(
            name='DocumentPurgeRun',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('policy_id', models.UUIDField(blank=True, null=True)),
                ('dry_run', models.BooleanField(default=True)),
                ('status', models.CharField(default='COMPLETED', max_length=16)),
                ('processed', models.PositiveIntegerField(default=0)),
                ('purged', models.PositiveIntegerField(default=0)),
                ('skipped_hold', models.PositiveIntegerField(default=0)),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='DocumentRecord',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('group_id', models.CharField(blank=True, max_length=128)),
                ('merchant_id', models.CharField(blank=True, db_index=True, max_length=128)),
                ('store_id', models.CharField(blank=True, max_length=128)),
                ('owner_subject', models.CharField(db_index=True, max_length=256)),
                ('title', models.CharField(max_length=512)),
                ('document_type', models.CharField(choices=[('TAX_DRAFT', 'Tax Draft'), ('LETTER', 'Letter'), ('TEMPLATE', 'Template'), ('UPLOAD', 'Upload')], default='UPLOAD', max_length=32)),
                ('status', models.CharField(choices=[('ACTIVE', 'Active'), ('DELETED', 'Deleted'), ('PURGE_PENDING', 'Purge Pending'), ('PURGED', 'Purged')], default='ACTIVE', max_length=16)),
                ('retention_until', models.DateTimeField(blank=True, null=True)),
                ('idempotency_key', models.CharField(blank=True, max_length=256)),
                ('payload_hash', models.CharField(blank=True, max_length=64)),
            ],
            options={
                'constraints': [models.UniqueConstraint(condition=models.Q(('idempotency_key__gt', '')), fields=('owner_subject', 'group_id', 'merchant_id', 'store_id', 'idempotency_key'), name='uniq_document_owner_idempotency')],
            },
        ),
        migrations.CreateModel(
            name='TaxDraft',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('merchant_id', models.CharField(db_index=True, max_length=128)),
                ('owner_subject', models.CharField(max_length=256)),
                ('tax_period', models.CharField(max_length=32)),
                ('taxpayer_type', models.CharField(max_length=64)),
                ('template_key', models.CharField(max_length=128)),
                ('subject_ref', models.CharField(blank=True, max_length=256)),
                ('calculation_method', models.CharField(blank=True, max_length=32)),
                ('template_version', models.CharField(blank=True, max_length=64)),
                ('source_refs', models.JSONField(default=list)),
                ('missing_fields', models.JSONField(default=list)),
                ('review_state', models.CharField(choices=[('QUEUED', 'Queued'), ('DRAFT_READY', 'Draft Ready'), ('NEEDS_REVIEW', 'Needs Review'), ('FAILED', 'Failed')], default='QUEUED', max_length=16)),
                ('job_id', models.UUIDField(blank=True, null=True)),
                ('document', models.ForeignKey(blank=True, null=True, on_delete=django.db.models.deletion.PROTECT, related_name='tax_drafts', to='document_workspace.documentrecord')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='DocumentRevision',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('revision_no', models.PositiveIntegerField()),
                ('storage_ref', models.CharField(max_length=1024)),
                ('sha256', models.CharField(max_length=64)),
                ('mime_type', models.CharField(max_length=128)),
                ('size_bytes', models.PositiveBigIntegerField(default=0)),
                ('source_ai_request_id', models.UUIDField(blank=True, null=True)),
                ('template_version', models.CharField(blank=True, max_length=64)),
                ('source_citation_ids', models.JSONField(default=list)),
                ('created_by_subject', models.CharField(max_length=256)),
                ('document', models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name='revisions', to='document_workspace.documentrecord')),
            ],
            options={
                'constraints': [models.UniqueConstraint(fields=('document', 'revision_no'), name='uniq_document_revision_no')],
            },
        ),
    ]
