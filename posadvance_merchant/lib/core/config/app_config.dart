import 'package:flutter/foundation.dart';

/// Cấu hình qua --dart-define, không hardcode môi trường trong source.
/// Ví dụ dev mock: flutter run --dart-define=POSADVANCE_MOCK=true
/// Ví dụ thật:  --dart-define=POSADVANCE_GATEWAY_URL=https://gateway.example.vn
class AppConfig {
  const AppConfig({
    required this.gatewayBaseUrl,
    required this.useMockData,
    required this.authCallbackScheme,
  });

  /// Gateway BFF (OAuth2 login + session cookie + CSRF), xem docs/AUTH_ARCHITECTURE.md.
  final String gatewayBaseUrl;

  /// Mock chỉ cho dev/test. Release build ép false bất kể dart-define.
  final bool useMockData;

  /// Custom scheme nhận callback từ system browser: posadvance://auth/callback
  final String authCallbackScheme;

  factory AppConfig.fromEnvironment() {
    const mock = bool.fromEnvironment('POSADVANCE_MOCK');
    return AppConfig(
      gatewayBaseUrl: const String.fromEnvironment(
        'POSADVANCE_GATEWAY_URL',
        defaultValue: '',
      ),
      useMockData: mock && !kReleaseMode,
      authCallbackScheme: const String.fromEnvironment(
        'POSADVANCE_AUTH_SCHEME',
        defaultValue: 'posadvance',
      ),
    );
  }

  Uri get loginUri =>
      Uri.parse(gatewayBaseUrl).resolve('/oauth2/authorization/keycloak');
  Uri get logoutUri => Uri.parse(gatewayBaseUrl).resolve('/api/v1/auth/logout');
  String get callbackUrl => '$authCallbackScheme://auth/callback';
  bool get isGatewayConfigured => gatewayBaseUrl.isNotEmpty;
}
