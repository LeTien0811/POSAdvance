import { Routes } from '@angular/router';
import { SystemFieldDefinition } from '../../../shared/section-page.component';
import { section } from '../../../shared/section-route';

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
const POLICY_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'policyKey', label: 'Khóa' }, { key: 'scopeType', label: 'Phạm vi' },
  { key: 'revisionNo', label: 'Revision' }, { key: 'status', label: 'Trạng thái' },
];
export const machineDataGovernanceRoutes: Routes = [
  section('', {
        title: 'Data Governance, Retention & Legal Hold',
        description: 'Chính sách dữ liệu, lưu giữ và legal hold theo contract v1.1.',
        panels: [{ title: 'Chính sách dữ liệu', loader: 'listDataPolicies', fields: POLICY_FIELDS }],
      }),
];
