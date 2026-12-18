import { Routes } from '@angular/router';
import { SystemFieldDefinition } from '../../../shared/section-page.component';
import { section } from '../../../shared/section-route';

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
const RUN_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'status', label: 'Trạng thái' }, { key: 'createdAt', label: 'Tạo lúc' },
  { key: 'updatedAt', label: 'Cập nhật' },
];
export const machineModelEvaluationRoutes: Routes = [
  section('', {
        title: 'Model Evaluation',
        description: 'Đánh giá chất lượng model và RAG theo contract v1.1.',
        panels: [{ title: 'Lượt đánh giá', loader: 'listEvaluations', fields: RUN_FIELDS }],
      }),
];
