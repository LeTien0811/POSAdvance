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
  bool _exchanging = false;
  int _attempt = 0;
  String? _validatedCode;

  void _clearPending() {
    _pendingState = null;
    _pendingVerifier = null;
    _validatedCode = null;
  }

  Future<AuthCallback> signIn() async {
    if (_signingIn || _exchanging) {
      return const AuthCallback(error: 'Đăng nhập đang diễn ra.');
    }
    _signingIn = true;
    try {
      _clearPending();
      return await _signIn();
    } catch (_) {
      _clearPending();
      rethrow;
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
    final attempt = ++_attempt;
    await apiClient.invalidateSession();
    if (attempt != _attempt) return const AuthCallback(error: 'Đăng nhập đã bị huỷ.');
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
    if (attempt != _attempt) return const AuthCallback(error: 'Đăng nhập đã bị huỷ.');
    final callback = parseAuthCallback(
      callbackUri,
      expectedState: state,
      expectedScheme: config.authCallbackScheme,
    );
    if (callback.isSuccess) {
      _validatedCode = callback.oneTimeCode;
    } else {
      _clearPending();
    }
    return callback;
  }

  /// Đổi one-time code + state lấy cookie SESSION (Gateway A1), rồi nạp
  /// /api/v1/me (A2/A4) để lấy allowedFeatureIds + contextHeaders.
  Future<SessionInfo> exchangeOneTimeCode(String code) async {
    final state = _pendingState;
    final verifier = _pendingVerifier;
    if (_exchanging || state == null || verifier == null || code != _validatedCode) {
      throw const ApiException('Thiếu state đăng nhập hợp lệ.', code: 'AUTH_STATE_MISSING');
    }
    _clearPending();
    _exchanging = true;
    final attempt = _attempt;
    try {
      await apiClient.post('/api/v1/auth/mobile/exchange',
          body: {'code': code, 'state': state, 'codeVerifier': verifier});
      final raw = await apiClient.get('/api/v1/me');
      if (attempt != _attempt) {
        throw const ApiException('Phiên đã thay đổi.', code: 'STALE_CONTEXT');
      }
      final me = raw is Map && raw['data'] is Map ? raw['data'] : raw;
      if (me is! Map) {
        throw const ApiException('Phản hồi phiên không hợp lệ.', code: 'INVALID_RESPONSE');
      }
      final rawHeaders = me['contextHeaders'];
      final rawFeatures = me['allowedFeatureIds'];
      if (rawHeaders is! Map || rawHeaders.values.any((v) => v is! String) ||
          rawFeatures is! List || rawFeatures.any((f) => f is! String)) {
        throw const ApiException('Phản hồi phiên thiếu allowedFeatureIds/contextHeaders.', code: 'INVALID_RESPONSE');
      }
      final headers = <String, String>{
        for (final e in rawHeaders.entries) '${e.key}': e.value as String,
      };
      apiClient.setContextHeaders(headers);
      return SessionInfo(
        displayName: '${me['membershipType'] ?? 'Người dùng'}',
        workspaceName: me['merchantId']?.toString(),
        allowedFeatureIds: rawFeatures.cast<String>().toSet(),
      );
    } catch (_) {
      await apiClient.invalidateSession();
      rethrow;
    } finally {
      _exchanging = false;
    }
  }

  Future<void> signOut() async {
    _attempt++;
    _clearPending();
    apiClient.clearContextHeaders();
    try {
      // POST /api/v1/auth/logout là contract hiện hữu của Gateway (CSRF cookie).
      await apiClient.delete('/api/v1/auth/mobile/session');
    } finally {
      // Luôn xoá session local kể cả khi Gateway không phản hồi, tránh
      // request sau vẫn gửi cookie phiên cũ.
      await apiClient.invalidateSession();
    }
  }
}
