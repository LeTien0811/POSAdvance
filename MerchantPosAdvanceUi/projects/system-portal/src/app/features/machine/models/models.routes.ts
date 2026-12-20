import { Routes } from '@angular/router';
import { SystemFieldDefinition } from '../../../shared/section-page.component';
import { catalogRoute } from './catalog-inspector.page';

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
const MODEL_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'family', label: 'Dòng model' },
  { key: 'status', label: 'Vòng đời' },
  { key: 'quantization', label: 'Quantization' },
  { key: 'modelArtifactId', label: 'Mã artifact' },
];
export const machineModelsRoutes: Routes = [
  catalogRoute({
        title: 'Model Lifecycle',
        description: 'Danh sách mô hình đã đăng ký, phiên bản và giấy phép. Cấu hình phát hành không thực hiện từ màn này.',
        panels: [{ title: 'Model artifact', loader: 'listModels', fields: MODEL_FIELDS }],
      }, ['models']),
];
