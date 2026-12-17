import 'package:flutter/material.dart';
import '../../data/remote/mobile_api.dart';

/// M9 việc cần xử lý: nghĩa vụ ghi sổ chỉ đọc, retry cần quyền riêng ở Web/pha sau.
class TasksScreen extends StatefulWidget {
  const TasksScreen({super.key, required this.api});
  final MobileApi api;
  @override State<TasksScreen> createState() => _TasksScreenState();
}
class _TasksScreenState extends State<TasksScreen> {
  late final Future<dynamic> _future = widget.api.postingObligations();
  @override Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(title: const Text('Việc cần xử lý')),
    body: FutureBuilder<dynamic>(future: _future, builder: (context, s) {
      if (s.connectionState != ConnectionState.done) return const Center(child: CircularProgressIndicator());
      if (s.hasError) return Center(child: Text('${s.error}'));
      final data = s.data;
      final rows = data is Map && data['data'] is List ? data['data'] as List : (data is List ? data : const []);
      if (rows.isEmpty) return const Center(child: Text('Không có nghĩa vụ chờ xử lý.'));
      return ListView.builder(itemCount: rows.length, itemBuilder: (_, i) {
        final r = rows[i] as Map;
        return ListTile(title: Text('${r['eventType'] ?? r['id'] ?? ''}'),
          subtitle: Text('${r['status'] ?? ''}'), trailing: Text('${r['amount'] ?? ''}'));
      });
    }),
  );
}
