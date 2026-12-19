import { Routes } from '@angular/router';
import { WorkingDirectoryPage } from './working-directory.page';

/**
 * Route danh bạ kỳ làm việc + mời thành viên, tách khỏi app.routes.ts.
 * Guard quyền theo WorkingContext do policy điều hướng
 * /dashboard/staff/directory và Backend quyết định cuối cùng.
 */
export const workingDirectoryRoutes: Routes = [{ path: '', component: WorkingDirectoryPage }];
