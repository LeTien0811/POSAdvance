import { describe, expect, it } from 'vitest';
import { aiAcceptsRequest, parseAiAvailability } from './ai-availability';

describe('ai-availability (DEC-16.1)', () => {
  it('giữ nhãn thân thiện Backend gửi cho trạng thái bận/ngủ/offline', () => {
    expect(parseAiAvailability({ data: { status: 'BUSY', label: 'AI đang bận' } }).label).toBe('AI đang bận');
    expect(parseAiAvailability({ data: { status: 'SLEEPING' } }).label).toBe('AI đang ngủ');
    expect(parseAiAvailability({ data: { status: 'OFFLINE' } }).label).toBe('AI đang ngoại tuyến');
  });
  it('status lạ hoặc payload hỏng fail-closed thành OFFLINE, không suy SLEEPING', () => {
    expect(parseAiAvailability(null).status).toBe('OFFLINE');
    expect(parseAiAvailability({ data: { status: 'UNKNOWN' } }).status).toBe('OFFLINE');
  });
  it('BUSY được xếp hàng, OFFLINE/SLEEPING không nhận yêu cầu mới', () => {
    expect(aiAcceptsRequest('BUSY')).toBe(true);
    expect(aiAcceptsRequest('OFFLINE')).toBe(false);
    expect(aiAcceptsRequest('SLEEPING')).toBe(false);
  });
});
