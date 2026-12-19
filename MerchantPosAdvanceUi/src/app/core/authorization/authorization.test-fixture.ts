import { signal } from '@angular/core';
import { buildQuickCommands, filterNavigation, POS_ADVANCE_NAVIGATION } from '../../layouts/dashboard_layout/models/dashboard.navigation';
export const presentationAuthorization = {
  can: (_code: string) => true, canAny: () => true, canAll: () => true, canAvailable: () => true,
  canAccess: (policy: any) => !policy?.unsupported,
  isOwner: signal(true), isManagement: signal(true), ready: signal(true), personaLabel: signal('Chủ Merchant'),
  // Facade thật là computed signal; template gọi groupViewAllowed().
  groupViewAllowed: signal(false), merchantViewAllowed: signal(true),
  landingRoute: signal('/dashboard/overview'),
  commands: signal(buildQuickCommands(filterNavigation(POS_ADVANCE_NAVIGATION, p => !p.unsupported))),
};
