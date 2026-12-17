import 'package:flutter/material.dart';
import '../../data/remote/mobile_api.dart';

/// M8 chỉ đọc dư nợ; thu nợ phân bổ thủ công BCR-02 cần chọn khoản ở bước sau.
class DebtScreen extends StatefulWidget {
  const DebtScreen({super.key, required this.api});
  final MobileApi api;
  @override State<DebtScreen> createState() => _DebtScreenState();
}
class _DebtScreenState extends State<DebtScreen> {
  late final Future<dynamic> _future = widget.api.debtBalances();
  @override Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(title: const Text('Sổ nợ khách hàng')),
    body: FutureBuilder<dynamic>(future: _future, builder: (context, s) {
      if (s.connectionState != ConnectionState.done) return const Center(child: CircularProgressIndicator());
      if (s.hasError) return Center(child: Text('${s.error}'));
      final data = s.data;
      final rows = data is Map && data['data'] is List ? data['data'] as List : (data is List ? data : const []);
      if (rows.isEmpty) return const Center(child: Text('Chưa có khách còn nợ.'));
      return ListView.builder(itemCount: rows.length, itemBuilder: (_, i) {
        final r = rows[i] as Map;
        return ListTile(title: Text('${r['customerName'] ?? r['customerId'] ?? ''}'),
          trailing: Text('${r['balance'] ?? r['outstandingAmount'] ?? ''}'));
      });
    }),
  );
}
