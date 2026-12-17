import '../../core/api/api_client.dart';

/// DTO /api/v1/me (MobileSessionController) — chuẩn hoá, không dynamic rải rác.
class MobileMe {
  const MobileMe({
    required this.allowedFeatureIds,
    required this.contextHeaders,
    this.merchantId,
    this.storeId,
    this.membershipId,
    this.owner = false,
  });
  final Set<String> allowedFeatureIds;
  final Map<String, String> contextHeaders;
  final String? merchantId, storeId, membershipId;
  final bool owner;

  factory MobileMe.fromJson(Map<String, dynamic> j) => MobileMe(
        allowedFeatureIds: ((j['allowedFeatureIds'] as List?) ?? const [])
            .map((e) => e.toString())
            .toSet(),
        contextHeaders: ((j['contextHeaders'] as Map?) ?? const {})
            .map((k, v) => MapEntry(k.toString(), v.toString())),
        merchantId: j['merchantId']?.toString(),
        storeId: j['storeId']?.toString(),
        membershipId: j['membershipId']?.toString(),
        owner: j['owner'] == true,
      );
}

class DebtBalance {
  const DebtBalance({required this.customerId, required this.balance});
  final String customerId;
  final num balance;
  factory DebtBalance.fromJson(Map<String, dynamic> j) => DebtBalance(
        customerId: (j['customerId'] ?? '').toString(),
        balance: (j['balance'] as num?) ?? num.tryParse('${j['balance']}') ?? 0,
      );
}

/// API đã verify trên candidate, tái dùng chung Backend/Authorization.
/// Context switch tăng generation: response của context cũ bị loại (stale),
/// caller clear state rồi nạp lại /me trước khi gọi nghiệp vụ.
class MobileApi {
  MobileApi(this._client);
  final ApiClient _client;
  int _generation = 0;
  Map<String, String> _contextHeaders = const {};
  Map<String, String> get contextHeaders => _contextHeaders;

  Future<T> _guard<T>(Future<T> future, int gen) async {
    final result = await future;
    if (gen != _generation) {
      throw const ApiException('Ngữ cảnh đã thay đổi, bỏ dữ liệu cũ.',
          code: 'STALE_CONTEXT');
    }
    return result;
  }

  Future<MobileMe> me({String? storeId}) async {
    final gen = _generation;
    final raw = await _guard(
        _client.get('/api/v1/me',
            query: storeId == null ? null : {'storeId': storeId}),
        gen);
    final me = MobileMe.fromJson(_unwrap(raw));
    _contextHeaders = me.contextHeaders;
    _client.setContextHeaders(me.contextHeaders);
    return me;
  }

  /// Đổi WorkingContext: Backend xác nhận, app clear headers cũ ngay khi bắt
  /// đầu để request xen kẽ không mang tenant cũ.
  Future<MobileMe> switchWorkingContext(
      {String? merchantId, String? storeId, String? membershipDomain}) async {
    _generation++;
    _contextHeaders = const {};
    _client.clearContextHeaders();
    final raw = await _client.post('/api/v1/me/working-context', body: {
      'merchantId': merchantId,
      'storeId': storeId,
      'membershipDomain': membershipDomain,
    });
    final me = MobileMe.fromJson(_unwrap(raw));
    _contextHeaders = me.contextHeaders;
    _client.setContextHeaders(me.contextHeaders);
    return me;
  }

  Map<String, dynamic> _unwrap(dynamic raw) {
    if (raw is Map<String, dynamic>) {
      final data = raw['data'];
      if (data is Map<String, dynamic>) return data;
      return raw;
    }
    throw const ApiException('Phản hồi không đúng định dạng.',
        code: 'BAD_RESPONSE');
  }

  List<dynamic> _list(dynamic raw) {
    final unwrapped = raw is Map ? (raw['data'] ?? raw['content'] ?? raw) : raw;
    if (unwrapped is List) return unwrapped;
    if (unwrapped is Map && unwrapped['content'] is List) {
      return unwrapped['content'] as List;
    }
    return const [];
  }

  Future<dynamic> ownOrders() =>
      _guard(_client.get('/api/v1/orders/own'), _generation);
  Future<dynamic> ownOrder(String id) =>
      _guard(_client.get('/api/v1/orders/$id/own'), _generation);
  Future<dynamic> priceLookup() =>
      _guard(_client.get('/api/v1/pricing-management/prices'), _generation);
  Future<dynamic> customerLookup(String name, String phone) => _guard(
      _client.post('/api/v1/customers/lookup',
          body: {'name': name, 'phone': phone}),
      _generation);
  Future<List<DebtBalance>> debtBalances() async {
    final raw = await _guard(
        _client.get('/api/v1/finance/customer-debt/balances'), _generation);
    return _list(raw)
        .whereType<Map<String, dynamic>>()
        .map(DebtBalance.fromJson)
        .toList();
  }

  Future<dynamic> debtOpenObligations(String customerId) => _guard(
      _client.get('/api/v1/finance/customer-debt/$customerId/open-obligations'),
      _generation);
  Future<dynamic> postingObligations() => _guard(
      _client.get('/api/v1/accounting/posting-obligations'), _generation);
  Future<dynamic> taxAggregation(String period) => _guard(
      _client.get('/api/v1/tax/aggregation', query: {'period': period}),
      _generation);
}
