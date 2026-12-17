import 'dart:async';
import 'dart:convert';

import 'package:http/http.dart' as http;

import '../config/app_config.dart';

/// Lỗi API chuẩn hoá cho UI. Không lộ raw body/cookie/token ra màn hình.
class ApiException implements Exception {
  const ApiException(this.message, {this.statusCode, this.code});
  final String message;
  final int? statusCode;
  final String? code;
  bool get isUnauthorized => statusCode == 401;
  bool get isForbidden => statusCode == 403;
  @override
  String toString() => 'ApiException($statusCode $code): $message';
}

/// Kho session cookie của Gateway BFF. Bản thật phải lưu ở secure storage
/// (Keychain/Keystore) — contract trao đổi session xem docs/API_CONTRACTS_NEEDED.md.
/// Không lưu access/refresh token trong app: BFF giữ token phía server.
abstract interface class SessionCookieStore {
  Future<Map<String, String>> readCookies();
  Future<void> saveCookies(Map<String, String> cookies);
  Future<void> clear();
}

class InMemorySessionCookieStore implements SessionCookieStore {
  final _cookies = <String, String>{};
  @override
  Future<Map<String, String>> readCookies() async => Map.of(_cookies);
  @override
  Future<void> saveCookies(Map<String, String> cookies) async {
    // Giá trị rỗng = server xoá cookie (logout/hết hạn): phải gỡ khỏi kho,
    // không giữ lại để gửi tiếp ở request sau.
    for (final e in cookies.entries) {
      if (e.value.isEmpty) {
        _cookies.remove(e.key);
      } else {
        _cookies[e.key] = e.value;
      }
    }
  }

  @override
  Future<void> clear() async => _cookies.clear();
}

/// Centralized API client duy nhất của app.
/// - Mọi feature gọi qua đây, không tự tạo http client/URL rời rạc.
/// - Gắn session cookie BFF + header CSRF `X-XSRF-TOKEN` (cookie XSRF-TOKEN
///   do Gateway phát, HeaderOnlyCsrfTokenRequestHandler) cho request ghi.
/// - Chuẩn hoá lỗi, timeout; 401 -> callback để app đưa về đăng nhập.
/// Chưa gắn endpoint nghiệp vụ nào: chờ contract chính thức.
class ApiClient {
  ApiClient({
    required this.config,
    required this.cookieStore,
    http.Client? httpClient,
    this.timeout = const Duration(seconds: 30),
    this.onUnauthorized,
  }) : _http = httpClient ?? http.Client();

  final AppConfig config;
  final SessionCookieStore cookieStore;
  final Duration timeout;
  final void Function()? onUnauthorized;
  final http.Client _http;
  Map<String,String> _contextHeaders = const {};
  void setContextHeaders(Map<String,String> h)=>_contextHeaders=Map.of(h);
  void clearContextHeaders()=>_contextHeaders=const {};

  Uri _uri(String path, [Map<String, String>? query]) {
    if (!config.isGatewayConfigured) {
      throw const ApiException(
        'Chưa cấu hình Gateway URL (POSADVANCE_GATEWAY_URL).',
        code: 'GATEWAY_NOT_CONFIGURED',
      );
    }
    return Uri.parse(config.gatewayBaseUrl)
        .resolve(path)
        .replace(queryParameters: query);
  }

  Future<Map<String, String>> _headers({required bool mutating}) async {
    final cookies = await cookieStore.readCookies();
    final headers = <String, String>{
      'Accept': 'application/json',
      'Content-Type': 'application/json',
    };
    if (cookies.isNotEmpty) {
      headers['Cookie'] = cookies.entries
          .map((e) => '${e.key}=${e.value}')
          .join('; ');
    }
    headers.addAll(_contextHeaders);
    final xsrf = cookies['XSRF-TOKEN'];
    if (mutating && xsrf != null) headers['X-XSRF-TOKEN'] = xsrf;
    return headers;
  }

  Future<void> _captureCookies(http.Response res) async {
    final raw = res.headers['set-cookie'];
    if (raw == null) return;
    final parsed = parseSetCookieHeader(raw);
    if (parsed.isNotEmpty) await cookieStore.saveCookies(parsed);
  }

