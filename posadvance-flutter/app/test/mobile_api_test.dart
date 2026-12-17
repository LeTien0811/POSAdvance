import 'dart:convert';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:posadvance_merchant/core/api/api_client.dart';
import 'package:posadvance_merchant/core/config/app_config.dart';
import 'package:posadvance_merchant/data/remote/mobile_api.dart';

void main() {
  test('MobileApi dùng đúng endpoint đã verify', () async {
    final paths = <String>[];
    final api = MobileApi(ApiClient(
      config: const AppConfig(gatewayBaseUrl: 'https://gateway.example.vn', useMockData: false, authCallbackScheme: 'posadvance'),
      cookieStore: InMemorySessionCookieStore(),
      httpClient: MockClient((req) async { paths.add(req.url.path); return http.Response(jsonEncode({'data': []}), 200); }),
    ));
    await api.ownOrders(); await api.debtBalances(); await api.postingObligations(); await api.taxAggregation('2026-12');
    expect(paths, ['/api/v1/orders/own', '/api/v1/finance/customer-debt/balances', '/api/v1/accounting/posting-obligations', '/api/v1/tax/aggregation']);
  });
}
