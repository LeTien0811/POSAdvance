import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { map } from 'rxjs/operators';
import { ApiService } from '../systems/api.service';
import { PageResult } from '../../models/pagination.model';
import { PrimeTableAdapter } from '../../../shared/utils/prime-table.adapter';

export type MembershipStatus = 'INACTIVE' | 'CLOSED' | 'ACTIVE' | 'SUSPENDED' | 'TERMINATED';
export type BusinessRole = 'STORE_MANAGER' | 'CASHIER' | 'INVENTORY_STAFF' | 'ACCOUNTANT';
export type StaffingRequestType = 'NEW_HIRE' | 'INTERNAL_TRANSFER';
export type RequestStatus = 'PENDING' | 'APPROVED' | 'REJECTED';
export type IncidentType = 'WARNING' | 'WRITTEN_WARNING' | 'SUSPENSION' | 'TERMINATION_RECOMMENDATION';

/**
 * Phản hồi chi tiết cơ sở phân công cho nhân viên theo Backend Contract
 */
export interface MemberStoreResponse {
  storeId: string;
  storeName: string;
  storeAddress?: string;
  storePhone?: string;
  effectiveFrom?: string;
  effectiveTo?: string;
}

/**
 * Phản hồi thông tin nhân sự / thành viên từ Backend API:
 * GET /api/v1/memberships
 */
export interface MerchantMemberResponse {
  roles?: {roleId: string; code: string; name: string}[];
  membershipId: string;
  firstName: string;
  lastName: string;
  email: string;
  phone: string;
  status: string;
  membershipType: string;
  joinedAt: string;
  stores: MemberStoreResponse[];
}

/**
 * Tham số tìm kiếm, phân trang và sắp xếp gửi lên Backend API
 */
export interface MerchantMemberQueryParams {
  keyword?: string;
  membershipType?: string;
  status?: string;
  page?: number;
  size?: number;
  sort?: string;
}

export interface StaffMember {
  id: string;
  fullName: string;
  phone: string;
  email: string;
  businessRole: BusinessRole;
  storeId: string;
  storeName: string;
  status: MembershipStatus;
  joinedDate: string;
  avatarUrl?: string;
  incidentCount?: number;
}

export interface StoreStaffGroup {
  storeId: string;
  storeName: string;
  address: string;
  totalStaff: number;
  activeStaff: number;
  suspendedStaff: number;
  terminatedStaff: number;
  staffList: StaffMember[];
}

export interface StaffingRequest {
  requestId: string;
  storeId: string;
  storeName: string;
  requestedBy: string;
  requestedRole: BusinessRole;
  quantity: number;
  reason: string;
  requestType: StaffingRequestType;
  status: RequestStatus;
  createdAt: string;
  reviewedBy?: string;
  reviewedAt?: string;
  targetStaffId?: string;
  targetStaffName?: string;
}

export interface StoreAssignment {
  id: string;
  staffId: string;
  staffName: string;
  fromStoreId?: string;
  fromStoreName?: string;
  toStoreId: string;
  toStoreName: string;
  status: 'ACTIVE' | 'TEMPORARILY_INACTIVE' | 'ENDED';
  assignedAt: string;
  note?: string;
}

export interface DisciplinaryAction {
  id: string;
  staffId: string;
  staffName: string;
  storeName: string;
  incidentType: IncidentType;
  reason: string;
  status: 'PENDING_REVIEW' | 'APPROVED' | 'REJECTED';
  proposedBy: string;
  createdAt: string;
  reviewedBy?: string;
  reviewedAt?: string;
}

export interface PromotionRequest {
  id: string;
  staffId: string;
  staffName: string;
  storeName: string;
  currentRole: BusinessRole;
  proposedRole: BusinessRole;
  reason: string;
  achievement: string;
  status: 'PENDING_REVIEW' | 'APPROVED' | 'REJECTED';
  proposedBy: string;
  createdAt: string;
  reviewedBy?: string;
  reviewedAt?: string;
}

@Injectable({
  providedIn: 'root',
})
export class StaffManagementService {
  private readonly apiService = inject(ApiService);

  /**
   * Endpoint danh bạ nhân sự / thành viên merchant theo Backend Spring Boot Controller
   */
  private readonly membershipsUrl = '/api/v1/memberships';

  /**
   * Endpoint cấu hình sẵn cho các nghiệp vụ nội bộ khác
   */
  private readonly baseUrl = '/api/v1/merchants/staff';

