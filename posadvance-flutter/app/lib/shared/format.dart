/// Định dạng tiền VND: 12840000 -> "12.840.000 ₫". Tiền luôn số nguyên VND.
String formatVnd(int amount) {
  final sign = amount < 0 ? '-' : '';
  final digits = amount.abs().toString();
  final buf = StringBuffer(sign);
  for (var i = 0; i < digits.length; i++) {
    if (i > 0 && (digits.length - i) % 3 == 0) buf.write('.');
    buf.write(digits[i]);
  }
  buf.write(' ₫');
  return buf.toString();
}
