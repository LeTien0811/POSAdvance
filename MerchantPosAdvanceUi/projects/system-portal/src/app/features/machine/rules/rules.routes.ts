import { Routes } from '@angular/router';

export const machineRulesRoutes: Routes = [
  { path: '', loadComponent: () => import('./rules-workflow.page').then(m => m.RulesWorkflowPage) },
];
