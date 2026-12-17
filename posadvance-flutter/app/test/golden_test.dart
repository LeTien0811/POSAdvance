import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:posadvance_merchant/core/theme/app_theme.dart';
import 'package:posadvance_merchant/features/auth/login_screen.dart';
import 'package:posadvance_merchant/shared/widgets/pos_widgets.dart';

void main() {
  testWidgets('golden: PosStatCard + PosButton light', (tester) async {
    await tester.pumpWidget(
      MaterialApp(
        theme: AppTheme.light(),
        home: const Scaffold(
          body: Padding(
            padding: EdgeInsets.all(16),
            child: Column(
              children: [
                PosStatCard(
                  label: 'Doanh thu hôm nay',
                  value: '12.840.000 ₫',
                  icon: Icons.trending_up,
                  caption: '86 đơn hàng',
                ),
                SizedBox(height: 16),
                PosButton(
                  label: 'Thanh toán',
                  icon: Icons.point_of_sale,
                  expand: true,
                ),
              ],
            ),
          ),
        ),
      ),
    );
    await expectLater(
      find.byType(Scaffold),
      matchesGoldenFile('goldens/stat_card_light.png'),
    );
  });

  testWidgets('golden: LoginScreen dark', (tester) async {
    await tester.pumpWidget(
      MaterialApp(
        theme: AppTheme.dark(),
        home: LoginScreen(onSignIn: () {}, isMock: true),
      ),
    );
    await expectLater(
      find.byType(LoginScreen),
      matchesGoldenFile('goldens/login_dark.png'),
    );
  });
}
