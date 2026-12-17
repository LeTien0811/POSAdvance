import '../../core/api/api_client.dart';

/// API đã verify trên candidate, tái dùng chung Backend/Authorization.
/// Không suy diễn endpoint: auth/context/dashboard vẫn CONTRACT_MISSING ở app.
class MobileApi {
  const MobileApi(this._client);
  final ApiClient _client;

  Future<dynamic> ownOrders() => _client.get('/api/v1/orders/own');
  Future<dynamic> ownOrder(String id) => _client.get('/api/v1/orders/$id/own');
  Future<dynamic> priceLookup() => _client.get('/api/v1/pricing-management/prices');
  Future<dynamic> customerLookup(String name, String phone) =>
      _client.post('/api/v1/customers/lookup', body: {'name': name, 'phone': phone});
  Future<dynamic> debtBalances() => _client.get('/api/v1/finance/customer-debt/balances');
  Future<dynamic> debtOpenObligations(String customerId) =>
      _client.get('/api/v1/finance/customer-debt/$customerId/open-obligations');
  Future<dynamic> postingObligations() => _client.get('/api/v1/accounting/posting-obligations');
  Future<dynamic> taxAggregation(String period) =>
      _client.get('/api/v1/tax/aggregation', query: {'period': period});
}
