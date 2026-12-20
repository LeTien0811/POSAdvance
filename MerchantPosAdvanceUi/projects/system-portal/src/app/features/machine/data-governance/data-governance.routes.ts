import { Routes } from '@angular/router';
import { SystemFieldDefinition } from '../../../shared/section-page.component';
import { catalogRoute } from '../models/catalog-inspector.page';

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
const POLICY_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'policyKey', label: 'Khóa' }, { key: 'scopeType', label: 'Phạm vi' },
  { key: 'revisionNo', label: 'Revision' }, { key: 'status', label: 'Trạng thái' },
];
export const machineDataGovernanceRoutes: Routes = [
  catalogRoute({
        title: 'Data Governance, Retention & Legal Hold',
        description: 'Xem phiên bản mới nhất và thời hạn lưu giữ theo chính sách. Màn này không thay đổi chính sách hoặc legal hold.',
        panels: [{ title: 'Chính sách dữ liệu', loader: 'listDataPolicies', fields: [...POLICY_FIELDS, { key: 'policyId', label: 'Mã bản ghi' }] }],
      }, ['data-policies']),
];
