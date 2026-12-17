import 'package:flutter/material.dart';
import '../../data/remote/mobile_api.dart';

/// M8 chỉ đọc dư nợ (typed DTO); thu nợ phân bổ thủ công BCR-02 ở Web/pha sau.
/// Legacy chưa phân bổ phải hiện cảnh báo: Backend chặn thu mới tới khi
/// đối soát thủ công, Mobile không được ẩn trạng thái này.
class DebtScreen extends StatefulWidget {
  const DebtScreen({super.key, required this.api});
  final MobileApi api;
  @override
  State<DebtScreen> createState() => _DebtScreenState();
}

class _DebtScreenState extends State<DebtScreen> {
  late Future<List<DebtBalance>> _future = widget.api.debtBalances();

  void _reload() {
    final next = widget.api.debtBalances();
    setState(() {
      _future = next;
    });
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: const Text('Sổ nợ khách hàng'), actions: [
          IconButton(
              tooltip: 'Tải lại',
              icon: const Icon(Icons.refresh),
              onPressed: _reload),
        ]),
        body: FutureBuilder<List<DebtBalance>>(
          future: _future,
          builder: (context, s) {
            if (s.connectionState != ConnectionState.done) {
              return const Center(child: CircularProgressIndicator());
            }
            if (s.hasError) {
              return Center(
                child: Column(mainAxisSize: MainAxisSize.min, children: [
                  Text('${s.error}'),
                  const SizedBox(height: 12),
                  FilledButton(onPressed: _reload, child: const Text('Thử lại')),
                ]),
              );
            }
            final rows = s.data ?? const <DebtBalance>[];
            if (rows.isEmpty) {
              return const Center(child: Text('Chưa có khách còn nợ.'));
            }
            return ListView.builder(
              itemCount: rows.length,
              itemBuilder: (_, i) {
                final r = rows[i];
                return ListTile(
                  title: Text(r.customerId),
                  subtitle: r.hasLegacyUnallocated
                      ? Text('Chưa phân bổ lịch sử: '
                          '${r.legacyUnallocatedAmount} — cần đối soát '
                          'thủ công trước khi thu mới.')
                      : null,
                  trailing: Text('${r.balance}'),
                );
              },
            );
          },
        ),
      );
}