  /**
   * Lấy danh sách thành viên / nhân viên merchant có phân trang, tìm kiếm và sắp xếp.
   * Kết nối trực tiếp tới Backend API: GET /api/v1/memberships
   */
  getMerchantMemberships(
    params: MerchantMemberQueryParams = {},
  ): Observable<PageResult<MerchantMemberResponse>> {
    const queryParams: Record<string, string | number> = {};

    if (params.keyword && params.keyword.trim()) {
      queryParams['keyword'] = params.keyword.trim();
    }
    if (params.membershipType && params.membershipType !== 'ALL') {
      queryParams['membershipType'] = params.membershipType;
    }
    if (params.status && params.status !== 'ALL') {
      queryParams['status'] = params.status;
    }
    queryParams['page'] = params.page !== undefined ? params.page : 0;
    queryParams['size'] = params.size !== undefined ? params.size : 10;
    if (params.sort) {
      queryParams['sort'] = params.sort;
    }

    return this.apiService.get<any>(this.membershipsUrl, queryParams).pipe(
      map((response) =>
        PrimeTableAdapter.toPageResult<MerchantMemberResponse>(
          response,
          Number(queryParams['page']),
          Number(queryParams['size']),
        ),
      ),
    );
  }

  /**
   * Lấy danh sách toàn bộ nhân viên (Owner thấy toàn bộ, Store Manager thấy theo Store)
   */
  getStaffMembers(storeId?: string): Observable<StaffMember[]> {
    const url = storeId ? `${this.baseUrl}?storeId=${storeId}` : this.baseUrl;
    return this.apiService.get<StaffMember[]>(url);
  }

  /**
   * Lấy danh sách nhân viên gom nhóm theo Store (cho giao diện phân cấp Store Managerment / Staff Directory)
   */
  getStoreStaffGroups(): Observable<StoreStaffGroup[]> {
    return this.apiService.get<StoreStaffGroup[]>(`${this.baseUrl}/groups`);
  }

  /**
   * Lấy danh sách yêu cầu tuyển dụng / điều chuyển nhân sự (Staffing Requests)
   */
  getStaffingRequests(storeId?: string, status?: RequestStatus): Observable<StaffingRequest[]> {
    let url = `${this.baseUrl}/requests`;
    const params: string[] = [];
    if (storeId) params.push(`storeId=${storeId}`);
    if (status) params.push(`status=${status}`);
    if (params.length > 0) url += `?${params.join('&')}`;
    return this.apiService.get<StaffingRequest[]>(url);
  }

  /**
   * Tạo yêu cầu nhân sự mới (Store Manager yêu cầu NEW_HIRE hoặc INTERNAL_TRANSFER)
   */
  createStaffingRequest(payload: Partial<StaffingRequest>): Observable<StaffingRequest> {
    return this.apiService.post<StaffingRequest>(`${this.baseUrl}/requests`, payload);
  }

  /**
   * Owner duyệt hoặc từ chối yêu cầu nhân sự
   */
  reviewStaffingRequest(
    requestId: string,
    action: 'APPROVED' | 'REJECTED',
    note?: string,
  ): Observable<StaffingRequest> {
    return this.apiService.patch<StaffingRequest>(`${this.baseUrl}/requests/${requestId}/review`, {
      action,
      note,
    });
  }

  /**
   * Thêm nhân viên mới trực tiếp (Staff Onboarding)
   */
  createStaffMember(payload: Partial<StaffMember>): Observable<StaffMember> {
    return this.apiService.post<StaffMember>(this.baseUrl, payload);
  }

  /**
   * Điều chuyển nhân viên sang cửa hàng khác (Store Assignment)
   */
  transferStaff(payload: Partial<StoreAssignment>): Observable<StoreAssignment> {
    return this.apiService.post<StoreAssignment>(`${this.baseUrl}/assignments`, payload);
  }

  /**
   * Tạo đề xuất kỷ luật / cảnh cáo nhân viên (Disciplinary Action)
   */
  createDisciplinaryAction(payload: Partial<DisciplinaryAction>): Observable<DisciplinaryAction> {
    return this.apiService.post<DisciplinaryAction>(`${this.baseUrl}/discipline`, payload);
  }

  /**
   * Tạo đề xuất thăng chức (Promotion Request)
   */
  createPromotionRequest(payload: Partial<PromotionRequest>): Observable<PromotionRequest> {
    return this.apiService.post<PromotionRequest>(`${this.baseUrl}/promotions`, payload);
  }
}
