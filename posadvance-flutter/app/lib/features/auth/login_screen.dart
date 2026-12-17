import 'package:flutter/material.dart';

import '../../core/theme/app_tokens.dart';
import '../../shared/widgets/pos_widgets.dart';

/// Màn hình đăng nhập: chỉ mở system browser, không có form mật khẩu trong app.
class LoginScreen extends StatelessWidget {
  const LoginScreen({
    super.key,
    required this.onSignIn,
    this.error,
    this.isMock = false,
  });
  final VoidCallback onSignIn;
  final String? error;
  final bool isMock;
  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    return Scaffold(
      body: SafeArea(
        child: Center(
          child: SingleChildScrollView(
            padding: const EdgeInsets.all(AppSpacing.xl),
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 420),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  Container(
                    padding: const EdgeInsets.all(18),
                    decoration: BoxDecoration(
                      color: p.brandSubtle,
                      borderRadius: BorderRadius.circular(20),
                    ),
                    child: Icon(Icons.storefront, size: 44, color: p.brand),
                  ),
                  const SizedBox(height: AppSpacing.lg),
                  Text(
                    'POSAdvance',
                    textAlign: TextAlign.center,
                    style: Theme.of(context).textTheme.headlineLarge,
                  ),
                  const SizedBox(height: AppSpacing.sm),
                  Text(
                    'Ứng dụng Merchant Portal cho cửa hàng của bạn.',
                    textAlign: TextAlign.center,
                    style: Theme.of(context).textTheme.bodyMedium,
                  ),
                  const SizedBox(height: AppSpacing.xl),
                  if (error != null) ...[
                    PosCard(
                      child: Row(
                        children: [
                          const Icon(
                            Icons.error_outline,
                            color: AppColors.error,
                          ),
                          const SizedBox(width: AppSpacing.sm),
                          Expanded(child: Text(error!)),
                        ],
                      ),
                    ),
                    const SizedBox(height: AppSpacing.lg),
                  ],
                  PosButton(
                    label: isMock ? 'Vào bản demo (mock)' : 'Đăng nhập',
                    icon: Icons.login,
                    expand: true,
                    onPressed: onSignIn,
                  ),
                  const SizedBox(height: AppSpacing.md),
                  Text(
                    isMock ? 'Chế độ mock chỉ dùng cho phát triển/kiểm thử.' : 'Đăng nhập qua trình duyệt hệ thống an toàn của thiết bị.',
                    textAlign: TextAlign.center,
                    style: Theme.of(context).textTheme.bodySmall,
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}
