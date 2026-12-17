import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:posadvance_merchant/core/api/api_client.dart';
import 'package:posadvance_merchant/core/config/app_config.dart';

const config = AppConfig(
  gatewayBaseUrl: 'https://gateway.example.vn',
  useMockData: false,
  authCallbackScheme: 'posadvance',
);

Matcher stale() => isA<ApiException>().having(
  (e) => e.code, 'code', 'STALE_CONTEXT',
);

void main() {
  test('old response cannot restore cookie after session invalidation', () async {
    final entered = Completer<void>();
    final response = Completer<http.Response>();
    final store = InMemorySessionCookieStore();
    await store.saveCookies({'SESSION': 'old'});
    final client = ApiClient(
      config: config,
      cookieStore: store,
      httpClient: MockClient((_) {
        entered.complete();
        return response.future;
      }),
    );
    addTearDown(client.close);
    final pending = client.get('/api/v1/example');
    final rejected = expectLater(pending, throwsA(stale()));
    await entered.future;
    await client.invalidateSession();
    response.complete(http.Response('{}', 200,
      headers: {'set-cookie': 'SESSION=old; Path=/'}));
    await rejected;
    expect(await store.readCookies(), isEmpty);
  });

  test('late 401 from previous workspace does not invalidate current session', () async {
    final entered = Completer<void>();
    final response = Completer<http.Response>();
    final store = InMemorySessionCookieStore();
    await store.saveCookies({'SESSION': 'current'});
    var unauthorized = 0;
    final client = ApiClient(
      config: config,
      cookieStore: store,
      onUnauthorized: () => unauthorized++,
      httpClient: MockClient((_) {
        entered.complete();
        return response.future;
      }),
    );
    addTearDown(client.close);
    client.setContextHeaders({'X-Merchant-Id': 'm1'});
    final pending = client.get('/api/v1/example');
    final rejected = expectLater(pending, throwsA(stale()));
    await entered.future;
    client.setContextHeaders({'X-Merchant-Id': 'm2'});
    response.complete(http.Response('{}', 401));
    await rejected;
    expect(unauthorized, 0);
    expect((await store.readCookies())['SESSION'], 'current');
  });

  test('mutation does not follow context change during CSRF bootstrap', () async {
    final entered = Completer<void>();
    final response = Completer<http.Response>();
    final methods = <String>[];
    final store = InMemorySessionCookieStore();
    await store.saveCookies({'SESSION': 'session'});
    final client = ApiClient(
      config: config,
      cookieStore: store,
      httpClient: MockClient((request) {
        methods.add(request.method);
        entered.complete();
        return response.future;
      }),
    );
    addTearDown(client.close);
    client.setContextHeaders({'X-Merchant-Id': 'm1'});
    final pending = client.put('/api/v1/example', body: {'value': 1});
    final rejected = expectLater(pending, throwsA(stale()));
    await entered.future;
    client.setContextHeaders({'X-Merchant-Id': 'm2'});
    response.complete(http.Response('{}', 200,
      headers: {'set-cookie': 'XSRF-TOKEN=old; Path=/'}));
    await rejected;
    expect(methods, ['GET']);
    expect((await store.readCookies()).containsKey('XSRF-TOKEN'), isFalse);
  });
}
