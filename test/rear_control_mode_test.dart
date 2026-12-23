import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:rear_charge/main.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('com.display.switcher/task');
  final messenger =
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
  final calls = <MethodCall>[];
  late String mode;
  String? failure;
  bool connected = true;
  bool revoked = false;
  Completer<void>? wait;
  Completer<void>? poll;
  Map<String, Object?> status() => {
    'mode': mode,
    'connected': connected,
    'authorized': connected && !revoked,
    'busy': false,
    'ok': true,
  };
  setUp(() {
    calls.clear();
    mode = 'shizuku';
    failure = null;
    wait = poll = null;
    connected = true;
    revoked = false;
    messenger.setMockMethodCallHandler(channel, (call) async {
      calls.add(call);
      switch (call.method) {
        case 'getChargingControls':
          return {'enabled': true, 'coverPauseEnabled': true};
        case 'getBatteryDashboard':
          return {
            'connected': true,
            'rearDisplayStatus': 'timer_expired',
            'rearCountdownRemainingMs': 0,
          };
        case 'getControlState':
          final snapshot = status();
          await poll?.future;
          return snapshot;
        case 'selectControlMode':
          await wait?.future;
          if (failure != null) {
            return {...status(), 'ok': false, 'error': failure};
          }
          mode = (call.arguments as Map)['mode'] as String;
          connected = true;
          return status();
        default:
          return true;
      }
    });
  });
  tearDown(() => messenger.setMockMethodCallHandler(channel, null));
  Finder key(String k) => find.byKey(ValueKey(k));
  Iterable<MethodCall> switches() =>
      calls.where((c) => c.method == 'selectControlMode');
  Future<void> tap(WidgetTester tester, String k) async {
    await tester.ensureVisible(key(k));
    await tester.pumpAndSettle();
    await tester.tap(key(k));
    await tester.pumpAndSettle();
  }

  Future<void> open(
    WidgetTester tester, {
    Locale locale = const Locale('zh', 'CN'),
  }) async {
    await tester.pumpWidget(RearChargeApp(locale: locale));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(key('rear-control-mode'), 300);
    await tester.pumpAndSettle();
    await tap(tester, 'rear-control-mode');
  }

  Future<void> close(WidgetTester tester) async {
    await tester.pumpWidget(const SizedBox());
    await tester.pump();
    expect(tester.takeException(), isNull);
  }

  testWidgets(
    'native state change refreshes access without requesting permission or showing stale authorization',
    (tester) async {
      await open(tester);
      await tap(tester, 'mode-close');
      expect(find.text('已授权'), findsOneWidget);
      revoked = true;
      await messenger.handlePlatformMessage(
        channel.name,
        channel.codec.encodeMethodCall(
          const MethodCall('onControlChanged', false),
        ),
        null,
      );
      await tester.pump();
      expect(find.text('已授权'), findsNothing);
      expect(find.text('申请 Shizuku 授权'), findsOneWidget);
      expect(switches(), isEmpty);
      await close(tester);
    },
  );

  testWidgets(
    'opening and changing radio selections never requests privileges',
    (tester) async {
      await open(tester);
      await tap(tester, 'mode-root');
      expect(find.text('申请 Root 权限'), findsOneWidget);
      await tester.pump(const Duration(seconds: 3));
      await tap(tester, 'mode-lsp');
      expect(find.textContaining('com.xiaomi.subscreencenter'), findsOneWidget);
      await tap(tester, 'mode-close');
      expect(switches(), isEmpty);
      expect(
        calls.where((c) => c.method == 'requestShizukuPermission'),
        isEmpty,
      );
      expect(find.text('Shizuku'), findsOneWidget);
      await close(tester);
    },
  );

  testWidgets(
    'denied root retains active mode, explicit retry switches once and leaves the timer expired',
    (tester) async {
      await open(tester);
      failure = 'root_denied';
      await tap(tester, 'mode-root');
      await tap(tester, 'mode-apply');
      expect(switches().single.arguments, {'mode': 'root'});
      expect(find.textContaining('继续使用 Shizuku'), findsOneWidget);
      expect(find.textContaining('Root 授权未通过'), findsOneWidget);
      await tester.pump(const Duration(seconds: 1));
      expect(find.textContaining('Root 授权未通过'), findsOneWidget);
      failure = null;
      await tap(tester, 'mode-apply');
      expect(find.text('Root 直接授权'), findsOneWidget);
      expect(key('mode-apply'), findsNothing);
      expect(find.text('倒计时已结束，背屏充电页已关闭'), findsOneWidget);
      expect(switches().length, 2);
      expect(
        calls.where(
          (c) => [
            'setRearCountdown',
            'setRearCoverPauseEnabled',
            'retryRearDisplay',
          ].contains(c.method),
        ),
        isEmpty,
      );
      await close(tester);
    },
  );

  testWidgets(
    'LSPosed uses the embedded module and keeps Root until fully verified',
    (tester) async {
      mode = 'root';
      await open(tester);
      await tap(tester, 'mode-lsp');
      expect(find.textContaining('启用「背屏充电」内置模块'), findsOneWidget);
      expect(
        find.textContaining('旧版独立模块「RearCharge · LSPosed」，请先停用'),
        findsOneWidget,
      );
      expect(find.textContaining('重启背屏中心'), findsOneWidget);
      for (final item in {
        'lsp_signature': '签名',
        'lsp_inactive': '未收到模块响应',
        'lsp_disconnected': '未连接',
        'lsp_editor_unsupported': '请改用 Shizuku 或 Root',
        'unsupported': '不支持',
        'save_failed': '保存失败',
      }.entries) {
        failure = item.key;
        await tap(tester, 'mode-apply');
        expect(mode, 'root');
        expect(find.text('模块已连接'), findsNothing);
        expect(find.textContaining('安装配套'), findsNothing);
        expect(find.textContaining(item.value), findsAtLeastNWidgets(1));
        expect(find.textContaining('继续使用 Root'), findsOneWidget);
      }
      failure = null;
      await tap(tester, 'mode-apply');
      expect(mode, 'lsp');
      expect(find.text('模块已连接'), findsOneWidget);
      await tap(tester, 'rear-control-mode');
      await tap(tester, 'mode-shizuku');
      await tap(tester, 'mode-apply');
      expect(mode, 'shizuku');
      await close(tester);
    },
  );

  testWidgets(
    'a stale passive poll cannot undo a successful switch or submit twice',
    (tester) async {
      await open(tester);
      await tap(tester, 'mode-root');
      poll = Completer<void>();
      await tester.pump(const Duration(seconds: 1));
      wait = Completer<void>();
      await tester.tap(key('mode-apply'));
      await tester.pump();
      expect(tester.widget<FilledButton>(key('mode-apply')).onPressed, isNull);
      expect(switches().length, 1);
      wait!.complete();
      await tester.pumpAndSettle();
      poll!.complete();
      await tester.pump();
      expect(find.text('Root 直接授权'), findsOneWidget);
      await close(tester);
    },
  );

  testWidgets(
    'a disconnected saved Root choice only reconnects after explicit approval',
    (tester) async {
      mode = 'root';
      connected = false;
      await open(tester, locale: const Locale('zh', 'TW'));
      await tester.pump(const Duration(seconds: 3));
      expect(switches(), isEmpty);
      expect(
        find.descendant(
          of: key('mode-apply'),
          matching: find.text('申請 Root 權限'),
        ),
        findsOneWidget,
      );
      await tap(tester, 'mode-apply');
      expect(switches().single.arguments, {'mode': 'root'});
      expect(find.text('Root 直接授權'), findsOneWidget);
      await close(tester);
    },
  );

  testWidgets(
    'the mode sheet remains usable on narrow screens with large English text',
    (tester) async {
      tester.view.devicePixelRatio = 1;
      tester.view.physicalSize = const Size(320, 600);
      tester.platformDispatcher.textScaleFactorTestValue = 1.7;
      addTearDown(tester.view.resetDevicePixelRatio);
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
      await open(tester, locale: const Locale('en'));
      failure = 'lsp_inactive';
      await tap(tester, 'mode-lsp');
      await tap(tester, 'mode-apply');
      expect(find.textContaining('LSPosed'), findsAtLeastNWidgets(1));
      await close(tester);
    },
  );
}
