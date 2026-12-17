import 'dart:async';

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
  bool _signingOut = false;
  late final MobileApi _mobileApi;
  late final StreamSubscription<void> _invalidations;
  final _navigatorKey = GlobalKey<NavigatorState>();

  @override
  void initState() {
    super.initState();
    _mobileApi = MobileApi(widget.authService.apiClient);
    _invalidations = widget.authService.apiClient.invalidations.listen((_) {
      if (!mounted) return;
      _navigatorKey.currentState?.popUntil((route) => route.isFirst);
      setState(() {
        _session = null;
        _loginError = 'Phiên đăng nhập đã hết hạn.';
      });
    });
  }

  @override
  void dispose() {
    _invalidations.cancel();
    super.dispose();
  }

  MerchantRepository get _repository =>
      widget.repository ??
      (widget.config.useMockData
          ? MockMerchantRepository()
          : ContractMissingRepository());

  Future<void> _signIn() async {
    if (_signingIn || _signingOut) return;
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
        if (mounted) setState(() => _loginError = callback.error ?? 'Đăng nhập thất bại.');
        return;
      }
      final session = await widget.authService.exchangeOneTimeCode(
        callback.oneTimeCode!,
      );
      if (mounted) setState(() => _session = session);
    } on ApiException catch (e) {
      if (mounted) setState(() => _loginError = e.message);
    } catch (_) {
      if (mounted) setState(() => _loginError = 'Đăng nhập bị huỷ hoặc thất bại.');
    } finally {
      if (mounted) setState(() => _signingIn = false);
    }
  }

  Future<void> _signOut() async {
    if (_signingOut) return;
    _navigatorKey.currentState?.popUntil((route) => route.isFirst);
    setState(() { _signingOut = true; _session = null; });
    if (!widget.config.useMockData) {
      try {
        await widget.authService.signOut();
      } catch (_) {
        /* vẫn xoá phiên local */
      }
    }
    if (mounted) setState(() => _signingOut = false);
  }

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      navigatorKey: _navigatorKey,
      title: 'POSAdvance Merchant',
      debugShowCheckedModeBanner: false,
      theme: AppTheme.light(),
      darkTheme: AppTheme.dark(),
      themeMode: _themeMode,
      home: _session == null
          ? LoginScreen(
              onSignIn: (_signingIn || _signingOut) ? () {} : _signIn,
              error: _loginError,
              isMock: widget.config.useMockData,
            )
          : AppShell(
              // MobileApi thật chỉ khi không mock; dùng chung ApiClient/session.
              mobileApi: widget.config.useMockData
                  ? null
                  : _mobileApi,
              repository: _repository,
              session: _session!,
              onSignOut: _signOut,
              themeMode: _themeMode,
              onThemeChanged: (m) => setState(() => _themeMode = m),
            ),
    );
  }
}
