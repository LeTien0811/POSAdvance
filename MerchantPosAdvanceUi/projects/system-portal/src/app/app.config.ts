import { provideHttpClient, withInterceptors, withXsrfConfiguration } from '@angular/common/http';
import { ApplicationConfig } from '@angular/core';
import { provideAnimationsAsync } from '@angular/platform-browser/animations/async';
import { provideRouter } from '@angular/router';
import { providePortalTheme } from '@pos-advance/shared';
import { MessageService } from 'primeng/api';
import { routes } from './app.routes';
import { systemHttpInterceptor } from './core/system-http.interceptor';

/**
 * Cấu hình System Portal: router riêng, HTTP BFF cookie session riêng,
 * theme dùng chung với Merchant Portal qua @pos-advance/shared.
 */
export const appConfig: ApplicationConfig = {
  providers: [
    provideRouter(routes),
    provideHttpClient(
      withXsrfConfiguration({ cookieName: 'XSRF-TOKEN', headerName: 'X-XSRF-TOKEN' }),
      withInterceptors([systemHttpInterceptor]),
    ),
    provideAnimationsAsync(),
    providePortalTheme(),
    MessageService,
  ],
};