  /// Tách Set-Cookie gộp: dấu phẩy trong Expires=Wed, 21 Oct... không phải
  /// ranh giới cookie; chỉ tách khi sau dấu phẩy là `tên=` và đoạn trước đã
  /// chứa thuộc tính (có ';'). Giá trị Base64 có '=' padding được giữ nguyên
  /// vì chỉ cắt ở '=' đầu tiên.
  static Map<String, String> parseSetCookieHeader(String raw) {
    final parsed = <String, String>{};
    for (final part in raw.split(RegExp(r',(?=\s*[A-Za-z0-9!#$%&\x27*+\-.^_`|~]+=[^;]*;)'))) {
      final segments = part.split(';');
      final pair = segments.first.trim();
      final i = pair.indexOf('=');
      if (i <= 0) continue;
      final attrs = segments.skip(1).map((a) => a.trim().toLowerCase());
      final expired = attrs.any(
        (a) => a == 'max-age=0' || a.startsWith('max-age=-') || a.contains('1970'),
      );
      parsed[pair.substring(0, i).trim()] =
          expired ? '' : pair.substring(i + 1).trim();
    }
    return parsed;
  }

  Future<dynamic> _send(Future<http.Response> Function() run) async {
    http.Response res;
    try {
      res = await run().timeout(timeout);
    } on TimeoutException {
      throw const ApiException('Kết nối quá thời gian chờ.', code: 'TIMEOUT');
    } on http.ClientException {
      throw const ApiException('Không kết nối được máy chủ.', code: 'NETWORK');
    }
    await _captureCookies(res);
    if (res.statusCode == 401) {
      // Session isolation: phiên hết hạn/thu hồi thì bỏ cookie + context
      // ngay, không để request sau mang tenant của phiên cũ.
      clearContextHeaders();
      await cookieStore.clear();
      onUnauthorized?.call();
      throw ApiException(
        'Phiên đăng nhập đã hết hạn.',
        statusCode: res.statusCode,
        code: 'UNAUTHORIZED',
      );
    }
    if (res.statusCode == 403) {
      // 403 = đã đăng nhập nhưng thiếu quyền cho thao tác này; không được
      // coi là hết phiên và đá người dùng về màn hình đăng nhập.
      throw ApiException(
        'Tài khoản không có quyền thực hiện thao tác này.',
        statusCode: res.statusCode,
        code: 'FORBIDDEN',
      );
    }
    if (res.statusCode < 200 || res.statusCode >= 300) {
      throw ApiException(_errorMessage(res), statusCode: res.statusCode);
    }
    if (res.body.isEmpty) return null;
    try {
      return jsonDecode(utf8.decode(res.bodyBytes));
    } on FormatException {
      throw const ApiException(
        'Dữ liệu máy chủ trả về không hợp lệ.',
        code: 'INVALID_RESPONSE',
      );
    }
  }

  String _errorMessage(http.Response res) {
    try {
      final body = jsonDecode(utf8.decode(res.bodyBytes));
      if (body is Map && body['message'] is String) {
        return body['message'] as String;
      }
    } catch (_) {
      /* giữ thông điệp mặc định */
    }
    return 'Yêu cầu thất bại (${res.statusCode}).';
  }

  Future<dynamic> get(String path, {Map<String, String>? query}) async => _send(
    () async =>
        _http.get(_uri(path, query), headers: await _headers(mutating: false)),
  );

  /// Mutation cần X-XSRF-TOKEN; nếu cookie chưa được phát (vừa exchange),
  /// gọi GET /api/v1/me để Gateway phát XSRF-TOKEN rồi mới gửi mutation.
  Future<void> _ensureCsrf(String path) async {
    if (path == '/api/v1/auth/mobile/exchange') return;
    final cookies = await cookieStore.readCookies();
    if (cookies['XSRF-TOKEN'] == null && cookies.isNotEmpty) {
      await get('/api/v1/me');
    }
  }

  Future<dynamic> post(String path, {Object? body}) async {
    await _ensureCsrf(path);
    return _send(
    () async => _http.post(
      _uri(path),
      headers: await _headers(mutating: true),
      body: body == null ? null : jsonEncode(body),
    ));
  }

  Future<dynamic> put(String path, {Object? body}) async => _send(
    () async => _http.put(
      _uri(path),
      headers: await _headers(mutating: true),
      body: body == null ? null : jsonEncode(body),
    ),
  );

  Future<dynamic> patch(String path, {Object? body}) async => _send(
    () async => _http.patch(
      _uri(path),
      headers: await _headers(mutating: true),
      body: body == null ? null : jsonEncode(body),
    ),
  );

  Future<dynamic> delete(String path) async {
    await _ensureCsrf(path);
    return _send(
      () async =>
          _http.delete(_uri(path), headers: await _headers(mutating: true)),
    );
  }

  void close() => _http.close();
}
