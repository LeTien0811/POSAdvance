/**
 * Cấu hình môi trường của System Portal.
 * URL lấy từ biến build-time, không hard-code địa chỉ vận hành trong source.
 * Hỗ trợ giá trị 'same-origin' hoặc '/' để dùng relative URL '/api/v1/...'
 * theo đúng hợp đồng Same-origin BFF (cookie SESSION + CSRF + TokenRelay).
 * Để trống khi Gateway chưa map route: giao diện hiển thị BLOCKED_BACKEND_ENDPOINT.
 */
const rawMachineServiceUrl = (import.meta.env?.['NG_APP_MACHINE_SERVICE_URL'] || '').trim();

export function resolveSameOriginBaseUrl(rawUrl: string): { configured: boolean; baseUrl: string } {
  const normalized = (rawUrl || '').trim();
  if (!normalized) {
    return { configured: false, baseUrl: '' };
  }
  if (normalized === 'same-origin' || normalized === '/') {
    return { configured: true, baseUrl: '' };
  }
  return { configured: true, baseUrl: normalized.replace(/\/+$/, '') };
}

const resolvedMachine = resolveSameOriginBaseUrl(rawMachineServiceUrl);

export const environment = {
  backendUrl: (import.meta.env?.['NG_APP_BACKEND_URL'] || '').trim().replace(/\/+$/, ''),
  keycloakUrl: (import.meta.env?.['NG_APP_KEYCLOAK_URL'] || '').trim().replace(/\/+$/, ''),
  machineServiceConfigured: resolvedMachine.configured,
  machineServiceUrl: resolvedMachine.baseUrl,
} as const;
