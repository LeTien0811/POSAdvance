import { Injectable, inject } from '@angular/core';
import { HttpHeaders } from '@angular/common/http';
import { ApiService } from '../systems/api.service';
import { CashShift } from '../../../shared/interfaces/cash-shift.interface';

export interface ShiftStaff {
  membershipId: string;
  membershipDomain: string;
  workingId: string;
}

export type EffectiveShiftStatus = 'NO_ACTIVE_SHIFT' | 'OPEN' | 'EXPIRED' | 'CLOSING' | 'CLOSED';

export interface OperationalShift {
  id: string;
  storeId: string;
  membershipId: string;
  membershipDomain: string;
  subjectId: string;
  status: 'OPEN' | 'CLOSING' | 'CLOSED';
  effectiveStatus?: EffectiveShiftStatus;
  openedBy: string;
  openedAt: string;
  authorizedUntil?: string | null;
  closingBy?: string;
  closingAt?: string;
  closedBy?: string;
  closedAt?: string;
  cashShiftId?: string;
  version: number;
  serverTime?: string;
}

export interface OperationalShiftExtensionAudit {
  id: string;
  shiftId: string;
  merchantId: string;
  storeId: string;
  membershipId: string;
  membershipDomain: string;
  staffSubjectId: string;
  extendedBySubject: string;
  extendedByMembershipId: string;
  previousAuthorizedUntil: string | null;
  newAuthorizedUntil: string;
  reason: string;
  previousVersion: number;
  newVersion: number;
  idempotencyKey?: string | null;
  extendedAt: string;
}

export interface OperationalStatus {
  required: boolean;
  exempt: boolean;
  status: EffectiveShiftStatus;
  effectiveStatus?: EffectiveShiftStatus;
  shift?: OperationalShift | null;
  authorizedUntil?: string | null;
  serverTime?: string | null;
  reason?: string | null;
}

export interface OwnMembershipSummary {
  membershipId: string;
  subject?: string;
  email?: string;
  fullName?: string;
  status: string;
}

export interface OwnWorkTermSummary {
  workingId?: string;
  workingScope?: string;
  workingSpaceId?: string;
  workingSpaceName?: string;
  workingStatus?: string;
  workingStart?: string;
  workingEnd?: string;
}

export const SHIFT_BROADCAST_CHANNEL = 'posadvance_shift_state';

/** Chuyển ngày + giờ theo múi giờ IANA của Store thành ISO-8601 có offset chính xác. */
export function toStoreDeadlineIso(dateStr: string, timeStr: string, zoneId = 'Asia/Ho_Chi_Minh'): string {
  const dateParts = dateStr.split('-').map(Number);
  const timeParts = timeStr.split(':').map(Number);
  if (dateParts.length !== 3 || timeParts.length < 2 || dateParts.some(Number.isNaN) || timeParts.some(Number.isNaN)) {
    throw new Error('Ngày hoặc giờ hạn ca không hợp lệ.');
  }
  const [year, month, day] = dateParts;
  const [hour, minute] = timeParts;
  const desiredUtcMs = Date.UTC(year, month - 1, day, hour, minute, 0, 0);

  const zoneOffsetMs = (utcMs: number): number => {
    const fmt = new Intl.DateTimeFormat('en-CA', {
      timeZone: zoneId,
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
      second: '2-digit',
      hourCycle: 'h23',
    });
    const parts = Object.fromEntries(fmt.formatToParts(new Date(utcMs)).map((p) => [p.type, p.value]));
    const zonedAsUtc = Date.UTC(
      Number(parts['year']),
      Number(parts['month']) - 1,
      Number(parts['day']),
      Number(parts['hour']),
      Number(parts['minute']),
      Number(parts['second']),
    );
    return zonedAsUtc - utcMs;
  };

  const pass1 = desiredUtcMs - zoneOffsetMs(desiredUtcMs);
  const offsetMs = zoneOffsetMs(pass1);
  const instantMs = desiredUtcMs - offsetMs;
  const finalOffsetMin = Math.round(zoneOffsetMs(instantMs) / 60000);
  const sign = finalOffsetMin >= 0 ? '+' : '-';
  const absMin = Math.abs(finalOffsetMin);
  const offH = String(Math.floor(absMin / 60)).padStart(2, '0');
  const offM = String(absMin % 60).padStart(2, '0');
  return `${dateStr}T${String(hour).padStart(2, '0')}:${String(minute).padStart(2, '0')}:00${sign}${offH}:${offM}`;
}

