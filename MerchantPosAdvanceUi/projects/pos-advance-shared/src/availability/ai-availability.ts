/**
 * Availability AI do Machine Service sở hữu (DEC-16.1).
 * Portal chỉ hiển thị trạng thái Backend công bố, không tự đoán từ
 * kết nối/Gateway: mất heartbeat là OFFLINE, không suy thành SLEEPING.
 */
export type AiAvailabilityStatus =
  | 'READY' | 'BUSY' | 'STARTING' | 'SLEEPING'
  | 'OFFLINE' | 'MAINTENANCE' | 'DEGRADED';

/** DTO GET /api/v1/runtime/availability (nhãn thân thiện cho Merchant). */
export interface AiAvailability {
  readonly status: AiAvailabilityStatus;
  readonly label: string;
  readonly lastHeartbeatAt: string | null;
  readonly asOf: string;
}

/** Nhãn dự phòng khi Backend không gửi label; ưu tiên label của Backend. */
const FRIENDLY_LABEL: Readonly<Record<AiAvailabilityStatus, string>> = {
  READY: 'AI đang sẵn sàng',
  BUSY: 'AI đang bận',
  STARTING: 'AI đang khởi động',
  SLEEPING: 'AI đang ngủ',
  OFFLINE: 'AI đang ngoại tuyến',
  MAINTENANCE: 'AI đang bảo trì',
  DEGRADED: 'AI đang hoạt động hạn chế',
};

/** Chuẩn hóa payload availability; status lạ bị coi là OFFLINE (fail-closed). */
export function parseAiAvailability(payload: unknown): AiAvailability {
  const data = (payload as { data?: unknown })?.data ?? payload;
  const record = (typeof data === 'object' && data !== null ? data : {}) as Record<string, unknown>;
  const status = typeof record['status'] === 'string' && record['status'] in FRIENDLY_LABEL
    ? (record['status'] as AiAvailabilityStatus) : 'OFFLINE';
  return {
    status,
    label: typeof record['label'] === 'string' && record['label'] ? record['label'] : FRIENDLY_LABEL[status],
    lastHeartbeatAt: typeof record['lastHeartbeatAt'] === 'string' ? record['lastHeartbeatAt'] : null,
    asOf: typeof record['asOf'] === 'string' ? record['asOf'] : '',
  };
}

/** READY/DEGRADED gửi ngay; BUSY/STARTING được xếp hàng chờ theo policy. */
export function aiAcceptsRequest(status: AiAvailabilityStatus): boolean {
  return status === 'READY' || status === 'DEGRADED' || status === 'BUSY' || status === 'STARTING';
}

/** Hướng dẫn hiển thị theo trạng thái; không hứa đánh thức laptop tắt nguồn. */
export function aiAvailabilityHint(status: AiAvailabilityStatus): string {
  switch (status) {
    case 'READY': return 'Bạn có thể gửi yêu cầu AI ngay.';
    case 'BUSY': return 'AI đang bận, yêu cầu sẽ được xếp hàng chờ và có thể hủy.';
    case 'STARTING': return 'AI đang khởi động, yêu cầu sẽ được xếp hàng chờ.';
    case 'SLEEPING': return 'AI đang ngủ theo lịch; lịch sử và tài liệu đã lưu vẫn xem được.';
    case 'OFFLINE': return 'AI đang ngoại tuyến; lịch sử và tài liệu đã lưu vẫn xem được.';
    case 'MAINTENANCE': return 'AI đang bảo trì; lịch sử và tài liệu đã lưu vẫn xem được.';
    case 'DEGRADED': return 'AI hoạt động hạn chế, kết quả có thể chậm hơn bình thường.';
  }
}
