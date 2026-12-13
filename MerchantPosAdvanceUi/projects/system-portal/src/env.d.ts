// Biến môi trường build-time của System Portal (ngx-env, giống Merchant Portal).
declare interface Env {
  readonly NODE_ENV: string;
  readonly NG_APP_BACKEND_URL: string;
  readonly NG_APP_KEYCLOAK_URL: string;
  readonly NG_APP_MACHINE_SERVICE_URL: string;
  [key: string]: any;
}
declare interface ImportMeta {
  readonly env: Env;
}
