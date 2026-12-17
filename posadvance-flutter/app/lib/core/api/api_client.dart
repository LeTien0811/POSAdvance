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
  int _epoch = 0;
  final _invalidations = StreamController<void>.broadcast(sync: true);
  Stream<void> get invalidations => _invalidations.stream;
  Future<void> _cookieTail = Future<void>.value();

  Future<void> _cookieOperation(Future<void> Function() action) {
    final next = _cookieTail.then((_) => action());
    _cookieTail = next.then<void>((_) {}, onError: (Object e, StackTrace s) {});
    return next;
  }

  void _checkEpoch(int epoch) {
    if (epoch != _epoch) {
      throw const ApiException('Phiên hoặc ngữ cảnh đã thay đổi.', code: 'STALE_CONTEXT');
    }
  }

  Future<void> invalidateSession() {
    clearContextHeaders();
    return _cookieOperation(cookieStore.clear);
  }
  Map<String,String> _contextHeaders = const {};
  void setContextHeaders(Map<String, String> h) {
    if (h.length == _contextHeaders.length && h.entries.every((e) => _contextHeaders[e.key] == e.value)) return;
    _epoch++;
    _contextHeaders = Map.of(h);
  }
  void clearContextHeaders() {
    _epoch++;
    _contextHeaders = const {};
  }

  Uri _uri(String path, [Map<String, String>? query]) {
    if (!config.isGatewayConfigured) {
      throw const ApiException(
        'Chưa cấu hình Gateway URL (POSADVANCE_GATEWAY_URL).',
        code: 'GATEWAY_NOT_CONFIGURED',
      );
    }
    final base = Uri.parse(config.gatewayBaseUrl);
    final target = base.resolve(path).replace(queryParameters: query);
    if (!{'http', 'https'}.contains(base.scheme) || base.host.isEmpty ||
        target.origin != base.origin || target.userInfo.isNotEmpty) {
      throw const ApiException('Gateway URL không hợp lệ.', code: 'INVALID_GATEWAY_URL');
    }
    return target;
  }

  Future<Map<String, String>> _headers({required bool mutating, required int epoch}) async {
    await _cookieTail;
    _checkEpoch(epoch);
    final cookies = await cookieStore.readCookies();
    _checkEpoch(epoch);
    final headers = <String, String>{
      'Accept': 'application/json',
      'Content-Type': 'application/json',
    };
    if (cookies.isNotEmpty) {
      headers['Cookie'] = cookies.entries
          .map((e) => '${e.key}=${e.value}')
          .join('; ');
    }
    const allowed = {'X-Merchant-Id', 'X-Store-Id', 'X-Membership-Domain', 'X-Membership-Id'};
    headers.addEntries(_contextHeaders.entries.where((e) => allowed.contains(e.key)));
    final xsrf = cookies['XSRF-TOKEN'];
    if (mutating && xsrf != null) headers['X-XSRF-TOKEN'] = xsrf;
    return headers;
  }

  Future<void> _captureCookies(http.Response res, int epoch) async {
    final raw = res.headers['set-cookie'];
    if (raw == null) return;
    final parsed = parseSetCookieHeader(raw);
    parsed.removeWhere((key, _) => key != 'SESSION' && key != 'XSRF-TOKEN');
    if (parsed.isNotEmpty) {
      await _cookieOperation(() async {
        _checkEpoch(epoch);
        await cookieStore.saveCookies(parsed);
      });
    }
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

  Future<dynamic> _send(int epoch, Future<http.Response> Function() run) async {
    _checkEpoch(epoch);
    http.Response res;
    try {
      res = await run().timeout(timeout);
    } on TimeoutException {
      throw const ApiException('Kết nối quá thời gian chờ.', code: 'TIMEOUT');
    } on http.ClientException {
      throw const ApiException('Không kết nối được máy chủ.', code: 'NETWORK');
    }
    _checkEpoch(epoch);
    if (res.statusCode == 401) {
      // Session isolation: phiên hết hạn/thu hồi thì bỏ cookie + context
      // ngay, không để request sau mang tenant của phiên cũ.
      final clearing = invalidateSession();
      _invalidations.add(null);
      onUnauthorized?.call();
      await clearing;
      throw ApiException(
        'Phiên đăng nhập đã hết hạn.',
        statusCode: res.statusCode,
        code: 'UNAUTHORIZED',
      );
    }
    await _captureCookies(res, epoch);
    _checkEpoch(epoch);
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

  Future<dynamic> get(String path, {Map<String, String>? query}) {
    final epoch = _epoch;
    return _send(epoch, () async {
      final headers = await _headers(mutating: false, epoch: epoch);
      _checkEpoch(epoch);
      return _http.get(_uri(path, query), headers: headers);
    });
  }

  Future<void> _ensureCsrf(String path, int epoch) async {
    if (path == '/api/v1/auth/mobile/exchange') return;
    await _cookieTail;
    _checkEpoch(epoch);
    final cookies = await cookieStore.readCookies();
    _checkEpoch(epoch);
    if (cookies['XSRF-TOKEN'] == null && cookies.isNotEmpty) {
      await get('/api/v1/me');
      _checkEpoch(epoch);
    }
  }

  Future<dynamic> _mutate(String method, String path, Object? body) async {
    final epoch = _epoch;
    await _ensureCsrf(path, epoch);
    _checkEpoch(epoch);
    return _send(epoch, () async {
      final headers = await _headers(mutating: true, epoch: epoch);
      _checkEpoch(epoch);
      final request = http.Request(method, _uri(path))
        ..followRedirects = false
        ..headers.addAll(headers);
      if (body != null) request.body = jsonEncode(body);
      return http.Response.fromStream(await _http.send(request));
    });
  }

  Future<dynamic> post(String path, {Object? body}) => _mutate('POST', path, body);
  Future<dynamic> put(String path, {Object? body}) => _mutate('PUT', path, body);
  Future<dynamic> patch(String path, {Object? body}) => _mutate('PATCH', path, body);
  Future<dynamic> delete(String path) => _mutate('DELETE', path, null);

  void close() {
    clearContextHeaders();
    _http.close();
    _invalidations.close();
  }
}
