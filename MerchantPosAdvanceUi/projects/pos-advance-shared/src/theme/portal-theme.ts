import Aura from '@primeuix/themes/aura';
import { providePrimeNG } from 'primeng/config';

/**
 * Cấu hình theme dùng chung cho cả hai Portal.
 * Nguồn sự thật màu sắc là global stylesheet của workspace
 * (src/styles.css và src/styles/_variables.scss); thư viện này chỉ
 * thống nhất PrimeNG preset và dark-mode selector, không định nghĩa
 * bảng màu riêng và không đổi màu thương hiệu.
 */
export function providePortalTheme() {
  return providePrimeNG({
    theme: { preset: Aura, options: { darkModeSelector: '.dark' } },
  });
}
