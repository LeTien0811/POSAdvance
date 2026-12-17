import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:posadvance_merchant/data/remote/mobile_api.dart';
import 'package:posadvance_merchant/features/debt/debt_screen.dart';

class _ReloadDebtApi implements MobileApi {
  int calls = 0;

  @override
  Future<List<DebtBalance>> debtBalances() async {
    calls++;
    return [DebtBalance(customerId: 'customer-$calls', balance: calls * 100)];
  }

  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}

void main() {
  testWidgets('DebtScreen reload replaces future synchronously', (tester) async {
    final api = _ReloadDebtApi();
    await tester.pumpWidget(MaterialApp(home: DebtScreen(api: api)));
    await tester.pumpAndSettle();
    expect(find.text('customer-1'), findsOneWidget);
    expect(api.calls, 1);
    await tester.tap(find.byTooltip('Tải lại'));
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);
    expect(api.calls, 2);
    expect(find.text('customer-1'), findsNothing);
    expect(find.text('customer-2'), findsOneWidget);
  });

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
