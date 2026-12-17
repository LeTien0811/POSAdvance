import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:posadvance_merchant/core/auth/auth_service.dart';
import 'package:posadvance_merchant/core/theme/app_theme.dart';
import 'package:posadvance_merchant/data/mock/mock_repository.dart';
import 'package:posadvance_merchant/features/auth/login_screen.dart';
import 'package:posadvance_merchant/features/products/products_screen.dart';
import 'package:posadvance_merchant/features/shell/app_shell.dart';
import 'package:posadvance_merchant/shared/widgets/pos_widgets.dart';

void main() {
  const cases = [
    (Size(320, 568), 1.0),
    (Size(360, 640), 1.0),
    (Size(393, 740), 1.3),
    (Size(412, 800), 1.5),
    (Size(600, 960), 1.0),
    (Size(800, 1000), 2.0),
    (Size(320, 568), 2.0),
    (Size(640, 360), 1.5),
  ];

  for (final (size, scale) in cases) {
    testWidgets('responsive ${size.width}x${size.height} scale $scale', (tester) async {
      tester.view.devicePixelRatio = 1;
      tester.view.physicalSize = size;
      tester.platformDispatcher.textScaleFactorTestValue = scale;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);
      addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);

      Future<void> verify() async {
        await tester.pumpAndSettle();
        expect(tester.takeException(), isNull);
      }

      Finder verticalScroll() => find.byWidgetPredicate(
        (w) => w is Scrollable && w.axisDirection == AxisDirection.down,
      ).first;

      Future<void> reveal(Finder target) async {
        await tester.scrollUntilVisible(target, 120, scrollable: verticalScroll());
        await verify();
      }

      Future<void> tab(String text) async {
        final target = find.text(text).first;
        await tester.ensureVisible(target);
        await tester.tap(target);
        await verify();
      }

      var signedIn = false;
      await tester.pumpWidget(MaterialApp(
        theme: AppTheme.dark(),
        home: LoginScreen(
          onSignIn: () => signedIn = true,
          isMock: true,
          error: 'Không thể đăng nhập. Vui lòng kiểm tra kết nối và thử lại.',
        ),
      ));
      await verify();
      final login = find.text('Vào bản demo (mock)');
      await reveal(login);
      await tester.tap(login);
      expect(signedIn, isTrue);
      await verify();

      await tester.pumpWidget(MaterialApp(
        theme: AppTheme.light(),
        home: AppShell(
          repository: MockMerchantRepository(),
          session: const SessionInfo(
            displayName: 'Người dùng demo',
            workspaceName: 'Cửa hàng demo',
            allowedFeatureIds: mockAllowedFeatureIds,
          ),
          onSignOut: () {},
          themeMode: ThemeMode.light,
          onThemeChanged: (_) {},
        ),
      ));
      await verify();
      await reveal(find.text('Doanh thu 7 ngày'));
      final chart = find.ancestor(
        of: find.text('8.2tr'),
        matching: find.byType(SingleChildScrollView),
      ).first;
      await tester.drag(chart, const Offset(-200, 0));
      await verify();

      await tab('POS');
      final plus = find.byTooltip('Tăng số lượng Cà phê hạt Arabica 500g');
      await reveal(plus);
      await tester.tap(plus);
      await verify();
      // Search and an empty result must not clear the local cart.
      final search = find.byType(TextField);
      await tester.scrollUntilVisible(search, -120, scrollable: verticalScroll());
      await tester.enterText(search, 'no-such-sku');
      await verify();
      final total = find.byWidgetPredicate(
        (w) => w is PosValueText && w.value == '185.000 ₫',
      );
      await reveal(total);
      expect(total, findsOneWidget);
      FocusManager.instance.primaryFocus?.unfocus();
      await verify();

      await tab('Đơn hàng');
      await reveal(find.text('DH-20261212-231'));
      await tab('Kho');
      await reveal(find.text('Sữa tươi tiệt trùng 1L'));
      await tab('Thêm');
      await reveal(find.text('Nhân sự & Phân quyền'));
      final product = find.text('Sản phẩm');
      // A lazily built sliver child can be in the cache above the viewport.
      // Scroll back in bounded steps until its center really receives a hit.
      // Jumping the scroll position avoids residual fling/overscroll in tests.
      final menuPosition = tester.state<ScrollableState>(verticalScroll()).position;
      for (var step = 0;
          step < 100 && product.hitTestable().evaluate().isEmpty;
          step++) {
        final next = (menuPosition.pixels - 64)
            .clamp(menuPosition.minScrollExtent, menuPosition.maxScrollExtent)
            .toDouble();
        if (next == menuPosition.pixels) break;
        menuPosition.jumpTo(next);
        await verify();
      }
      expect(product.hitTestable(), findsOneWidget);
      await tester.tap(product.hitTestable());
      await verify();
      expect(find.byType(ProductsScreen), findsOneWidget);
      await reveal(find.text('Cà phê hạt Arabica 500g'));
      await tester.scrollUntilVisible(find.byType(TextField), -120, scrollable: verticalScroll());
      await tester.enterText(find.byType(TextField), 'CF-ARA');
      await verify();
    });
  }

  testWidgets('narrow menu opens Products and handles search', (tester) async {
    tester.view.devicePixelRatio = 1;
    tester.view.physicalSize = const Size(320, 568);
    tester.platformDispatcher.textScaleFactorTestValue = 2;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
    await tester.pumpWidget(MaterialApp(
      theme: AppTheme.light(),
      home: AppShell(
        repository: MockMerchantRepository(),
        session: const SessionInfo(displayName: 'Demo', allowedFeatureIds: {'products'}),
        onSignOut: () {},
        themeMode: ThemeMode.light,
        onThemeChanged: (_) {},
      ),
    ));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Sản phẩm'));
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);
    tester.view.viewInsets = const FakeViewPadding(bottom: 260);
    addTearDown(tester.view.resetViewInsets);
    await tester.enterText(find.byType(TextField), 'CF-ARA');
    await tester.pumpAndSettle();
    tester.view.resetViewInsets();
    await tester.pumpAndSettle();
    expect(find.text('Cà phê hạt Arabica 500g'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  testWidgets('shared controls fit long labels and large values', (tester) async {
    tester.view.devicePixelRatio = 1;
    tester.view.physicalSize = const Size(320, 568);
    tester.platformDispatcher.textScaleFactorTestValue = 2;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
    var pressed = false;
    await tester.pumpWidget(MaterialApp(
      theme: AppTheme.light(),
      home: Scaffold(
        body: ListView(
          padding: const EdgeInsets.all(16),
          children: [
            const PosStatCard(
              label: 'Tổng doanh thu của cửa hàng trong ngày',
              value: '999.999.999.999 ₫',
              icon: Icons.trending_up,
              caption: 'Giá trị sau đối soát',
            ),
            PosSectionHeader(
              title: 'Thông tin nghiệp vụ',
              actionLabel: 'Xem toàn bộ thông tin',
              onAction: () => pressed = true,
            ),
            PosButton(
              label: 'Xác nhận và tiếp tục thao tác',
              icon: Icons.check,
              onPressed: () => pressed = true,
              expand: true,
            ),
          ],
        ),
      ),
    ));
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);
    final button = find.text('Xác nhận và tiếp tục thao tác');
    await tester.scrollUntilVisible(button, 120);
    await tester.tap(button);
    await tester.pumpAndSettle();
    expect(pressed, isTrue);
    expect(tester.takeException(), isNull);
  });
}
