import 'package:flutter_test/flutter_test.dart';
import 'package:posadvance_merchant/data/remote/mobile_api.dart';

void main() {
  test('legacyUnallocatedAmount được giữ, không bị nuốt thành 0', () {
    final b = DebtBalance.fromJson({
      'customerId': 'c1', 'balance': 100, 'entryCount': 3,
      'legacyUnallocatedAmount': 40,
    });
    expect(b.hasLegacyUnallocated, isTrue);
    expect(b.legacyUnallocatedAmount, 40);
  });
  test('legacy lệch contract ném lỗi thay vì hiện 0', () {
    expect(
        () => DebtBalance.fromJson({
              'customerId': 'c1', 'balance': 100,
              'legacyUnallocatedAmount': 'abc',
            }),
        throwsA(anything));
  });
}
