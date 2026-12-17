import 'dart:math';

import 'package:flutter_web_auth_2/flutter_web_auth_2.dart';

import '../api/api_client.dart';
import '../config/app_config.dart';

enum AuthStatus { unknown, unauthenticated, authenticated }

/// Phiên làm việc phía client. Chỉ chứa thông tin hiển thị + workspace do
/// Backend trả về; quyền/View-Action luôn lấy từ Backend, không tự suy diễn.
class SessionInfo {
  const SessionInfo({
    required this.displayName,
    this.workspaceName,
    this.allowedFeatureIds = const {},
  });
  final String displayName;
  final String? workspaceName;

  /// Feature id Backend cho phép hiển thị (View/Action projection).
  /// Rỗng = chưa có contract -> app không tự mở thêm chức năng.
  final Set<String> allowedFeatureIds;
}

/// Mở system authentication browser (Chrome Custom Tab / ASWebAuthenticationSession)
/// và nhận callback về app. Tuyệt đối không dùng WebView nhúng để đăng nhập.
abstract interface class SystemBrowserLauncher {
  Future<Uri> authenticate({
    required Uri loginUri,
    required String callbackScheme,
  });
}

class FlutterWebAuthLauncher implements SystemBrowserLauncher {
  @override
  Future<Uri> authenticate({
    required Uri loginUri,
    required String callbackScheme,
  }) async {
    final result = await FlutterWebAuth2.authenticate(
      url: loginUri.toString(),
      callbackUrlScheme: callbackScheme,
    );
    return Uri.parse(result);
  }
}

/// Kết quả callback đã kiểm tra state chống CSRF của luồng đăng nhập.
class AuthCallback {
  const AuthCallback({this.oneTimeCode, this.error});
  final String? oneTimeCode;
  final String? error;
  bool get isSuccess => oneTimeCode != null && error == null;
}

/// Parse + validate callback `posadvance://auth/callback?code=...&state=...`.
/// Tên tham số code/state là đề xuất contract, cần Gateway xác nhận
/// (docs/API_CONTRACTS_NEEDED.md mục A1) — không tự coi là API thật.
AuthCallback parseAuthCallback(
  Uri uri, {
  required String expectedState,
  String expectedScheme = 'posadvance',
}) {
  if (uri.scheme != expectedScheme ||
      uri.host != 'auth' ||
      uri.path != '/callback') {
    return const AuthCallback(error: 'Callback không hợp lệ.');
  }
  if (uri.queryParameters['state'] != expectedState) {
    return const AuthCallback(error: 'State không khớp, đã huỷ đăng nhập.');
  }
  final error = uri.queryParameters['error'];
  if (error != null) return AuthCallback(error: error);
  final code = uri.queryParameters['code'];
  if (code == null || code.isEmpty) {
    return const AuthCallback(error: 'Thiếu mã xác thực một lần.');
  }
  return AuthCallback(oneTimeCode: code);
}

String generateAuthState([Random? random]) {
  final r = random ?? Random.secure();
  return List.generate(32, (_) => r.nextInt(16).toRadixString(16)).join();
}

/// Điều phối đăng nhập tương thích Gateway BFF:
/// app -> system browser -> Gateway /oauth2/authorization/keycloak -> Keycloak
/// -> Gateway tạo session BFF -> redirect callback về app kèm one-time code
/// -> app đổi code lấy session cookie qua ApiClient (contract A1).
/// App không bao giờ nhận/giữ access token hay refresh token.
class AuthService {
  AuthService({
    required this.config,
    required this.launcher,
    required this.apiClient,
  });
  final AppConfig config;
  final SystemBrowserLauncher launcher;
  final ApiClient apiClient;

  Future<AuthCallback> signIn() async {
    if (!config.isGatewayConfigured) {
      return const AuthCallback(
        error: 'Chưa cấu hình Gateway URL (POSADVANCE_GATEWAY_URL).',
      );
    }
    final state = generateAuthState();
    final loginUri = config.loginUri.replace(
      queryParameters: {'mobile_callback': config.callbackUrl, 'state': state},
    );
    final callbackUri = await launcher.authenticate(
      loginUri: loginUri,
      callbackScheme: config.authCallbackScheme,
    );
    return parseAuthCallback(
      callbackUri,
      expectedState: state,
      expectedScheme: config.authCallbackScheme,
    );
  }

  /// Đổi one-time code lấy session: CHỜ contract chính thức từ Gateway.
  /// Không tự suy diễn endpoint nên hiện ném lỗi rõ ràng thay vì gọi bừa.
  Future<SessionInfo> exchangeOneTimeCode(String code) async {
    throw const ApiException(
      'Chưa có contract đổi mã đăng nhập một lần của Gateway (A1).',
      code: 'CONTRACT_MISSING',
    );
  }

  Future<void> signOut() async {
    try {
      // POST /api/v1/auth/logout là contract hiện hữu của Gateway (CSRF cookie).
      await apiClient.post('/api/v1/auth/logout');
    } finally {
      // Luôn xoá session local kể cả khi Gateway không phản hồi, tránh
      // request sau vẫn gửi cookie phiên cũ.
      await apiClient.cookieStore.clear();
    }
  }
}