/** Hiển thị thời điểm theo đúng múi giờ Store. */
export function formatInStoreZone(iso: string | null | undefined, zoneId = 'Asia/Ho_Chi_Minh'): string {
  if (!iso) return 'Chưa thiết lập';
  const parsed = new Date(iso);
  if (Number.isNaN(parsed.getTime())) return iso;
  return new Intl.DateTimeFormat('vi-VN', {
    timeZone: zoneId,
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23',
  }).format(parsed);
}

@Injectable({ providedIn: 'root' })
export class OperationalShiftService {
  private readonly api = inject(ApiService);
  private readonly path = '/api/v1/operational-shifts';

  own(storeId: string) {
    return this.api.get<OperationalStatus>(this.path + '/me', { storeId });
  }

  ownMembership() {
    return this.api.get<{ data?: OwnMembershipSummary }>('/api/v1/memberships/me');
  }

  ownWorkTerms() {
    return this.api.get<{ content?: OwnWorkTermSummary[] }>('/api/v1/memberships/me/work-history/stores', {
      page: 0,
      size: 5,
    });
  }

  notifyShiftChanged(storeId: string) {
    try {
      if (typeof BroadcastChannel !== 'undefined') {
        const channel = new BroadcastChannel(SHIFT_BROADCAST_CHANNEL);
        channel.postMessage({ storeId, at: Date.now() });
        channel.close();
      }
    } catch {
      /* Bỏ qua nếu môi trường test/trình duyệt không hỗ trợ BroadcastChannel. */
    }
  }

  staff(storeId: string) {
    return this.api.get<ShiftStaff[]>(this.path + '/staff', { storeId });
  }

  list(storeId: string, page: number, backlogOnly = false) {
    return this.api.get<OperationalShift[]>(this.path, { storeId, page, backlogOnly });
  }

  open(storeId: string, member: ShiftStaff, authorizedUntil: string, idempotencyKey?: string) {
    const headers = idempotencyKey ? new HttpHeaders({ 'Idempotency-Key': idempotencyKey }) : undefined;
    return this.api.post<OperationalShift>(
      this.path,
      {
        storeId,
        membershipId: member.membershipId,
        membershipDomain: member.membershipDomain,
        authorizedUntil,
      },
      headers,
    );
  }

  extend(shift: OperationalShift, authorizedUntil: string, reason: string, idempotencyKey: string) {
    return this.api.post<OperationalShift>(
      `${this.path}/${shift.id}/extend`,
      {
        storeId: shift.storeId,
        version: shift.version,
        authorizedUntil,
        reason,
      },
      new HttpHeaders({ 'Idempotency-Key': idempotencyKey }),
    );
  }

  extensions(storeId: string, shiftId: string) {
    return this.api.get<OperationalShiftExtensionAudit[]>(`${this.path}/${shiftId}/extensions`, { storeId });
  }

  change(shift: OperationalShift, action: 'start-closing' | 'close', cashShiftId?: string) {
    return this.api.post<OperationalShift>(`${this.path}/${shift.id}/${action}`, {
      storeId: shift.storeId,
      version: shift.version,
      cashShiftId,
    });
  }

  reconcile(shift: OperationalShift, date: string) {
    return this.api.post<CashShift>(`${this.path}/${shift.id}/cash-period`, {
      storeId: shift.storeId,
      version: shift.version,
      date,
    });
  }

  count(shift: OperationalShift, period: CashShift, counted: string, reason: string, key: string) {
    return this.api.post<CashShift>(
      `${this.path}/${shift.id}/cash-count`,
      {
        storeId: shift.storeId,
        version: shift.version,
        cashShiftId: period.id,
        cashRevision: period.revision,
        counted,
        reason,
        lastCustomerHandled: true,
      },
      new HttpHeaders({ 'Idempotency-Key': key }),
    );
  }
}

export function allowsBusinessView(
  key: string,
  result: { key: string; status: OperationalStatus | null } | null | undefined,
): boolean {
  if (!result || result.key !== key || !result.status) return false;
  const status = result.status;
  const effective = status.effectiveStatus ?? status.status;
  return !status.required || status.exempt || effective === 'OPEN';
}
