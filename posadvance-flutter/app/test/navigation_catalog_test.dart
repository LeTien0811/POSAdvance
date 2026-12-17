import 'package:flutter_test/flutter_test.dart';
import 'package:posadvance_merchant/features/shell/navigation_catalog.dart';

void main() {
  test('debt/tasks only visible when backend grants feature ids', () {
    expect(visibleModules({}).map((m) => m.id), isEmpty);
    expect(visibleModules({'customer-debt'}).single.id, 'customer-debt');
    expect(visibleModules({'work-queue'}).single.id, 'work-queue');
    expect(visibleModules({'finance'}).map((m) => m.id), ['finance']);
  });
}
