import { Routes } from '@angular/router';
import { SystemFieldDefinition } from '../../../shared/section-page.component';
import { section } from '../../../shared/section-route';

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
const RULE_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'ruleKey', label: 'Khóa' }, { key: 'name', label: 'Tên' },
  { key: 'ruleType', label: 'Loại' }, { key: 'scope', label: 'Phạm vi' },
  { key: 'latestRevisionNo', label: 'Revision' }, { key: 'latestStatus', label: 'Trạng thái' },
];
export const machineRulesRoutes: Routes = [
  section('', {
        title: 'AI Rule Governance',
        description: 'Quy tắc AI và duyệt bốn mắt theo contract v1.1.',
        panels: [{ title: 'Quy tắc AI', loader: 'listRules', fields: RULE_FIELDS }],
      }),
];
