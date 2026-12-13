import { PayOsConfig } from '../../core/services/finance/payos-config.service';

export const MOCK_PAYOS_CONFIG: PayOsConfig = {
  clientId: 'payos-client-id-demo',
  apiKey: 'payos-api-key-demo',
  checksumKey: 'payos-checksum-key-demo',
  environment: 'SANDBOX',
  webhookUrl: 'https://api.merchant.com/v1/payos/webhook',
};
