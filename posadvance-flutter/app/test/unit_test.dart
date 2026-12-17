import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:posadvance_merchant/core/api/api_client.dart';
import 'package:posadvance_merchant/core/auth/auth_service.dart';
import 'package:posadvance_merchant/core/config/app_config.dart';
import 'package:posadvance_merchant/data/mock/mock_repository.dart';
import 'package:posadvance_merchant/features/shell/navigation_catalog.dart';
import 'package:posadvance_merchant/shared/format.dart';

void main() {
  group('formatVnd', () {
    test('định dạng nghìn và số âm', () {
      expect(formatVnd(12840000), '12.840.000 ₫');
      expect(formatVnd(0), '0 ₫');
      expect(formatVnd(-56000), '-56.000 ₫');
    });
  });

  group('parseAuthCallback', () {
    test('callback hợp lệ trả one-time code', () {
      final r = parseAuthCallback(
        Uri.parse('posadvance://auth/callback?code=abc&state=s1'),
        expectedState: 's1',
      );
      expect(r.isSuccess, isTrue);
      expect(r.oneTimeCode, 'abc');
    });
    test('state sai bị từ chối', () {
      final r = parseAuthCallback(
        Uri.parse('posadvance://auth/callback?code=abc&state=evil'),
        expectedState: 's1',
      );
      expect(r.isSuccess, isFalse);
    });
    test('scheme lạ bị từ chối dù host/path đúng', () {
      final r = parseAuthCallback(
        Uri.parse('evil://auth/callback?code=abc&state=s1'),
        expectedState: 's1',
      );
      expect(r.isSuccess, isFalse);
    });
    test('thiếu code bị từ chối', () {
      final r = parseAuthCallback(
        Uri.parse('posadvance://auth/callback?state=s1'),
        expectedState: 's1',
      );
      expect(r.isSuccess, isFalse);
    });
  });

  group('navigation theo quyền Backend', () {
    test('không cấp quyền thì không hiện module', () {
      expect(visibleModules(const {}), isEmpty);
    });
    test('chỉ hiện module được cấp', () {
      final v = visibleModules(const {'dashboard', 'orders'});
      expect(v.map((m) => m.id), ['dashboard', 'orders']);
    });
  });

  group('ApiClient', () {
    const config = AppConfig(
      gatewayBaseUrl: 'https://gateway.example.vn',
      useMockData: false,
      authCallbackScheme: 'posadvance',
    );

    test('gắn cookie session + CSRF cho request ghi, bắt Set-Cookie', () async {
      final store = InMemorySessionCookieStore();
      await store.saveCookies({'SESSION': 's1', 'XSRF-TOKEN': 'x1'});
      late http.Request captured;
      final client = ApiClient(
        config: config,
        cookieStore: store,
        httpClient: MockClient((req) async {
          captured = req;
          return http.Response(
            jsonEncode({'ok': true}),
            200,
            headers: {'set-cookie': 'XSRF-TOKEN=x2; Path=/'},
          );
        }),
      );
      final res = await client.post('/api/v1/example', body: {'a': 1});
      expect(res['ok'], isTrue);
      expect(captured.headers['Cookie'], contains('SESSION=s1'));
      expect(captured.headers['X-XSRF-TOKEN'], 'x1');
      expect((await store.readCookies())['XSRF-TOKEN'], 'x2');
    });

    test('401 chuẩn hoá lỗi và gọi onUnauthorized', () async {
      var called = false;
      final client = ApiClient(
        config: config,
        cookieStore: InMemorySessionCookieStore(),
        onUnauthorized: () => called = true,
        httpClient: MockClient((_) async => http.Response('{}', 401)),
      );
      await expectLater(
        client.get('/api/v1/me'),
        throwsA(
          isA<ApiException>().having((e) => e.isUnauthorized, 'unauth', isTrue),
        ),
      );
      expect(called, isTrue);
    });

    test('403 là thiếu quyền, không gọi onUnauthorized', () async {
      var called = false;
      final client = ApiClient(
        config: config,
        cookieStore: InMemorySessionCookieStore(),
        onUnauthorized: () => called = true,
        httpClient: MockClient((_) async => http.Response('{}', 403)),
      );
      await expectLater(
        client.get('/api/v1/me'),
        throwsA(
          isA<ApiException>()
              .having((e) => e.isForbidden, 'forbidden', isTrue)
              .having((e) => e.isUnauthorized, 'unauth', isFalse),
        ),
      );
      expect(called, isFalse);
    });

    test('Set-Cookie xoá phiên (rỗng/Max-Age=0) gỡ khỏi kho', () async {
      final store = InMemorySessionCookieStore();
      await store.saveCookies({'SESSION': 's1', 'XSRF-TOKEN': 'x1'});
      final client = ApiClient(
        config: config,
        cookieStore: store,
        httpClient: MockClient(
          (_) async => http.Response(
            '{}',
            200,
            headers: {
              'set-cookie': 'SESSION=; Path=/; Max-Age=0, XSRF-TOKEN=; Path=/',
            },
          ),
        ),
      );
      await client.post('/api/v1/auth/logout');
      expect(await store.readCookies(), isEmpty);
    });

    test('chưa cấu hình Gateway thì lỗi rõ ràng, không gọi mạng', () async {
      final client = ApiClient(
        config: const AppConfig(
          gatewayBaseUrl: '',
          useMockData: false,
          authCallbackScheme: 'posadvance',
        ),
        cookieStore: InMemorySessionCookieStore(),
        httpClient: MockClient((_) async => http.Response('{}', 200)),
      );
      await expectLater(
        client.get('/x'),
        throwsA(
          isA<ApiException>().having(
            (e) => e.code,
            'code',
            'GATEWAY_NOT_CONFIGURED',
          ),
        ),
      );
    });
  });

  group('MockMerchantRepository (dev/test)', () {
    test('tìm sản phẩm theo SKU', () async {
      final repo = MockMerchantRepository();
      final found = await repo.products(query: 'CF-ARA');
      expect(found, hasLength(1));
    });
    test('available = onHand - reserved', () async {
      final stock = await MockMerchantRepository().stock();
      expect(stock.first.available, 40);
    });
  });
}
