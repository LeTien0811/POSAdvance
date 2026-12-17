import 'package:flutter_test/flutter_test.dart';
import 'package:posadvance_merchant/data/remote/mobile_api.dart';

void main() {
  test('PostingObligation đọc đúng contract ObligationSummary của Backend', () {
    final o = PostingObligation.fromJson({
      'id': 'o1',
      'status': 'FAILED',
      'sourceType': 'SALE',
      'eventKey': 'ORDER:123',
      'totalAmount': 150000,
      'retryCount': 2,
    });
    expect(o.sourceType, 'SALE');
    expect(o.eventKey, 'ORDER:123');
    expect(o.totalAmount, 150000);
    expect(o.retryCount, 2);
  });

  test('totalAmount lệch contract ném lỗi thay vì ẩn số tiền', () {
    expect(
        () => PostingObligation.fromJson(
            {'id': 'o1', 'status': 'PENDING', 'totalAmount': 'abc'}),
        throwsA(anything));
  });

  test('thiếu status vẫn bị reject như trước', () {
    expect(() => PostingObligation.fromJson({'id': 'o1'}),
        throwsA(anything));
  });
}
