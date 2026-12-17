import 'dart:math';

import 'package:flutter_web_auth_2/flutter_web_auth_2.dart';

import '../api/api_client.dart';
import '../config/app_config.dart';
import 'pkce.dart';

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
  return List.generate(64, (_) => r.nextInt(16).toRadixString(16)).join();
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
  String? _pendingState;
  String? _pendingVerifier;
  bool _signingIn = false;

  Future<AuthCallback> signIn() async {
    if (_signingIn) {
      return const AuthCallback(error: 'Đăng nhập đang diễn ra.');
    }
    _signingIn = true;
    try {
      return await _signIn();
    } finally {
      _signingIn = false;
    }
  }

  Future<AuthCallback> _signIn() async {
    if (!config.isGatewayConfigured) {
      return const AuthCallback(
        error: 'Chưa cấu hình Gateway URL (POSADVANCE_GATEWAY_URL).',
      );
    }
    final state = generateAuthState();
    final pkce = generatePkcePair();
    _pendingState = state;
    _pendingVerifier = pkce.verifier;
    // PKCE S256 thật: Gateway lưu challenge lúc /start, one-time code chỉ
    // đổi được kèm verifier tương ứng (kẻ chặn callback không có verifier).
    final loginUri = config.loginUri.replace(queryParameters: {
      'state': state,
      'code_challenge': pkce.challenge,
      'code_challenge_method': 'S256',
    });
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

  /// Đổi one-time code + state lấy cookie SESSION (Gateway A1), rồi nạp
  /// /api/v1/me (A2/A4) để lấy allowedFeatureIds + contextHeaders.
  Future<SessionInfo> exchangeOneTimeCode(String code) async {
    final state = _pendingState;
    final verifier = _pendingVerifier;
    _pendingState = null;
    _pendingVerifier = null;
    if (state == null || verifier == null) {
      throw const ApiException('Thiếu state đăng nhập.', code: 'AUTH_STATE_MISSING');
    }
    try {
      await apiClient.post('/api/v1/auth/mobile/exchange',
          body: {'code': code, 'state': state, 'codeVerifier': verifier});
    } catch (_) {
      // Exchange thất bại: không giữ cookie/context dở dang của phiên khác.
      apiClient.clearContextHeaders();
      await apiClient.cookieStore.clear();
      rethrow;
    }
    final me = await apiClient.get('/api/v1/me');
    if (me is! Map) {
      throw const ApiException('Phản hồi phiên không hợp lệ.', code: 'INVALID_RESPONSE');
    }
    final rawHeaders = me['contextHeaders'];
    final rawFeatures = me['allowedFeatureIds'];
    if (rawHeaders is! Map || rawFeatures is! List ||
        rawFeatures.any((f) => f is! String)) {
      apiClient.clearContextHeaders();
      await apiClient.cookieStore.clear();
      throw const ApiException('Phản hồi phiên thiếu allowedFeatureIds/contextHeaders.',
          code: 'INVALID_RESPONSE');
    }
    final headers = <String, String>{
      for (final e in rawHeaders.entries)
        if (e.value != null) '${e.key}': '${e.value}',
    };
    apiClient.setContextHeaders(headers);
    final features = rawFeatures.cast<String>().toSet();
    return SessionInfo(
      displayName: '${me['membershipType'] ?? 'Người dùng'}',
      workspaceName: me['merchantId']?.toString(),
      allowedFeatureIds: features,
    );
  }

  Future<void> signOut() async {
    try {
      // POST /api/v1/auth/logout là contract hiện hữu của Gateway (CSRF cookie).
      await apiClient.delete('/api/v1/auth/mobile/session');
    } finally {
      // Luôn xoá session local kể cả khi Gateway không phản hồi, tránh
      // request sau vẫn gửi cookie phiên cũ.
      _pendingState = null;
      _pendingVerifier = null;
      apiClient.clearContextHeaders();
      await apiClient.cookieStore.clear();
    }
  }
}
