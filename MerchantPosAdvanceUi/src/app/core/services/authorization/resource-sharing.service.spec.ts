import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { ResourceSharingService, CreateSharingGrantRequest } from './resource-sharing.service';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';

describe('ResourceSharingService - ADV-SHARE Authorization Alignment', () => {
  let service: ResourceSharingService;
  let mockApiService: any;
  let mockLogger: any;

  beforeEach(() => {
    mockApiService = {
      get: vi.fn(),
      post: vi.fn(),
    };

    mockLogger = {
      info: vi.fn(),
      warn: vi.fn(),
      error: vi.fn(),
    };

    TestBed.configureTestingModule({
      providers: [
        ResourceSharingService,
        { provide: ApiService, useValue: mockApiService },
        { provide: NGXLogger, useValue: mockLogger },
      ],
    });

    service = TestBed.inject(ResourceSharingService);
  });

  it('gọi đúng POST /api/v1/authorization/sharing-grants khi tạo chia sẻ', () => {
    const req: CreateSharingGrantRequest = {
      resourceType: 'CATEGORY',
      resourceId: 'all',
      targetScope: 'STORE',
      targetId: 'store-1',
      allowedActions: 'DISCOVER,VIEW,ADOPT',
    };

    mockApiService.post.mockReturnValue(
      of({ data: { grantId: 'grant-1', status: 'ACTIVE', ...req } }),
    );

    service.createGrant(req).subscribe((res) => {
      expect(res.grantId).toBe('grant-1');
      expect(res.status).toBe('ACTIVE');
    });

    expect(mockApiService.post).toHaveBeenCalledWith(
      '/api/v1/authorization/sharing-grants',
      req,
    );
  });

  it('gọi đúng GET /api/v1/authorization/sharing-grants khi lấy danh sách', () => {
    mockApiService.get.mockReturnValue(
      of({ data: [{ grantId: 'grant-1', status: 'ACTIVE' }] }),
    );

    service.listGrants().subscribe((res) => {
      expect(res.length).toBe(1);
    });

    expect(mockApiService.get).toHaveBeenCalledWith('/api/v1/authorization/sharing-grants');
  });

  it('gọi đúng POST /api/v1/authorization/sharing-grants/{grantId}/revoke khi thu hồi chia sẻ', () => {
    mockApiService.post.mockReturnValue(
      of({ data: { grantId: 'grant-1', status: 'REVOKED' } }),
    );

    service.revokeGrant('grant-1').subscribe((res) => {
      expect(res.status).toBe('REVOKED');
    });

    expect(mockApiService.post).toHaveBeenCalledWith(
      '/api/v1/authorization/sharing-grants/grant-1/revoke',
      {},
    );
  });
});
