import { Routes } from '@angular/router';
import { SystemUnitsPageComponent } from './system-units.page';

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
export const systemUnitsRoutes: Routes = [{ path: '', component: SystemUnitsPageComponent }];
