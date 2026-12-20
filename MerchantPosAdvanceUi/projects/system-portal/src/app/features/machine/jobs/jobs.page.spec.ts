import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { describe, expect, it, vi } from 'vitest';
import { SystemSessionService } from '../../../core/system-session.service';
import { MachineJob, MachineJobsApi, allowedJobActions } from './jobs-api.service';
import { MachineJobsPage } from './jobs.page';

const job: MachineJob = {
  jobId: 'job-1', status: 'RUNNING', jobType: 'INDEX', ownerModule: 'legal',
  version: 7, attemptNo: 1, progressPercent: 42, errorCode: null, updatedAt: '2026-01-01T09:00:00Z',
};

function setup(actions: string[]) {
  const api = {
    jobs: vi.fn(() => of({ items: [job], pagination: { total: 1, hasNext: false } })),
    job: vi.fn(() => of(job)),
    attempts: vi.fn(() => of([])),
    command: vi.fn(() => of({ ...job, status: 'CANCEL_REQUESTED' })),
    deadLetters: vi.fn(() => of({ items: [], pagination: { total: 0, hasNext: false } })),
  };
  TestBed.configureTestingModule({ providers: [
    { provide: MachineJobsApi, useValue: api },
    { provide: SystemSessionService, useValue: { views: signal([{ id: 'AI_JOBS', actions }]) } },
  ] });
  return { page: TestBed.runInInjectionContext(() => new MachineJobsPage()), api };
}

describe('System AI jobs', () => {
  it('does not present retry for active or completed jobs', () => {
    expect(allowedJobActions('RUNNING')).toEqual(['cancel']);
    expect(allowedJobActions('SUCCEEDED')).toEqual([]);
    expect(allowedJobActions('CANCEL_REQUESTED')).toEqual([]);
  });

  it('uses the selected job version only after an explicit reason', () => {
    const { page, api } = setup(['MONITOR', 'CANCEL']);
    page.openJob(job.jobId);
    expect(api.attempts).toHaveBeenCalledWith(job.jobId);
    page.confirm('cancel');
    page.submit();
    expect(api.command).not.toHaveBeenCalled();
    page.reason.set('  Dừng để kiểm tra  ');
    page.submit();
    expect(api.command).toHaveBeenCalledOnce();
    expect(api.command).toHaveBeenCalledWith(job, 'cancel', 'Dừng để kiểm tra');
    expect(page.message()).toContain('chờ tiến trình xác nhận');
  });

  it('does not open a mutation dialog for a monitoring-only session', () => {
    const { page, api } = setup(['MONITOR']);
    page.openJob(job.jobId);
    page.confirm('cancel');
    page.reason.set('Kiểm tra');
    page.submit();
    expect(page.action()).toBeNull();
    expect(api.command).not.toHaveBeenCalled();
  });

  it("does not load DLQ without the projected grant", () => {
    const { page, api } = setup(["MONITOR", "MANAGE"]);
    page.loadDeadLetters();
    expect(api.deadLetters).not.toHaveBeenCalled();
  });

  it("loads DLQ with the exact projected grant", () => {
    const { page, api } = setup(["MONITOR", "READ_DLQ"]);
    page.loadDeadLetters();
    expect(api.deadLetters).toHaveBeenCalledOnce();
  });

  it('keeps server conflicts visible without sending a second request', () => {
    const { page, api } = setup(['MONITOR', 'CANCEL']);
    api.command.mockImplementationOnce(() => throwError(() => ({ status: 409, error: { code: 'VERSION_CONFLICT' } })));
    page.openJob(job.jobId);
    page.confirm('cancel');
    page.reason.set('Kiểm tra');
    page.submit();
    expect(page.commandError()).not.toBe('');
    expect(api.command).toHaveBeenCalledOnce();
    page.reviewLatest();
    expect(api.job).toHaveBeenCalledTimes(2);
  });
});
