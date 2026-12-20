import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { systemHttpInterceptor } from '../../../core/system-http.interceptor';
import { LEGAL_UPLOAD_SAME_ORIGIN } from '../legal-knowledge/legal-knowledge.api';
import { parseRuleContent, ruleActions, RuleRevision, RulesWorkflowApi } from './rules-workflow.api';

describe('RulesWorkflowApi', () => {
  let http: HttpTestingController;
  let api: RulesWorkflowApi;
  const draft: RuleRevision = { ruleId: 'rule-1', revisionNo: 1, status: 'DRAFT', priority: 0 };
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [
      provideHttpClient(withInterceptors([systemHttpInterceptor])),
      provideHttpClientTesting(),
      { provide: LEGAL_UPLOAD_SAME_ORIGIN, useValue: true },
    ] });
    http = TestBed.inject(HttpTestingController);
    api = TestBed.inject(RulesWorkflowApi);
  });
  afterEach(() => http.verify());

  it('only posts to the requested transition; approval never activates a bundle', () => {
    api.transition(draft, 'SUBMIT', '').subscribe();
    const submit = http.expectOne({ method: 'POST', url: '/api/v1/rules/rule-1/revisions/1/submit' });
    expect(submit.request.withCredentials).toBe(true);
    expect(submit.request.headers.get('X-Membership-Domain')).toBe('SYSTEM');
    submit.flush({ data: draft });
    api.transition({ ...draft, status: 'PENDING_APPROVAL' }, 'APPROVE', 'Checked').subscribe();
    const review = http.expectOne({ method: 'POST', url: '/api/v1/rules/rule-1/revisions/1/reviews' });
    expect(review.request.body).toEqual({ decision: 'APPROVE', comment: 'Checked' });
    review.flush({ data: { ...draft, status: 'APPROVED' } });
  });

  it('builds a bundle without changing runtime state', () => {
    api.build('TAX_QA').subscribe();
    const req = http.expectOne({ method: 'POST', url: '/api/v1/rule-bundles' });
    expect(req.request.body).toEqual({ capability: 'TAX_QA' });
    req.flush({ data: { status: 'DRAFT' } }, { status: 201, statusText: 'Created' });
    http.expectNone(request => request.url.endsWith('/activate'));
  });

  it('offers only valid revision actions; forbids own approval in UI', () => {
    expect(ruleActions(draft)).toEqual(['SUBMIT']);
    expect(ruleActions({ ...draft, status: 'PENDING_APPROVAL', isCurrentActorCreator: true })).toEqual([]);
    expect(ruleActions({ ...draft, status: 'PENDING_APPROVAL', isCurrentActorCreator: false })).toEqual(['APPROVE', 'REJECT']);
    expect(ruleActions({ ...draft, status: 'APPROVED' })).toEqual([]);
  });

  it('accepts a nonempty JSON object and rejects arrays or empty values', () => {
    expect(parseRuleContent('{"capability":"TAX_QA"}')).toEqual({ capability: 'TAX_QA' });
    for (const value of ['{}', '[]', 'false', 'null', '"x"', '']) {
      expect(() => parseRuleContent(value)).toThrow();
    }
  });
});
