import { Routes } from '@angular/router';
import { SystemFieldDefinition } from '../../../shared/section-page.component';
import { catalogRoute } from '../models/catalog-inspector.page';

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
const RUN_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'status', label: 'Trạng thái' }, { key: 'createdAt', label: 'Tạo lúc' },
  { key: 'updatedAt', label: 'Cập nhật' },
];
export const machineFineTuningRoutes: Routes = [
  catalogRoute({
        title: 'Fine-tuning & Quantization',
        description: 'Theo dõi các lượt tinh chỉnh, lượng tử hóa và công việc nền. Màn này chỉ xem trạng thái.',
        panels: [
          { title: 'Fine-tuning', loader: 'listFineTuneRuns', fields: [...RUN_FIELDS, { key: 'fineTuneRunId', label: 'Mã lượt' }] },
          { title: 'Quantization', loader: 'listQuantizationRuns', fields: [...RUN_FIELDS, { key: 'quantizationRunId', label: 'Mã lượt' }] },
        ],
      }, ['fine-tune-runs', 'quantization-runs']),
];
