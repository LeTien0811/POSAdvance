import { Routes } from '@angular/router';
import { SystemFieldDefinition } from '../../../shared/section-page.component';
import { section } from '../../../shared/section-route';

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
const MODEL_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'family', label: 'Dòng model' },
  { key: 'status', label: 'Vòng đời' },
  { key: 'quantization', label: 'Quantization' },
  { key: 'modelArtifactId', label: 'Mã artifact' },
];
export const machineModelsRoutes: Routes = [
  section('', {
        title: 'Model Lifecycle',
        description: 'Registry và vòng đời model, baseline BGE-M3/Qwen3-4B/Gemma 3 4B QAT.',
        panels: [{ title: 'Model artifact', loader: 'listModels', fields: MODEL_FIELDS }],
      }),
];
