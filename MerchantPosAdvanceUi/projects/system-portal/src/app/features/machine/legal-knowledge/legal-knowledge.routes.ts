import { Routes } from '@angular/router';
import { SystemFieldDefinition } from '../../../shared/section-page.component';
import { section } from '../../../shared/section-route';

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
const LEGAL_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'title', label: 'Tiêu đề' }, { key: 'documentType', label: 'Loại' },
  { key: 'documentNumber', label: 'Số văn bản' },
  { key: 'issuingAuthority', label: 'Cơ quan ban hành' },
  { key: 'knowledgeKind', label: 'Loại tri thức' },
];
export const machineLegalKnowledgeRoutes: Routes = [
  section('', {
        title: 'Legal Knowledge, Review & Approval',
        description: 'Tri thức pháp lý KR-01/KR-02 theo contract v1.1.',
        panels: [{ title: 'Văn bản pháp lý', loader: 'listLegalDocuments', fields: LEGAL_FIELDS }],
      }),
];
