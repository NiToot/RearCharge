import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:rear_charge/main.dart';

void main() {
  testWidgets('About support switches and saves the selected QR image', (
    tester,
  ) async {
    const channel = MethodChannel('com.display.switcher/task');
    final messenger = tester.binding.defaultBinaryMessenger;
    final saved = <String>[];
    messenger.setMockMethodCallHandler(channel, (call) async {
      switch (call.method) {
        case 'getChargingControls':
          return {'enabled': true, 'alwaysOn': true, 'versionName': '1.3.8'};
        case 'getBatteryDashboard':
          return {'watts': 45.6, 'level': 52, 'state': 'charging'};
        case 'saveSupportCode':
          saved.add(call.arguments as String);
          return 'gallery';
        default:
          return true;
      }
    });
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));

    await tester.binding.setSurfaceSize(const Size(390, 844));
    addTearDown(() => tester.binding.setSurfaceSize(null));
    await tester.pumpWidget(const RearChargeApp(locale: Locale('zh', 'CN')));
    await tester.pumpAndSettle();
    expect(find.text('支持 RearCharge'), findsNothing);

    await tester.tap(find.byTooltip('关于'));
    await tester.pumpAndSettle();
    expect(find.byType(AboutDialog), findsOneWidget);
    expect(find.text('1.3.8'), findsOneWidget);
    final entry = find.byKey(const ValueKey('open-rear-support'));
    expect(entry, findsOneWidget);
    await tester.tap(entry);
    await tester.pumpAndSettle();
    expect(find.byType(AboutDialog), findsNothing);
    expect(find.textContaining('感谢你支持应用的更新与维护'), findsOneWidget);

    Finder qr(String platform) => find.byWidgetPredicate(
      (widget) =>
          widget is Image &&
          widget.image is AssetImage &&
          (widget.image as AssetImage).assetName ==
              'assets/support/$platform.jpg',
    );
    final save = find.widgetWithText(FilledButton, '保存二维码');
    Future<void> tap(Finder finder) async {
      await tester.ensureVisible(finder);
      await tester.pumpAndSettle();
      await tester.tap(finder);
      await tester.pumpAndSettle();
    }

    expect(qr('wechat'), findsOneWidget);
    expect(qr('alipay'), findsNothing);
    await tap(save);
    expect(saved, ['wechat']);
    expect(find.text('已保存到相册'), findsOneWidget);

    await tap(find.text('支付宝'));
    expect(qr('alipay'), findsOneWidget);
    expect(qr('wechat'), findsNothing);
    expect(find.text('已保存到相册'), findsNothing);
    await tap(save);
    expect(saved, ['wechat', 'alipay']);

    await tap(find.byKey(const ValueKey('support-back-to-about')));
    expect(find.byType(AboutDialog), findsOneWidget);
    await tap(entry);
    await tap(find.byTooltip('关闭赞赏'));
    expect(save, findsNothing);
    expect(find.byTooltip('关于'), findsOneWidget);
    expect(tester.takeException(), isNull);
    await tester.pumpWidget(const SizedBox());
  });
}
