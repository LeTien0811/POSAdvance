import { Routes } from '@angular/router';
import { SystemFieldDefinition } from '../../../shared/section-page.component';
import { catalogRoute } from '../models/catalog-inspector.page';

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
const RUN_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'status', label: 'Trạng thái' }, { key: 'createdAt', label: 'Tạo lúc' },
  { key: 'updatedAt', label: 'Cập nhật' },
];
export const machineModelEvaluationRoutes: Routes = [
  catalogRoute({
        title: 'Model Evaluation',
        description: 'Xem thông tin và chỉ số đo thật của từng lượt đánh giá; chưa có số đo sẽ hiển thị là chưa có dữ liệu.',
        panels: [{ title: 'Lượt đánh giá', loader: 'listEvaluations', fields: [...RUN_FIELDS, { key: 'evaluationRunId', label: 'Mã bản ghi' }] }],
      }, ['evaluations']),
];
