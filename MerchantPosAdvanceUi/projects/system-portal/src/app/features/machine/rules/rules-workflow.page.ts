import { SystemSessionService } from '../../../core/system-session.service';
import { CommonModule } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { describeMachineProblem } from '@pos-advance/shared';
import { firstValueFrom } from 'rxjs';
import {
  BundleAction, Page, parseRuleContent, RuleAction, ruleActions, RuleBundle, RuleRevision,
  RuleRow, RulesWorkflowApi,
} from './rules-workflow.api';

type Action = RuleAction | BundleAction;

@Component({
  selector: 'app-rules-workflow',
  imports: [CommonModule, FormsModule],
  templateUrl: './rules-workflow.page.html',
  styleUrl: './rules-workflow.page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RulesWorkflowPage {
  private readonly session = inject(SystemSessionService);
  can(action: 'READ' | 'CREATE' | 'UPDATE' | 'APPROVE'): boolean {
    return this.session.views().some(view => view.id === 'AI_RULE_GOVERNANCE' && view.actions.includes(action));
  }
  private readonly api = inject(RulesWorkflowApi);
  readonly ruleRows = signal<Page<RuleRow> | null>(null);
  readonly versions = signal<Page<RuleRevision> | null>(null);
  readonly bundles = signal<Page<RuleBundle> | null>(null);
  readonly currentRule = signal<RuleRow | null>(null);
  readonly revision = signal<RuleRevision | null>(null);
  readonly bundle = signal<RuleBundle | null>(null);
  readonly error = signal('');
  readonly notice = signal('');
  readonly busy = signal(false);
  readonly mode = signal<'rules' | 'bundles'>('rules');
  readonly edit = signal<'new' | 'edit' | null>(null);
  readonly pending = signal<Action | null>(null);
  readonly ruleActions = (revision: RuleRevision): readonly RuleAction[] =>
    ruleActions(revision).filter(action => this.can(action === 'SUBMIT' ? 'UPDATE' : 'APPROVE'));
  query = '';
  capability = '';
  buildCapability = 'TAX_QA';
  title = '';
  key = '';
  type = '';
  content = '';
  priority = 0;
  reason = '';
  comment = '';

  constructor() { if (this.can('READ')) void this.list(); }

  label(status: string): string {
    return ({ DRAFT: 'Bản nháp', PENDING_APPROVAL: 'Chờ duyệt', APPROVED: 'Đã duyệt',
      REJECTED: 'Từ chối', ACTIVE: 'Đang hoạt động', RETIRED: 'Ngừng sử dụng', SUPERSEDED: 'Đã thay thế',
      SUBMIT: 'Gửi duyệt', APPROVE: 'Duyệt', REJECT: 'Từ chối', activate: 'Kích hoạt', rollback: 'Quay về bộ trước'
    } as Record<string, string>)[status] ?? status;
  }
  show(mode: 'rules' | 'bundles') {
    this.mode.set(mode);
    this.pending.set(null);
    this.edit.set(null);
    return mode === 'rules' ? this.list() : this.listBundles();
  }
  list(offset = 0) {
    return this.run(async () => { this.ruleRows.set(await firstValueFrom(this.api.rules(offset, this.query.trim()))); });
  }
  selectRule(row: RuleRow, offset = 0) {
    return this.run(async () => {
      this.currentRule.set(row);
      this.revision.set(null);
      this.versions.set(null);
      this.edit.set(null);
      this.pending.set(null);
      this.versions.set(await firstValueFrom(this.api.revisions(row.ruleId, offset)));
    });
  }
  selectRevision(row: RuleRevision) {
    return this.run(async () => {
      this.pending.set(null);
      this.edit.set(null);
      this.revision.set(await firstValueFrom(this.api.revision(row.ruleId, row.revisionNo)));
    });
  }
  startForm(revision?: RuleRevision) {
    if (!this.can(revision ? 'UPDATE' : 'CREATE')) return;
    this.title = '';
    this.key = '';
    this.type = '';
    this.content = JSON.stringify(revision?.content ?? {}, null, 2);
    this.priority = revision?.priority ?? 0;
    this.reason = '';
    this.pending.set(null);
    this.edit.set(revision ? 'edit' : 'new');
  }
  save() {
    return this.run(async () => {
      let content: Record<string, unknown>;
      try { content = parseRuleContent(this.content); }
      catch { this.error.set('Nội dung phải là đối tượng JSON hợp lệ, không được để trống.'); return; }
      if (!Number.isSafeInteger(this.priority)) {
        this.error.set('Độ ưu tiên phải là số nguyên.'); return;
      }
      const data = { content, priority: this.priority, reason: this.reason.trim() };
      const current = this.revision();
      const form = this.edit();
      if (form === 'edit' && current && current.status !== 'PENDING_APPROVAL' && this.can('UPDATE')) {
        const saved = await firstValueFrom(this.api.edit(current, data));
        this.revision.set({ ...current, ...saved, content, isCurrentActorCreator: true });
      } else if (form === 'new' && this.can('CREATE')) {
        const ruleKey = this.key.trim(), ruleType = this.type.trim(), name = this.title.trim();
        if (!ruleKey || !ruleType || !name) {
          this.error.set('Nhập tên, mã và loại quy tắc.'); return;
        }
        const saved = await firstValueFrom(this.api.create({ ...data, ruleKey, ruleType, name }));
        this.currentRule.set({ ruleId: saved.ruleId, name, ruleType, ruleKey });
        this.revision.set({ ...saved, content, isCurrentActorCreator: true });
      } else { return; }
      this.notice.set('Đã lưu bản nháp.');
      this.edit.set(null);
      await this.refreshRule();
    });
  }
  confirm(action: Action) {
    this.comment = '';
    this.pending.set(action);
  }
  apply() {
    return this.run(async () => {
      const action = this.pending(), revision = this.revision(), bundle = this.bundle();
      if (revision && (action === 'SUBMIT' || action === 'APPROVE' || action === 'REJECT')
          && this.ruleActions(revision).includes(action)) {
        const changed = await firstValueFrom(this.api.transition(revision, action, this.comment.trim()));
        this.pending.set(null);
        this.notice.set('Đã cập nhật trạng thái phiên bản.');
        this.revision.set({ ...revision, ...changed });
        await this.refreshRule();
      } else if (bundle && ((action === 'activate' && this.canActivate(bundle))
          || (action === 'rollback' && this.canRollback(bundle)))) {
        const changed = await firstValueFrom(this.api.bundleAction(bundle, action));
        this.pending.set(null);
        this.notice.set('Đã cập nhật bộ quy tắc đang hoạt động.');
        this.bundle.set(changed);
        await this.refreshBundles();
      }
    });
  }
  private async refreshRule() {
    const row = this.currentRule();
    if (row) this.versions.set(await firstValueFrom(this.api.revisions(row.ruleId, 0)));
    this.ruleRows.set(await firstValueFrom(this.api.rules(0, this.query.trim())));
  }
  listBundles(offset = 0) { return this.run(() => this.refreshBundles(offset)); }
  private async refreshBundles(offset = 0) {
    this.bundles.set(await firstValueFrom(this.api.bundles(offset, this.capability.trim())));
  }
  selectBundle(item: RuleBundle) {
    return this.run(async () => {
      this.pending.set(null);
      this.bundle.set(await firstValueFrom(this.api.bundle(item.bundleId)));
    });
  }
  async build() {
    if (!this.can('APPROVE')) return;
    return this.run(async () => {
      const value = this.buildCapability.trim();
      if (!value) { this.error.set('Nhập mã nghiệp vụ.'); return; }
      const bundle = await firstValueFrom(this.api.build(value));
      this.pending.set(null);
      this.bundle.set({ ...bundle, isCurrentActorCreator: true });
      this.notice.set('Đã tạo bộ quy tắc nháp. Chưa áp dụng cho hệ thống.');
      await this.refreshBundles();
    });
  }
  canActivate(item: RuleBundle) { return this.can('APPROVE') && item.status === 'DRAFT' && item.itemCount > 0 && item.isCurrentActorCreator === false; }
  canRollback(item: RuleBundle) { return this.can('APPROVE') && item.status === 'ACTIVE' && !!item.previousBundleId; }
  private async run(action: () => Promise<void>) {
    if (this.busy()) return;
    this.error.set('');
    this.notice.set('');
    this.busy.set(true);
    try { await action(); }
    catch (error) { this.error.set(describeMachineProblem(error, 'Không thể xử lý quy tắc. Vui lòng thử lại.')); }
    finally { this.busy.set(false); }
  }
}
