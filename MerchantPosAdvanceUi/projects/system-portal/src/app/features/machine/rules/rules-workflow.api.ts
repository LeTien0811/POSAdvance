import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { map, Observable, throwError } from 'rxjs';
import { LEGAL_UPLOAD_SAME_ORIGIN } from '../legal-knowledge/legal-knowledge.api';

export interface RuleRow { ruleId: string; ruleKey: string; ruleType: string; name: string }
export interface RuleRevision {
  ruleId: string; revisionNo: number; status: string; priority: number;
  content?: Record<string, unknown>; isCurrentActorCreator?: boolean;
}
export interface RuleBundle {
  bundleId: string; version: number; capability: string; status: string; itemCount: number;
  previousBundleId: string | null; isCurrentActorCreator?: boolean;
  items?: readonly { ruleKey: string; revisionNo: number }[];
}
export interface Page<T> {
  items: readonly T[];
  pagination: { offset: number; limit: number; hasNext: boolean };
}
export interface RuleInput { content: Record<string, unknown>; priority: number; reason: string }
export type RuleAction = 'SUBMIT' | 'APPROVE' | 'REJECT';
export type BundleAction = 'activate' | 'rollback';

export function ruleActions(revision: RuleRevision): readonly RuleAction[] {
  if (revision.status === 'DRAFT') return ['SUBMIT'];
  return revision.status === 'PENDING_APPROVAL' && revision.isCurrentActorCreator === false
    ? ['APPROVE', 'REJECT'] : [];
}
export function parseRuleContent(input: string): Record<string, unknown> {
  const result: unknown = JSON.parse(input);
  if (!result || typeof result !== 'object' || Array.isArray(result) || !Object.keys(result).length) {
    throw new Error('Nội dung phải là một đối tượng JSON có ít nhất một thuộc tính.');
  }
  return result as Record<string, unknown>;
}

@Injectable({ providedIn: 'root' })
export class RulesWorkflowApi {
  private readonly http = inject(HttpClient);
  private readonly enabled = inject(LEGAL_UPLOAD_SAME_ORIGIN);
  private readonly path = '/api/v1/';

  rules(offset: number, query: string) {
    return this.request<Page<RuleRow>>('GET', 'rules', undefined, { limit: 10, offset, q: query });
  }
  revisions(ruleId: string, offset: number) {
    return this.request<Page<RuleRevision>>('GET', this.rule(ruleId) + '/revisions', undefined, { limit: 10, offset });
  }
  revision(ruleId: string, revision: number) {
    return this.request<RuleRevision>('GET', this.version(ruleId, revision));
  }
  create(data: RuleInput & { ruleKey: string; ruleType: string; name: string }) {
    return this.request<RuleRevision>('POST', 'rules', data);
  }
  edit(revision: RuleRevision, data: RuleInput) {
    return this.request<RuleRevision>('PATCH', this.version(revision.ruleId, revision.revisionNo), data);
  }
  transition(revision: RuleRevision, action: RuleAction, comment: string) {
    const path = this.version(revision.ruleId, revision.revisionNo);
    return action === 'SUBMIT'
      ? this.request<RuleRevision>('POST', path + '/submit')
      : this.request<RuleRevision>('POST', path + '/reviews', { decision: action, comment });
  }
  bundles(offset: number, capability: string) {
    return this.request<Page<RuleBundle>>('GET', 'rule-bundles', undefined, { limit: 10, offset, capability });
  }
  bundle(bundleId: string) {
    return this.request<RuleBundle>('GET', 'rule-bundles/' + encodeURIComponent(bundleId));
  }
  build(capability: string) {
    return this.request<RuleBundle>('POST', 'rule-bundles', { capability });
  }
  bundleAction(bundle: RuleBundle, action: BundleAction) {
    return this.request<RuleBundle>('POST', 'rule-bundles/' + encodeURIComponent(bundle.bundleId) + '/' + action);
  }
  private rule(ruleId: string) { return 'rules/' + encodeURIComponent(ruleId); }
  private version(ruleId: string, revision: number) { return this.rule(ruleId) + '/revisions/' + revision; }
  private request<T>(method: string, path: string, body?: unknown, params?: Record<string, string | number>): Observable<T> {
    return this.enabled
      ? this.http.request<{ data: T }>(method, this.path + path, { body, params }).pipe(map(value => value.data))
      : throwError(() => new Error('Chưa cấu hình Gateway cùng origin.'));
  }
}
