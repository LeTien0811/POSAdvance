import django.db.models.deletion
import uuid
from django.db import migrations, models


class Migration(migrations.Migration):

    initial = True

    dependencies = [
    ]

    operations = [
        migrations.CreateModel(
            name='RuleBundle',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('capability', models.CharField(db_index=True, max_length=64)),
                ('version', models.PositiveIntegerField()),
                ('content_hash', models.CharField(max_length=64)),
                ('status', models.CharField(choices=[('DRAFT', 'Draft'), ('ACTIVE', 'Active'), ('RETIRED', 'Retired')], db_index=True, default='DRAFT', max_length=16)),
                ('created_by_subject', models.CharField(blank=True, max_length=256)),
                ('activated_by_subject', models.CharField(blank=True, max_length=256)),
                ('previous_bundle_id', models.UUIDField(blank=True, null=True)),
                ('activated_at', models.DateTimeField(blank=True, null=True)),
            ],
            options={
                'constraints': [models.UniqueConstraint(fields=('capability', 'version'), name='uniq_rule_bundle_version'), models.UniqueConstraint(condition=models.Q(('status', 'ACTIVE')), fields=('capability',), name='uniq_active_rule_bundle_per_capability')],
            },
        ),
        migrations.CreateModel(
            name='RuleDefinition',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('rule_key', models.CharField(max_length=128)),
                ('rule_type', models.CharField(max_length=64)),
                ('scope', models.CharField(default='SYSTEM', max_length=32)),
                ('name', models.CharField(max_length=256)),
            ],
            options={
                'constraints': [models.UniqueConstraint(fields=('rule_key', 'scope'), name='uniq_rule_key_scope')],
            },
        ),
        migrations.CreateModel(
            name='RuleRevision',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('revision_no', models.PositiveIntegerField()),
                ('content', models.JSONField(default=dict)),
                ('priority', models.IntegerField(default=0)),
                ('model_compatibility', models.JSONField(default=list)),
                ('effective_from', models.DateTimeField(blank=True, null=True)),
                ('status', models.CharField(choices=[('DRAFT', 'Draft'), ('PENDING_APPROVAL', 'Pending Approval'), ('APPROVED', 'Approved'), ('REJECTED', 'Rejected')], db_index=True, default='DRAFT', max_length=32)),
                ('content_hash', models.CharField(max_length=64)),
                ('created_by_subject', models.CharField(max_length=256)),
                ('reason', models.TextField(blank=True)),
                ('definition', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='revisions', to='rule_governance.ruledefinition')),
            ],
        ),
        migrations.CreateModel(
            name='RuleReview',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('reviewer_subject', models.CharField(max_length=256)),
                ('decision', models.CharField(max_length=16)),
                ('comment', models.TextField(blank=True)),
                ('revision', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='reviews', to='rule_governance.rulerevision')),
            ],
            options={
                'abstract': False,
            },
        ),
        migrations.CreateModel(
            name='RuleBundleItem',
            fields=[
                ('id', models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('updated_at', models.DateTimeField(auto_now=True)),
                ('bundle', models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name='items', to='rule_governance.rulebundle')),
                ('revision', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='bundle_items', to='rule_governance.rulerevision')),
            ],
        ),
        migrations.AddConstraint(
            model_name='rulerevision',
            constraint=models.UniqueConstraint(fields=('definition', 'revision_no'), name='uniq_rule_revision_no'),
        ),
        migrations.AddConstraint(
            model_name='rulebundleitem',
            constraint=models.UniqueConstraint(fields=('bundle', 'revision'), name='uniq_bundle_item_revision'),
        ),
    ]
