import 'package:flutter_test/flutter_test.dart';
import 'package:posadvance_merchant/data/remote/mobile_api.dart';
import 'package:posadvance_merchant/features/shell/navigation_catalog.dart';

void main() {
  test('backend view UPPERCASE maps to nav modules', () {
    final ids = visibleModules({'PRODUCTS', 'POS', 'FINANCE'}).map((m) => m.id);
    expect(ids, containsAll(['products', 'pos', 'finance']));
    expect(ids, isNot(contains('customer-debt')));
  });
  test('kebab ids from backend pass through', () {
    expect(visibleModules({'customer-debt', 'work-queue'}).length, 2);
  });
  test('MobileMe DTO parses allowedFeatureIds and headers', () {
    final me = MobileMe.fromJson({
      'allowedFeatureIds': ['pos', 'customer-debt'],
      'contextHeaders': {'X-Merchant-Id': 'm1'},
      'merchantId': 'm1',
      'owner': true,
    });
    expect(me.allowedFeatureIds, {'pos', 'customer-debt'});
    expect(me.contextHeaders['X-Merchant-Id'], 'm1');
    expect(me.owner, isTrue);
  });
}
