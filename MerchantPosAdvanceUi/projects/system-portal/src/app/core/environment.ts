/**
 * Cấu hình môi trường của System Portal.
 * URL lấy từ biến build-time, không hard-code địa chỉ vận hành trong source.
 * Machine Service để trống khi Gateway chưa map route: giao diện khi đó
 * hiển thị BLOCKED_BACKEND_ENDPOINT thay vì gọi địa chỉ bịa.
 */
export const environment = {
  backendUrl: import.meta.env['NG_APP_BACKEND_URL'] || '',
  keycloakUrl: import.meta.env['NG_APP_KEYCLOAK_URL'] || '',
  machineServiceUrl: import.meta.env['NG_APP_MACHINE_SERVICE_URL'] || '',
} as const;
