import { SystemSessionService } from './system-session.service';

describe('SystemSessionService (AUTH-11 catalogue)', () => {
  it('chỉ nhận View/Action Backend công bố, lọc payload lạ', () => {
    const session = new SystemSessionService();
    session.setViews({ views: [
      { id: 'AI_RUNTIME', actions: ['READ'] },
      { id: 42, actions: [] },
      'AI_JOBS',
    ] });
    expect(session.hasView('AI_RUNTIME')).toBe(true);
    expect(session.hasView('AI_JOBS')).toBe(false);
  });

  it('không có catalogue thì không tự cấp View nào', () => {
    const session = new SystemSessionService();
    session.setViews(null);
    expect(session.views()).toEqual([]);
  });
});
