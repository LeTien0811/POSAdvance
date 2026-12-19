import { HttpClient } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { of, Subject, throwError } from 'rxjs';
import { SystemSessionService } from './system-session.service';

describe('SystemSessionService (AUTH-11 catalogue)', () => {
  let getCalls: number;
  let response: () => unknown;

  beforeEach(() => {
    getCalls = 0;
    response = () => of({ membershipScope: 'SYSTEM', views: [] });
    TestBed.configureTestingModule({
      providers: [{
        provide: HttpClient,
        useValue: { get: () => { getCalls++; return response(); } },
      }],
    });
  });

  it('chỉ nhận View/Action Backend công bố, lọc payload lạ', () => {
    const session = TestBed.inject(SystemSessionService);
    session.setViews({ views: [
      { id: 'AI_RUNTIME', actions: ['READ'] },
      { id: 42, actions: [] },
      'AI_JOBS',
    ] });
    expect(session.hasView('AI_RUNTIME')).toBe(true);
    expect(session.hasView('AI_JOBS')).toBe(false);
  });

  it('không có catalogue thì không tự cấp View nào', () => {
    const session = TestBed.inject(SystemSessionService);
    session.setViews(null);
    expect(session.views()).toEqual([]);
  });

  it('loadViews cache thành công: gọi lặp không bắn lại HTTP', () => {
    const session = TestBed.inject(SystemSessionService);
    let first: unknown; let second: unknown;
    session.loadViews().subscribe((v) => (first = v));
    session.loadViews().subscribe((v) => (second = v));
    expect(getCalls).toBe(1);
    expect(second).toBe(first);
  });

  it('loadViews dedup request đang bay', () => {
    const pending = new Subject<unknown>();
    response = () => pending.asObservable();
    const session = TestBed.inject(SystemSessionService);
    const seen: unknown[] = [];
    session.loadViews().subscribe((v) => seen.push(v));
    session.loadViews().subscribe((v) => seen.push(v));
    expect(getCalls).toBe(1);
    pending.next({ membershipScope: 'SYSTEM', views: [] });
    pending.complete();
    expect(seen.length).toBe(2);
  });

  it('lỗi không cache: lần gọi sau hỏi lại Backend', () => {
    response = () => throwError(() => ({ status: 401 }));
    const session = TestBed.inject(SystemSessionService);
    session.loadViews().subscribe({ error: () => undefined });
    response = () => of({ membershipScope: 'SYSTEM', views: [] });
    let result: unknown;
    session.loadViews().subscribe((v) => (result = v));
    expect(getCalls).toBe(2);
    expect(result).toEqual({ membershipScope: 'SYSTEM', views: [] });
  });
});
