import { Routes } from '@angular/router';
import { SystemSectionData } from '../../../shared/section-page.component';
import { LegalKnowledgePage } from './legal-knowledge.page';

const LEGAL_SECTION: SystemSectionData = {
  title: 'Tri thức pháp lý',
  description: 'Nạp văn bản nguồn và theo dõi trạng thái duyệt. Văn bản mới chưa được công bố.',
  panels: [{
    title: 'Văn bản pháp lý',
    loader: 'listLegalDocuments',
    fields: [
      { key: 'title', label: 'Tiêu đề' },
      { key: 'documentType', label: 'Loại' },
      { key: 'documentNumber', label: 'Số văn bản' },
      { key: 'issuingAuthority', label: 'Cơ quan ban hành' },
      { key: 'knowledgeKind', label: 'Loại tri thức' },
      { key: 'latestReviewStatus', label: 'Trạng thái duyệt' },
    ],
  }],
};

export const machineLegalKnowledgeRoutes: Routes = [
  { path: '', component: LegalKnowledgePage, data: { ...LEGAL_SECTION } },
];
