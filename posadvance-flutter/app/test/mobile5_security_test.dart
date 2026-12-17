import 'package:flutter_test/flutter_test.dart';
import 'package:posadvance_merchant/core/api/api_client.dart';
import 'package:posadvance_merchant/core/auth/pkce.dart';
import 'package:posadvance_merchant/data/remote/mobile_api.dart';

void main() {
  test('PKCE S256 đúng vector RFC 7636', () {
    expect(
      pkceChallenge('dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk'),
      'E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM',
    );
    final pair = generatePkcePair();
    expect(pair.verifier.length, inInclusiveRange(43, 128));
    expect(pair.challenge.length, 43);
    expect(pair.challenge.contains('='), isFalse);
  });

  test('Set-Cookie: Expires có dấu phẩy và Base64 padding không bị cắt', () {
    final cookies = ApiClient.parseSetCookieHeader(
      'SESSION=abc123==; Path=/; HttpOnly; Expires=Wed, 21 Oct 2026 07:28:00 GMT, '
      'XSRF-TOKEN=tok-1; Path=/',
    );
    expect(cookies['SESSION'], 'abc123==');
    expect(cookies['XSRF-TOKEN'], 'tok-1');
    final cleared = ApiClient.parseSetCookieHeader(
      'SESSION=; Path=/; Max-Age=0, XSRF-TOKEN=; Path=/; Max-Age=0',
    );
    expect(cleared['SESSION'], '');
    expect(cleared['XSRF-TOKEN'], '');
  });

  test('DTO lệch contract ném lỗi, không hiển thị rỗng/0', () {
    expect(() => DebtBalance.fromJson({'customerId': 'c1'}),
        throwsA(isA<ApiException>()));
    expect(() => DebtBalance.fromJson({'balance': 10}),
        throwsA(isA<ApiException>()));
    expect(() => MobileMe.fromJson({'allowedFeatureIds': []}),
        throwsA(isA<ApiException>()));
    expect(() => PostingObligation.fromJson({'id': 'o1'}),
        throwsA(isA<ApiException>()));
    expect(DebtBalance.fromJson({'customerId': 'c1', 'balance': '0'}).balance, 0);
  });
}
