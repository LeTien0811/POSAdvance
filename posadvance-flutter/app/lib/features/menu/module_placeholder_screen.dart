import 'package:flutter/material.dart';

import '../../shared/widgets/pos_widgets.dart';

/// Màn hình chờ cho module đã có trong navigation web nhưng chưa có API
/// contract mobile. Không hiển thị dữ liệu giả như dữ liệu thật.
class ModulePlaceholderScreen extends StatelessWidget {
  const ModulePlaceholderScreen({
    super.key,
    required this.title,
    required this.description,
  });
  final String title, description;
  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(title: Text(title)),
    body: PosEmptyState(
      icon: Icons.construction_outlined,
      title: title,
      message: description,
    ),
  );
}
