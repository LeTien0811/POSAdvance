import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:posadvance_merchant/core/auth/auth_service.dart';
import 'package:posadvance_merchant/core/theme/app_theme.dart';
import 'package:posadvance_merchant/data/mock/mock_repository.dart';
import 'package:posadvance_merchant/features/auth/login_screen.dart';
import 'package:posadvance_merchant/features/dashboard/dashboard_screen.dart';
import 'package:posadvance_merchant/features/shell/app_shell.dart';
import 'package:posadvance_merchant/shared/widgets/pos_widgets.dart';

Widget wrap(Widget child, {ThemeData? theme}) => MaterialApp(
  theme: theme ?? AppTheme.light(),
  home: Scaffold(body: child),
);

void main() {
  testWidgets('LoginScreen: nút đăng nhập, không có ô mật khẩu', (
    tester,
  ) async {
    var tapped = false;
    await tester.pumpWidget(
      MaterialApp(
        theme: AppTheme.light(),
        home: LoginScreen(onSignIn: () => tapped = true, isMock: true),
      ),
    );
    expect(find.text('POSAdvance'), findsOneWidget);
    expect(find.byType(TextField), findsNothing);
    await tester.tap(find.text('Vào bản demo (mock)'));
    expect(tapped, isTrue);
  });

  testWidgets('Dashboard hiển thị KPI từ repository', (tester) async {
    await tester.pumpWidget(
      wrap(
        DashboardScreen(
          repository: MockMerchantRepository(),
          workspaceName: 'Cửa hàng demo',
        ),
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('Doanh thu hôm nay'), findsOneWidget);
    expect(
      find.byWidgetPredicate((w) => w is PosValueText && w.value == '12.840.000 ₫'),
      findsOneWidget,
    );
  });

  testWidgets('AppShell: bottom navigation đủ 5 mục khi được cấp quyền', (
    tester,
  ) async {
    await tester.pumpWidget(
      MaterialApp(
        theme: AppTheme.light(),
        home: AppShell(
          repository: MockMerchantRepository(),
          session: const SessionInfo(
            displayName: 'Demo',
            allowedFeatureIds: mockAllowedFeatureIds,
          ),
          onSignOut: () {},
          themeMode: ThemeMode.light,
          onThemeChanged: (_) {},
        ),
      ),
    );
    await tester.pumpAndSettle();
    for (final label in ['Tổng quan', 'POS', 'Đơn hàng', 'Kho', 'Thêm']) {
      expect(find.text(label), findsWidgets);
    }
  });

  testWidgets('AppShell: không quyền thì không hiện tab nghiệp vụ', (
    tester,
  ) async {
    await tester.pumpWidget(
      MaterialApp(
        theme: AppTheme.light(),
        home: AppShell(
          repository: MockMerchantRepository(),
          session: const SessionInfo(displayName: 'Demo'),
          onSignOut: () {},
          themeMode: ThemeMode.light,
          onThemeChanged: (_) {},
        ),
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('POS'), findsNothing);
    expect(find.text('Chưa có chức năng được cấp quyền'), findsOneWidget);
  });

  testWidgets('PosButton disabled khi onPressed null', (tester) async {
    await tester.pumpWidget(wrap(const PosButton(label: 'Thanh toán')));
    final button = tester.widget<FilledButton>(find.byType(FilledButton));
    expect(button.onPressed, isNull);
  });
}
