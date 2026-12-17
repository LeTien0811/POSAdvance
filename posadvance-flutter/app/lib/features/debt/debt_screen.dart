import 'package:flutter/material.dart';
import '../../data/remote/mobile_api.dart';

/// M8 chỉ đọc dư nợ (DTO DebtBalance); thu nợ BCR-02 ở bước sau.
class DebtScreen extends StatefulWidget {
  const DebtScreen({super.key, required this.api});
  final MobileApi api;
  @override
  State<DebtScreen> createState() => _DebtScreenState();
}

class _DebtScreenState extends State<DebtScreen> {
  late final Future<List<DebtBalance>> _future = widget.api.debtBalances();
  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: const Text('Sổ nợ khách hàng')),
        body: FutureBuilder<List<DebtBalance>>(
          future: _future,
          builder: (context, s) {
            if (s.connectionState != ConnectionState.done) {
              return const Center(child: CircularProgressIndicator());
            }
            if (s.hasError) return Center(child: Text('${s.error}'));
            final rows = s.data ?? const <DebtBalance>[];
            if (rows.isEmpty) {
              return const Center(child: Text('Chưa có khách còn nợ.'));
            }
            return ListView.builder(
              itemCount: rows.length,
              itemBuilder: (_, i) => ListTile(
                title: Text(rows[i].customerId),
                trailing: Text('${rows[i].balance}'),
              ),
            );
          },
        ),
      );
}
