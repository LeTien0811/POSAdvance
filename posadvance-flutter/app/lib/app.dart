import 'package:flutter/material.dart';

import 'core/api/api_client.dart';
import 'core/auth/auth_service.dart';
import 'core/config/app_config.dart';
import 'core/theme/app_theme.dart';
import 'data/mock/mock_repository.dart';
import 'data/remote/mobile_api.dart';
import 'domain/models.dart';
import 'features/auth/login_screen.dart';
import 'features/shell/app_shell.dart';

/// Repository thật: chưa tích hợp API khi chưa có contract chính thức.
/// Ném lỗi rõ ràng thay vì tự suy diễn endpoint.
class ContractMissingRepository implements MerchantRepository {
  Never _missing() => throw const ApiException(
    'Chưa có API contract chính thức cho dữ liệu này.',
    code: 'CONTRACT_MISSING',
  );
  @override
  Future<DashboardSummary> dashboardSummary() async => _missing();
  @override
  Future<List<ProductItem>> products({String query = ''}) async => _missing();
  @override
  Future<List<OrderItem>> orders() async => _missing();
  @override
  Future<List<StockItem>> stock() async => _missing();
}

class PosAdvanceApp extends StatefulWidget {
  const PosAdvanceApp({
    super.key,
    required this.config,
    required this.authService,
    this.repository,
  });
  final AppConfig config;
  final AuthService authService;
  final MerchantRepository? repository;
  @override
  State<PosAdvanceApp> createState() => _PosAdvanceAppState();
}

class _PosAdvanceAppState extends State<PosAdvanceApp> {
  ThemeMode _themeMode = ThemeMode.system;
  SessionInfo? _session;
  String? _loginError;
  bool _signingIn = false;

  MerchantRepository get _repository =>
      widget.repository ??
      (widget.config.useMockData
          ? MockMerchantRepository()
          : ContractMissingRepository());

  Future<void> _signIn() async {
    if (widget.config.useMockData) {
      setState(() {
        _loginError = null;
        _session = const SessionInfo(
          displayName: 'Người dùng demo (mock)',
          workspaceName: 'Cửa hàng demo (mock)',
          allowedFeatureIds: mockAllowedFeatureIds,
        );
      });
      return;
    }
    setState(() {
      _signingIn = true;
      _loginError = null;
    });
    try {
      final callback = await widget.authService.signIn();
      if (!callback.isSuccess) {
        setState(() => _loginError = callback.error ?? 'Đăng nhập thất bại.');
        return;
      }
      final session = await widget.authService.exchangeOneTimeCode(
        callback.oneTimeCode!,
      );
      setState(() => _session = session);
    } on ApiException catch (e) {
      setState(() => _loginError = e.message);
    } catch (_) {
      setState(() => _loginError = 'Đăng nhập bị huỷ hoặc thất bại.');
    } finally {
      if (mounted) setState(() => _signingIn = false);
    }
  }

  Future<void> _signOut() async {
    if (!widget.config.useMockData) {
      try {
        await widget.authService.signOut();
      } catch (_) {
        /* vẫn xoá phiên local */
      }
    }
    if (mounted) setState(() => _session = null);
  }

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'POSAdvance Merchant',
      debugShowCheckedModeBanner: false,
      theme: AppTheme.light(),
      darkTheme: AppTheme.dark(),
      themeMode: _themeMode,
      home: _session == null
          ? LoginScreen(
              onSignIn: _signingIn ? () {} : _signIn,
              error: _loginError,
              isMock: widget.config.useMockData,
            )
          : AppShell(
              // MobileApi thật chỉ khi không mock; dùng chung ApiClient/session.
              mobileApi: widget.config.useMockData
                  ? null
                  : MobileApi(widget.authService.apiClient),
              repository: _repository,
              session: _session!,
              onSignOut: _signOut,
              themeMode: _themeMode,
              onThemeChanged: (m) => setState(() => _themeMode = m),
            ),
    );
  }
}
