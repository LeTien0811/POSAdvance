/** Numeric JSON contracts: reject loss of precision instead of silently rounding. */
export function parseSafeAmount(text: string): number {
  const units = (s: string): bigint => {
    if (!/^\d{1,15}(?:\.\d{1,4})?$/.test(s)) throw new Error('Nhập số tiền dương, tối đa 4 chữ số thập phân.');
    const [whole, fraction = ''] = s.split('.'); return BigInt(whole) * 10000n + BigInt(fraction.padEnd(4, '0'));
  };
  const exact = units(text.trim()); const value = Number(text);
  if (exact <= 0n || !Number.isFinite(value) || units(String(value)) !== exact) throw new Error('Số tiền không thể biểu diễn chính xác theo hợp đồng API.');
  return value;
}
