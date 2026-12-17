import 'package:flutter/material.dart';

import '../../core/auth/auth_service.dart';
import '../../core/theme/app_tokens.dart';
import '../../domain/models.dart';
import '../../shared/widgets/pos_widgets.dart';
import '../dashboard/dashboard_screen.dart';
import '../inventory/inventory_screen.dart';
import '../menu/module_placeholder_screen.dart';
import '../orders/orders_screen.dart';
import '../pos/pos_screen.dart';
import '../products/products_screen.dart';
import '../../data/remote/mobile_api.dart';
import '../debt/debt_screen.dart';
import '../tasks/tasks_screen.dart';
import 'navigation_catalog.dart';

/// App Shell: bottom navigation cho tác vụ chính + lưới module đầy đủ.
/// Module hiển thị theo allowedFeatureIds từ Backend (mock ở dev).
class AppShell extends StatefulWidget {
  const AppShell({
    super.key,
    required this.repository,
    required this.session,
    required this.onSignOut,
    required this.themeMode,
    required this.onThemeChanged,
    this.mobileApi,
  });
  final MerchantRepository repository;
  final SessionInfo session;
  final VoidCallback onSignOut;
  final ThemeMode themeMode;
  final ValueChanged<ThemeMode> onThemeChanged;
  final MobileApi? mobileApi;
  @override
  State<AppShell> createState() => _AppShellState();
}

class _AppShellState extends State<AppShell> {
  int _index = 0;

  static const _tabs = [
    ('dashboard', 'Tổng quan', Icons.dashboard_outlined),
    ('pos', 'POS', Icons.point_of_sale),
    ('orders', 'Đơn hàng', Icons.receipt_long_outlined),
    ('inventory', 'Kho', Icons.warehouse_outlined),
    ('menu', 'Thêm', Icons.grid_view_outlined),
  ];

  Widget _body(String id) => switch (id) {
    'dashboard' => DashboardScreen(
      repository: widget.repository,
      workspaceName: widget.session.workspaceName,
    ),
    'pos' => PosScreen(repository: widget.repository),
    'orders' => OrdersScreen(repository: widget.repository),
    'inventory' => InventoryScreen(repository: widget.repository),
    _ => _MenuGrid(session: widget.session, repository: widget.repository, mobileApi: widget.mobileApi),
  };

  @override
  Widget build(BuildContext context) {
    final allowed = normalizeFeatureIds(widget.session.allowedFeatureIds);
    final tabs = _tabs
        .where((t) => t.$1 == 'menu' || allowed.contains(t.$1))
        .toList();
    final index = _index.clamp(0, tabs.length - 1);
    return Scaffold(
      appBar: AppBar(
        title: const Text('POSAdvance Merchant'),
        actions: [
          IconButton(
            tooltip: 'Chuyển giao diện sáng/tối',
            icon: Icon(
              widget.themeMode == ThemeMode.dark
                  ? Icons.light_mode_outlined
                  : Icons.dark_mode_outlined,
            ),
            onPressed: () => widget.onThemeChanged(
              widget.themeMode == ThemeMode.dark
                  ? ThemeMode.light
                  : ThemeMode.dark,
            ),
          ),
          PopupMenuButton<String>(
            tooltip: widget.session.displayName,
            itemBuilder: (_) => [
              PopupMenuItem(
                enabled: false,
                child: Text(widget.session.displayName),
              ),
              const PopupMenuItem(value: 'signout', child: Text('Đăng xuất')),
            ],
            onSelected: (v) {
              if (v == 'signout') widget.onSignOut();
            },
          ),
        ],
      ),
      body: _body(tabs[index].$1),
      bottomNavigationBar: tabs.length < 2
          ? null
          : NavigationBar(
              selectedIndex: index,
              onDestinationSelected: (i) => setState(() => _index = i),
              destinations: [
                for (final t in tabs)
                  NavigationDestination(icon: Icon(t.$3), label: t.$2),
              ],
            ),
    );
  }
}

class _MenuGrid extends StatelessWidget {
  const _MenuGrid({required this.session, required this.repository, this.mobileApi});
  final SessionInfo session;
  final MerchantRepository repository;
  final MobileApi? mobileApi;

  @override
  Widget build(BuildContext context) {
    final modules = visibleModules(session.allowedFeatureIds);
    if (modules.isEmpty) {
      return const PosEmptyState(
        icon: Icons.lock_outline,
        title: 'Chưa có chức năng được cấp quyền',
        message: 'Danh sách chức năng do Backend cấp theo View/Action của tài khoản.',
      );
    }
    return GridView.builder(
      padding: const EdgeInsets.all(AppSpacing.lg),
      gridDelegate: SliverGridDelegateWithFixedCrossAxisCount(
        crossAxisCount: MediaQuery.sizeOf(context).width >= 700 ? 4 : 3,
        mainAxisSpacing: AppSpacing.md,
        crossAxisSpacing: AppSpacing.md,
        childAspectRatio: 0.95,
      ),
      itemCount: modules.length,
      itemBuilder: (context, i) {
        final m = modules[i];
        return InkWell(
          borderRadius: BorderRadius.circular(AppRadius.card),
          onTap: () => Navigator.of(context).push(
            MaterialPageRoute(
              builder: (_) => switch (m.id) {
                'customer-debt' when mobileApi != null => DebtScreen(api: mobileApi!),
                'work-queue' when mobileApi != null => TasksScreen(api: mobileApi!),
                'products' => Scaffold(
                  appBar: AppBar(title: Text(m.label)),
                  body: ProductsScreen(repository: repository),
                ),
                'dashboard' ||
                'pos' ||
                'orders' ||
                'inventory' => ModulePlaceholderScreen(
                  title: m.label,
                  description: 'Module này nằm ở thanh điều hướng chính.',
                ),
                _ => ModulePlaceholderScreen(
                  title: m.label,
                  description:
                      '${m.description}. Màn hình sẽ tích hợp khi có API contract chính thức.',
                ),
              },
            ),
          ),
          child: PosCard(
            child: Column(
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                Icon(m.icon, size: 28, color: context.palette.brand),
                const SizedBox(height: AppSpacing.sm),
                Text(
                  m.label,
                  textAlign: TextAlign.center,
                  style: Theme.of(context).textTheme.bodyMedium,
                ),
              ],
            ),
          ),
        );
      },
    );
  }
}
