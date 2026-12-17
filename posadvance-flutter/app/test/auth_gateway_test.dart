import 'package:flutter_test/flutter_test.dart';
import 'package:posadvance_merchant/core/auth/auth_service.dart';

void main() {
  test('state đủ dài cho Gateway (16-128)', () {
    expect(generateAuthState().length, 64);
  });
  test('callback scheme lạ bị từ chối', () {
    final r = parseAuthCallback(
      Uri.parse('evil://auth/callback?code=x&state=s'),
      expectedState: 's',
    );
    expect(r.isSuccess, isFalse);
  });
}
