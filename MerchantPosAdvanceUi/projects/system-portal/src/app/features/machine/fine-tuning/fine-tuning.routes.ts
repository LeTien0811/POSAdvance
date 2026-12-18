import { Routes } from '@angular/router';
import { SystemFieldDefinition } from '../../../shared/section-page.component';
import { section } from '../../../shared/section-route';

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
const RUN_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'status', label: 'Trạng thái' }, { key: 'createdAt', label: 'Tạo lúc' },
  { key: 'updatedAt', label: 'Cập nhật' },
];
export const machineFineTuningRoutes: Routes = [
  section('', {
        title: 'Fine-tuning & Quantization',
        description: 'FineTuneRun và QuantizationRun theo contract v1.1.',
        panels: [
          { title: 'Fine-tuning', loader: 'listFineTuneRuns', fields: RUN_FIELDS },
          { title: 'Quantization', loader: 'listQuantizationRuns', fields: RUN_FIELDS },
        ],
      }),
];
