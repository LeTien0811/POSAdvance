import django.db.models.deletion
import pgvector.django.vector
import uuid
from django.db import migrations, models


class Migration(migrations.Migration):

    initial = True

    dependencies = [
    ]

    operations = [
        # Extension thuộc DB Machine. Rollback app không được gỡ extension dùng chung.
        migrations.RunSQL(
            sql="CREATE EXTENSION IF NOT EXISTS vector",
            reverse_sql=migrations.RunSQL.noop,
        ),
        migrations.CreateModel(
            name='LegalDocument',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('title', models.CharField(max_length=512)),
                ('document_type', models.CharField(max_length=64)),
                ('issuing_authority', models.CharField(blank=True, max_length=256)),
                ('document_number', models.CharField(blank=True, db_index=True, max_length=128)),
                ('jurisdiction', models.CharField(default='VN', max_length=64)),
                ('knowledge_kind', models.CharField(choices=[('LEGAL', 'Legal'), ('BUSINESS_RULE', 'Business Rule'), ('SYSTEM', 'System'), ('DOCUMENT', 'Document')], default='LEGAL', max_length=32)),
                ('merchant_id', models.CharField(blank=True, db_index=True, max_length=128)),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='LegalDocumentRevision',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('revision_no', models.PositiveIntegerField()),
                ('source_url', models.CharField(blank=True, max_length=1024)),
                ('original_file_ref', models.CharField(blank=True, max_length=512)),
                ('source_sha256', models.CharField(db_index=True, max_length=64)),
                ('issue_date', models.DateField(blank=True, null=True)),
                ('effective_from', models.DateField(blank=True, null=True)),
                ('effective_to', models.DateField(blank=True, null=True)),
                ('review_status', models.CharField(choices=[('DRAFT', 'Draft'), ('PROCESSING', 'Processing'), ('PENDING_REVIEW', 'Pending Review'), ('APPROVED', 'Approved'), ('PUBLISHED', 'Published'), ('REJECTED', 'Rejected'), ('RETRACTION_PENDING', 'Retraction Pending'), ('RETRACTED', 'Retracted'), ('ARCHIVED', 'Archived')], db_index=True, default='DRAFT', max_length=32)),
                ('created_by_subject', models.CharField(max_length=256)),
                ('published_at', models.DateTimeField(blank=True, null=True)),
                ('document', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='revisions', to='legal_knowledge.legaldocument')),
            ],
        ),
        migrations.CreateModel(
            name='LegalChunk',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('ordinal', models.PositiveIntegerField()),
                ('verbatim_text', models.TextField()),
                ('char_start', models.PositiveIntegerField(default=0)),
                ('char_end', models.PositiveIntegerField(default=0)),
                ('text_hash', models.CharField(db_index=True, max_length=64)),
                ('dense_embedding', pgvector.django.vector.VectorField(dimensions=1024, null=True)),
                ('embedding_model', models.CharField(blank=True, max_length=128)),
                ('index_release_id', models.UUIDField(blank=True, db_index=True, null=True)),
                ('revision', models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name='chunks', to='legal_knowledge.legaldocumentrevision')),
            ],
            options={
                'ordering': ['revision_id', 'ordinal'],
            },
        ),
        migrations.CreateModel(
            name='LegalIndexRelease',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('corpus_hash', models.CharField(max_length=64)),
                ('embedding_model', models.CharField(max_length=128)),
                ('chunk_count', models.PositiveIntegerField(default=0)),
                ('status', models.CharField(choices=[('STAGING', 'Staging'), ('ACTIVE', 'Active'), ('RETIRED', 'Retired')], db_index=True, default='STAGING', max_length=16)),
                ('created_by_subject', models.CharField(blank=True, max_length=256)),
                ('previous_release_id', models.UUIDField(blank=True, null=True)),
                ('activated_at', models.DateTimeField(blank=True, null=True)),
            ],
            options={
                'constraints': [models.UniqueConstraint(condition=models.Q(('status', 'ACTIVE')), fields=('status',), name='uniq_single_active_index_release')],
            },
        ),
        migrations.CreateModel(
            name='LegalIndexReleaseChunk',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('chunk', models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name='index_memberships', to='legal_knowledge.legalchunk')),
                ('release', models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name='chunk_memberships', to='legal_knowledge.legalindexrelease')),
            ],
        ),
        migrations.CreateModel(
            name='LegalReview',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('reviewer_subject', models.CharField(max_length=256)),
                ('decision', models.CharField(max_length=16)),
                ('note', models.TextField(blank=True)),
                ('revision', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='reviews', to='legal_knowledge.legaldocumentrevision')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='LegalSection',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('section_kind', models.CharField(choices=[('DOCUMENT', 'Document'), ('CHAPTER', 'Chapter'), ('ARTICLE', 'Article'), ('CLAUSE', 'Clause'), ('POINT', 'Point'), ('TABLE', 'Table')], db_index=True, default='DOCUMENT', max_length=16)),
                ('citation_label', models.CharField(max_length=256)),
                ('heading', models.CharField(blank=True, max_length=512)),
                ('ordinal', models.PositiveIntegerField()),
                ('verbatim_text', models.TextField()),
                ('page_number', models.PositiveIntegerField(blank=True, null=True)),
                ('char_start', models.PositiveIntegerField(default=0)),
                ('char_end', models.PositiveIntegerField(default=0)),
                ('parent', models.ForeignKey(blank=True, null=True, on_delete=django.db.models.deletion.CASCADE, related_name='children', to='legal_knowledge.legalsection')),
                ('revision', models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name='sections', to='legal_knowledge.legaldocumentrevision')),
            ],
            options={
                'ordering': ['revision_id', 'ordinal'],
            },
        ),
        migrations.CreateModel(
            name='LegalRelation',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('relation_type', models.CharField(choices=[('AMENDS', 'Amends'), ('REPLACES', 'Replaces'), ('REPEALS', 'Repeals'), ('REFERENCES', 'References')], max_length=16)),
                ('effective_at', models.DateField(blank=True, null=True)),
                ('status', models.CharField(choices=[('PENDING_REVIEW', 'Pending Review'), ('PUBLISHED', 'Published'), ('REJECTED', 'Rejected')], db_index=True, default='PENDING_REVIEW', max_length=16)),
                ('created_by_subject', models.CharField(max_length=256)),
                ('reviewed_by_subject', models.CharField(blank=True, max_length=256)),
                ('from_revision', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='outgoing_relations', to='legal_knowledge.legaldocumentrevision')),
                ('to_revision', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='incoming_relations', to='legal_knowledge.legaldocumentrevision')),
                ('source_section', models.ForeignKey(blank=True, null=True, on_delete=django.db.models.deletion.PROTECT, related_name='relations', to='legal_knowledge.legalsection')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.AddField(
            model_name='legalchunk',
            name='section',
            field=models.ForeignKey(blank=True, null=True, on_delete=django.db.models.deletion.CASCADE, related_name='chunks', to='legal_knowledge.legalsection'),
        ),
        migrations.CreateModel(
            name='KnowledgeUnit',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('unit_type', models.CharField(choices=[('DEFINITION', 'Definition'), ('OBLIGATION', 'Obligation'), ('PROHIBITION', 'Prohibition'), ('CONDITION', 'Condition'), ('EXCEPTION', 'Exception'), ('CALCULATION_RULE', 'Calculation Rule'), ('PROCEDURE', 'Procedure'), ('DOCUMENT_REQUIREMENT', 'Document Requirement'), ('FIELD_MAPPING', 'Field Mapping'), ('SYSTEM_BEHAVIOR', 'System Behavior')], max_length=32)),
                ('knowledge_kind', models.CharField(choices=[('LEGAL', 'Legal'), ('BUSINESS_RULE', 'Business Rule'), ('SYSTEM', 'System'), ('DOCUMENT', 'Document')], default='LEGAL', max_length=32)),
                ('title', models.CharField(max_length=512)),
                ('definition', models.TextField()),
                ('applicability', models.JSONField(default=dict)),
                ('policy_version_ref', models.CharField(blank=True, max_length=256)),
                ('effective_from', models.DateField(blank=True, null=True)),
                ('effective_to', models.DateField(blank=True, null=True)),
                ('status', models.CharField(choices=[('DRAFT', 'Draft'), ('IN_REVIEW', 'In Review'), ('APPROVED', 'Approved'), ('PUBLISHED', 'Published'), ('REJECTED', 'Rejected'), ('RETRACTED', 'Retracted')], db_index=True, default='DRAFT', max_length=16)),
                ('merchant_id', models.CharField(blank=True, db_index=True, max_length=128)),
                ('created_by_subject', models.CharField(max_length=256)),
                ('reviewed_by_subject', models.CharField(blank=True, max_length=256)),
                ('published_by_subject', models.CharField(blank=True, max_length=256)),
                ('source_sections', models.ManyToManyField(related_name='knowledge_units', to='legal_knowledge.legalsection')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.AddConstraint(
            model_name='legaldocumentrevision',
            constraint=models.UniqueConstraint(fields=('document', 'revision_no'), name='uniq_legal_revision_no'),
        ),
        migrations.AddConstraint(
            model_name='legalindexreleasechunk',
            constraint=models.UniqueConstraint(fields=('release', 'chunk'), name='uniq_release_chunk'),
        ),
        migrations.AddConstraint(
            model_name='legalsection',
            constraint=models.UniqueConstraint(fields=('revision', 'ordinal'), name='uniq_legal_section_ordinal'),
        ),
        migrations.AddConstraint(
            model_name='legalchunk',
            constraint=models.UniqueConstraint(fields=('revision', 'ordinal'), name='uniq_legal_chunk_ordinal'),
        ),
    ]
