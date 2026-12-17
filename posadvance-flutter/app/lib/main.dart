import 'package:flutter/material.dart';

import 'app.dart';
import 'core/api/api_client.dart';
import 'core/auth/auth_service.dart';
import 'core/config/app_config.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  final config = AppConfig.fromEnvironment();
  final cookieStore = InMemorySessionCookieStore();
  final apiClient = ApiClient(config: config, cookieStore: cookieStore);
  final authService = AuthService(
    config: config,
    launcher: FlutterWebAuthLauncher(),
    apiClient: apiClient,
  );
  runApp(PosAdvanceApp(config: config, authService: authService));
}
