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

  factory MobileMe.fromJson(Map<String, dynamic> j) {
    final features = j['allowedFeatureIds'];
    final headers = j['contextHeaders'];
    // Response thiếu field = lỗi contract, không hiển thị app rỗng lặng lẽ.
    if (features is! List || features.any((e) => e is! String) ||
        headers is! Map || headers.values.any((v) => v is! String)) {
      throw const ApiException('Phản hồi /me không đúng contract.',
          code: 'INVALID_RESPONSE');
    }
    return MobileMe(
      allowedFeatureIds: features.cast<String>().toSet(),
      contextHeaders: headers.map((k, v) => MapEntry('$k', v as String)),
      merchantId: j['merchantId']?.toString(),
      storeId: j['storeId']?.toString(),
      membershipId: j['membershipId']?.toString(),
      owner: j['owner'] == true,
    );
  }
}

class DebtBalance {
  const DebtBalance({required this.customerId, required this.balance,
      this.entryCount, this.legacyUnallocatedAmount});
  final String customerId;
  final num balance;
  final int? entryCount;
  /// Khoản thu lịch sử chưa phân bổ (mod4): >0 nghĩa là thu mới bị Backend
  /// chặn tới khi đối soát thủ công — Mobile phải cảnh báo, không ẩn đi.
  final num? legacyUnallocatedAmount;
  bool get hasLegacyUnallocated => (legacyUnallocatedAmount ?? 0) > 0;
  factory DebtBalance.fromJson(Map<String, dynamic> j) {
    final id = j['customerId'] is String ? j['customerId'] as String : null;
    num? parseNum(Object? raw) =>
        raw is num ? raw : num.tryParse('${raw ?? ''}');
    final balance = parseNum(j['balance']);
    // Field optional nhưng nếu Backend đã gửi thì phải parse được;
    // không lặng lẽ coi legacy = 0 / entryCount = 0 khi DTO lệch.
    final legacy = j.containsKey('legacyUnallocatedAmount')
        ? parseNum(j['legacyUnallocatedAmount']) : null;
    final entries = j.containsKey('entryCount')
        ? int.tryParse('${j['entryCount']}') : null;
    if (id == null || id.isEmpty || balance == null ||
        (j.containsKey('legacyUnallocatedAmount') && legacy == null) ||
        (j.containsKey('entryCount') && entries == null)) {
      throw const ApiException('Dữ liệu dư nợ không đúng contract.',
          code: 'INVALID_RESPONSE');
    }
    return DebtBalance(customerId: id, balance: balance,
        entryCount: entries, legacyUnallocatedAmount: legacy);
  }
}

class PostingObligation {
  const PostingObligation(
      {required this.id, required this.status, this.sourceType,
      this.eventKey, this.totalAmount, this.retryCount});
  final String id, status;
  // Contract thật của Backend ObligationSummary (PostingObligationReadService):
  // sourceType/eventKey/totalAmount — không có eventType/amount. Đọc sai tên
  // field khiến tiêu đề luôn rơi về id và số tiền không bao giờ hiện.
  final String? sourceType;
  final String? eventKey;
  final num? totalAmount;
  final int? retryCount;
  factory PostingObligation.fromJson(Map<String, dynamic> j) {
    final id = j['id']?.toString();
    final status = j['status'];
    if (id == null || id.isEmpty || status is! String || status.isEmpty) {
      throw const ApiException('Dữ liệu nghĩa vụ không đúng contract.',
          code: 'INVALID_RESPONSE');
    }
    // totalAmount optional, nhưng Backend đã gửi thì phải parse được;
    // không lặng lẽ ẩn số tiền khi DTO lệch contract.
    final rawAmount = j['totalAmount'];
    final amount = rawAmount is num
        ? rawAmount
        : num.tryParse('${rawAmount ?? ''}');
    if (j.containsKey('totalAmount') && rawAmount != null && amount == null) {
      throw const ApiException('Dữ liệu nghĩa vụ không đúng contract.',
          code: 'INVALID_RESPONSE');
    }
    return PostingObligation(
      id: id,
      status: status,
      sourceType: j['sourceType']?.toString(),
      eventKey: j['eventKey']?.toString(),
      totalAmount: amount,
      retryCount: int.tryParse('${j['retryCount'] ?? ''}'),
    );
  }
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
    final gen = ++_generation;
    _contextHeaders = const {};
    _client.clearContextHeaders();
    final raw = await _client.post('/api/v1/me/working-context', body: {
      'merchantId': merchantId,
      'storeId': storeId,
      'membershipDomain': membershipDomain,
    });
    // Switch chồng nhau: chỉ switch mới nhất được ghi headers/state.
    if (gen != _generation) {
      throw const ApiException('Ngữ cảnh đã thay đổi, bỏ dữ liệu cũ.',
          code: 'STALE_CONTEXT');
    }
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
    // Không suy diễn danh sách rỗng từ response lạ.
    throw const ApiException('Phản hồi danh sách không đúng contract.',
        code: 'INVALID_RESPONSE');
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
    return _list(raw).map((e) {
      if (e is! Map<String, dynamic>) {
        throw const ApiException('Dữ liệu dư nợ không đúng contract.',
            code: 'INVALID_RESPONSE');
      }
      return DebtBalance.fromJson(e);
    }).toList();
  }

  Future<dynamic> debtOpenObligations(String customerId) => _guard(
      _client.get('/api/v1/finance/customer-debt/$customerId/open-obligations'),
      _generation);
  Future<List<PostingObligation>> postingObligations() async {
    final raw = await _guard(
        _client.get('/api/v1/accounting/posting-obligations'), _generation);
    return _list(raw).map((e) {
      if (e is! Map<String, dynamic>) {
        throw const ApiException('Dữ liệu nghĩa vụ không đúng contract.',
            code: 'INVALID_RESPONSE');
      }
      return PostingObligation.fromJson(e);
    }).toList();
  }
  Future<dynamic> taxAggregation(String period) => _guard(
      _client.get('/api/v1/tax/aggregation', query: {'period': period}),
      _generation);
}
