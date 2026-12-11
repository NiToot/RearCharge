import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'charge_panel_settings_page.dart';
import 'charge_support_sheet.dart';
import 'temperature_settings_page.dart';
import 'l10n/app_localizations.dart';

class ChargeDashboardPage extends StatefulWidget {
  const ChargeDashboardPage({super.key});
  @override
  State<ChargeDashboardPage> createState() => _ChargeDashboardPageState();
}

class _ChargeDashboardPageState extends State<ChargeDashboardPage>
    with WidgetsBindingObserver {
  static const _channel = MethodChannel('com.display.switcher/task');
  static const _purple = Color(0xFFBD93F9),
      _green = Color(0xFF50FA7B),
      _cyan = Color(0xFF8BE9FD),
      _muted = Color(0xFFA4A9BD);
  Timer? _timer;
  Map<String, Object?> _data = {};
  bool _enabled = true, _alwaysOn = true, _shizuku = false;
  bool _coverPauseEnabled = false, _coverPauseSupported = true;
  int _countdownMinutes = 10;
  bool _busy = true, _reading = false, _active = true, _readError = false;
  int _generation = 0;
  String get rearStatus => switch (_data['rearDisplayStatus']) {
    'visible' => tr('背屏充电页已显示', 'Charging page is visible'),
    'paused_covered' => tr('背屏因遮挡已暂停', 'Rear display paused while covered'),
    'timer_expired' => tr(
      '倒计时已结束，背屏充电页已关闭',
      'Countdown ended. Charging page closed.',
    ),
    'requesting' => tr('正在确认背屏显示…', 'Confirming rear display…'),
    'waiting_system' => tr(
      '等待解锁主屏后恢复',
      'Waiting for the main screen to unlock',
    ),
    'waiting_shizuku' => tr('等待 Shizuku 连接', 'Waiting for Shizuku'),
    'other_app' => tr('背屏正被其他应用使用', 'Another app is using the rear display'),
    'service_stopped' => tr(
      '充电服务未启动，请重试',
      'Charging service is stopped; retry',
    ),
    _ =>
      _data['rearTaskPrepared'] == true
          ? tr('背屏已准备，等待充电', 'Rear display prepared; waiting for charging')
          : tr('请解锁主屏并打开一次应用', 'Unlock the main screen and open the app once'),
  };
  String tr(String zh, String en) {
    final locale = AppLocalizations.of(context);
    if (locale.languageCode != 'zh') return en;
    if (locale.countryCode != 'TW' && locale.countryCode != 'HK') return zh;
    return const <String, String>{
          '背屏充电': '背屏充電',
          '温度提醒': '溫度提醒',
          '温度偏高，请留意散热': '溫度偏高，請留意散熱',
          '自定义阈值 · 通知与振动': '自訂門檻 · 通知與震動',
          '实时电池功率': '即時電池功率',
          '充电中': '充電中',
          '已充满': '已充滿',
          '未在充电': '未在充電',
          '等待电池数据': '正在讀取電池資料',
          '电池电量': '電池電量',
          '电池温度': '電池溫度',
          '电池电流': '電池電流',
          '电池电压': '電池電壓',
          '已充时长': '已充時間',
          '系统预计充满': '系統預計充滿',
          '预计充满（估算）': '預計充滿（估算）',
          '分钟': '分鐘',
          '背屏控制': '背屏控制',
          '插电自动显示': '插電自動顯示',
          '拔线后退出充电页': '拔線後退出充電頁',
          '充电期间常亮': '充電期間常亮',
          '遮挡时关闭背屏': '遮擋時關閉背屏',
          '仅充电时生效，移开遮挡后自动恢复': '僅充電時生效，移開遮擋後自動恢復',
          '未检测到后置接近传感器': '未偵測到後置接近感應器',
          '背屏因遮挡已暂停': '背屏因遮擋已暫停',
          '倒计时已结束，背屏充电页已关闭': '倒數計時已結束，背屏充電頁已關閉',
          '定时关闭': '定時關閉',
          '插电后可设置': '插電後可設定',
          '未设置': '未設定',
          '倒计时已结束': '倒數計時已結束',
          '剩余': '剩餘',
          '时长（分钟）': '時長（分鐘）',
          '减少一分钟': '減少一分鐘',
          '增加一分钟': '增加一分鐘',
          '开始计时': '開始計時',
          '取消定时': '取消定時',
          '关闭时间选择': '關閉時間選擇',
          '背屏外观': '背屏外觀',
          '布局与 RGB 自定义': '版面與 RGB 自訂',
          'Shizuku 已授权': 'Shizuku 已授權',
          '授权 / 重新检查': '授權 / 重新檢查',
          '背屏控制需要 Shizuku': '背屏控制需要 Shizuku',
          '授权有效，背屏自动显示由上方开关控制。': '授權有效，背屏自動顯示由上方開關控制。',
          '先启动 Shizuku，再授权本应用。前屏电池数据可直接查看。':
              '先啟動 Shizuku，再授權此應用程式。前屏電池資料可直接查看。',
          '请先在 Shizuku 中启动服务，再回来授权': '請先在 Shizuku 中啟動服務，再回來授權',
          '充电服务未启动，请重试': '充電服務未啟動，請重試',
          '设置失败，请重试': '設定失敗，請重試',
          '暂时无法读取，点击重试': '暫時無法讀取，點擊重試',
          '关于': '關於',
          '功率、电流按大小显示，充电状态由系统提供。\n电池侧读数不等于充电器输入功率。':
              '功率、電流按大小顯示，充電狀態由系統提供。\n電池端讀數不等於充電器輸入功率。',
          '背屏充电与电池监测。基于 MRSS V3.3.2 的背屏控制能力改造；上游作者 AntiOblivionis，保留 GPL-3.0 许可。':
              '背屏充電與電池監測。基於 MRSS V3.3.2 的背屏控制能力改造；上游作者 AntiOblivionis，保留 GPL-3.0 授權。',
        }[zh] ??
        zh;
  }

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _channel.setMethodCallHandler((call) async {
      if (call.method == 'onShizukuPermissionChanged' && _active) {
        await _refresh();
      }
    });
    _initialize();
  }

  Future<void> _initialize() async {
    try {
      final settings = await _channel.invokeMapMethod<String, Object?>(
        'getChargingControls',
      );
      if (!mounted) return;
      _enabled = settings?['enabled'] != false;
      _alwaysOn = settings?['alwaysOn'] != false;
      _coverPauseEnabled = settings?['coverPauseEnabled'] == true;
      _coverPauseSupported = settings?['coverPauseSupported'] != false;
      _countdownMinutes = settings?['countdownMinutes'] as int? ?? 10;
      final started = await _channel.invokeMethod<bool>(
        'toggleChargingService',
        {'enabled': _enabled},
      );
      if (started != true) throw StateError('Service unavailable');
      if (!mounted) return;
      await _channel.invokeMethod<void>('requestNotificationPermission');
    } catch (_) {
      if (mounted) {
        _message(tr('充电服务未启动，请重试', 'Charging service could not start. Retry.'));
      }
    } finally {
      if (mounted) {
        setState(() => _busy = false);
        _startPolling();
      }
    }
  }

  void _startPolling() {
    _timer?.cancel();
    if (!_active || !mounted) return;
    _refresh();
    _timer = Timer.periodic(const Duration(seconds: 1), (_) => _refresh());
  }

  Future<void> _refresh() async {
    if (_reading || !_active || !mounted) return;
    _reading = true;
    final generation = _generation;
    try {
      final data = await _channel
          .invokeMapMethod<String, Object?>('getBatteryDashboard')
          .timeout(const Duration(seconds: 4));
      var granted = false;
      try {
        granted =
            await _channel
                .invokeMethod<bool>('checkShizuku')
                .timeout(const Duration(seconds: 2)) ==
            true;
      } catch (_) {}
      if (!mounted || !_active || generation != _generation) return;
      setState(() {
        _data = data ?? {};
        _shizuku = granted;
        _readError = data == null;
      });
    } catch (_) {
      if (mounted && _active && generation == _generation) {
        setState(() {
          _data = {};
          _readError = true;
        });
      }
    } finally {
      _reading = false;
    }
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    _active = state == AppLifecycleState.resumed;
    _generation++;
    _timer?.cancel();
    if (_active) _startPolling();
  }

  @override
  void dispose() {
    _generation++;
    _timer?.cancel();
    _channel.setMethodCallHandler(null);
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  void _message(String text) =>
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(text)));
  Future<void> _saveControl(
    String method,
    Map<String, Object?> arguments,
    VoidCallback update,
  ) async {
    setState(() => _busy = true);
    try {
      final ok = await _channel.invokeMethod<bool>(method, arguments);
      if (ok != true) throw StateError('Rejected');
      if (!mounted) return;
      setState(update);
      await _refresh();
    } catch (_) {
      if (mounted) _message(tr('设置失败，请重试', 'Could not save. Please retry.'));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  int get _countdownRemainingMs =>
      _data['rearCountdownRemainingMs'] as int? ?? -1;

  String get _countdownSummary {
    if (_data['connected'] != true) {
      return tr('插电后可设置', 'Connect power to set a timer');
    }
    final remaining = _countdownRemainingMs;
    if (remaining < 0) return tr('未设置', 'Off');
    if (remaining == 0) return tr('倒计时已结束', 'Countdown ended');
    final minutes = (remaining + 59999) ~/ 60000;
    return '${tr('剩余', 'Remaining')} $minutes ${tr('分钟', 'min')}';
  }

  Future<void> _editCountdown() async {
    final selection = await showDialog<int>(
      context: context,
      builder: (_) => _RearCountdownDialog(
        minutes: _countdownMinutes,
        hasCountdown: _countdownRemainingMs >= 0,
        tr: tr,
      ),
    );
    if (!mounted || selection == null) return;
    final minutes = selection == 0 ? null : selection;
    await _saveControl('setRearCountdown', {'minutes': minutes}, () {
      if (minutes != null) _countdownMinutes = minutes;
    });
  }

  Future<void> _authorize() async {
    try {
      await _channel.invokeMethod<void>('requestShizukuPermission');
      await _refresh();
    } catch (_) {
      if (mounted) {
        _message(
          tr(
            '请先在 Shizuku 中启动服务，再回来授权',
            'Start Shizuku, then return to authorize.',
          ),
        );
      }
    }
  }

  String number(String key, [int decimals = 1]) {
    final value = _data[key];
    return value is num && value.isFinite
        ? (['watts', 'amps', 'peak'].contains(key) ? value.abs() : value)
              .toStringAsFixed(decimals)
        : '—';
  }

  String get status => switch (_data['state']) {
    'charging' => tr('充电中', 'Charging'),
    'full' => tr('已充满', 'Fully charged'),
    'paused' || 'discharging' => tr('未在充电', 'Not charging'),
    _ => tr('等待电池数据', 'Reading battery'),
  };
  String get elapsed {
    final ms = _data['elapsedMs'];
    if (ms is! num || ms < 0) return '—';
    final seconds = ms ~/ 1000, hours = ms ~/ 3600000;
    return '${hours > 0 ? '$hours:' : ''}${(seconds ~/ 60 % 60).toString().padLeft(2, '0')}:${(seconds % 60).toString().padLeft(2, '0')}';
  }

  String get eta {
    if (_data['state'] == 'full') return tr('已充满', 'Full');
    final ms = _data['etaMs'];
    return ms is num && ms > 0
        ? '${(ms / 60000).ceil()} ${tr('分钟', 'min')}'
        : _data['state'] == 'charging'
        ? tr('估算中', 'Learning…')
        : '—';
  }

  Widget _card(Widget child, {bool hero = false}) => Container(
    padding: const EdgeInsets.all(22),
    decoration: BoxDecoration(
      color: hero ? null : const Color(0xFF151824),
      gradient: hero
          ? const LinearGradient(
              begin: Alignment.topLeft,
              end: Alignment.bottomRight,
              colors: [Color(0xFF29223D), Color(0xFF171A29)],
            )
          : null,
      borderRadius: BorderRadius.circular(26),
      border: Border.all(
        color: hero ? const Color(0xFF534068) : const Color(0xFF272C3D),
      ),
    ),
    child: child,
  );
  Widget _metric(String label, String value, Color color, IconData icon) =>
      Container(
        padding: const EdgeInsets.all(18),
        decoration: BoxDecoration(
          color: const Color(0xFF151824),
          borderRadius: BorderRadius.circular(22),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Icon(icon, size: 21, color: color),
            const SizedBox(height: 10),
            Text(label, style: const TextStyle(color: _muted, fontSize: 13)),
            const SizedBox(height: 7),
            Text(
              value,
              style: TextStyle(
                color: color,
                fontSize: 24,
                fontWeight: FontWeight.w600,
              ),
            ),
          ],
        ),
      );
  Future<void> _showAbout() async {
    while (true) {
      if (!mounted) return;
      final support = await showDialog<bool>(
        context: context,
        builder: (dialogContext) => AboutDialog(
          applicationName: tr('背屏充电', 'Rear Charge'),
          applicationVersion: '1.3.7',
          applicationIcon: Image.asset(
            'assets/rear_charge_icon.png',
            width: 64,
            height: 64,
          ),
          children: [
            Text(
              tr(
                '背屏充电与电池监测。基于 MRSS V3.3.2 的背屏控制能力改造；上游作者 AntiOblivionis，保留 GPL-3.0 许可。',
                'Rear display charging and battery monitoring. Derived from MRSS V3.3.2 by AntiOblivionis, under GPL-3.0.',
              ),
            ),
            const SizedBox(height: 12),
            TextButton.icon(
              key: const ValueKey('open-rear-support'),
              onPressed: () => Navigator.of(dialogContext).pop(true),
              icon: const Icon(Icons.favorite_border),
              label: Text(
                AppLocalizations.of(dialogContext).translate('support_title'),
              ),
            ),
          ],
        ),
      );
      if (!mounted || support != true) return;

      final backToAbout = await showChargeSupportSheet(context);
      if (backToAbout != true) return;
    }
  }

  @override
  Widget build(BuildContext context) {
    final level = _data['level'];
    final validLevel = level is num && level >= 0 && level <= 100;
    return Scaffold(
      body: SafeArea(
        child: Align(
          alignment: Alignment.topCenter,
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 680),
            child: ListView(
              padding: const EdgeInsets.fromLTRB(22, 18, 22, 30),
              children: [
                Row(
                  children: [
                    ClipRRect(
                      borderRadius: BorderRadius.circular(17),
                      child: Image.asset(
                        'assets/rear_charge_icon.png',
                        width: 58,
                        height: 58,
                      ),
                    ),
                    const SizedBox(width: 12),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            tr('背屏充电', 'Rear Charge'),
                            style: const TextStyle(
                              fontSize: 25,
                              fontWeight: FontWeight.w700,
                            ),
                          ),
                          const Text(
                            'REAR CHARGE',
                            style: TextStyle(
                              fontSize: 10,
                              color: _muted,
                              letterSpacing: 2,
                            ),
                          ),
                        ],
                      ),
                    ),
                    IconButton(
                      tooltip: tr('关于', 'About'),
                      onPressed: _showAbout,
                      icon: const Icon(Icons.info_outline, color: _muted),
                    ),
                  ],
                ),
                const SizedBox(height: 26),
                if (_data['temperatureAlert'] == true)
                  Padding(
                    padding: const EdgeInsets.only(bottom: 16),
                    child: Container(
                      key: const ValueKey('temperature-warning'),
                      padding: const EdgeInsets.all(16),
                      decoration: BoxDecoration(
                        color: const Color(0xFFFFB86C).withValues(alpha: .12),
                        borderRadius: BorderRadius.circular(18),
                      ),
                      child: Text(
                        tr('温度偏高，请留意散热', 'Temperature high. Check cooling.'),
                        style: const TextStyle(color: Color(0xFFFFB86C)),
                      ),
                    ),
                  ),
                _card(
                  Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Wrap(
                        spacing: 12,
                        runSpacing: 10,
                        crossAxisAlignment: WrapCrossAlignment.center,
                        children: [
                          Text(
                            tr('实时电池功率', 'LIVE BATTERY POWER'),
                            style: const TextStyle(color: _muted, fontSize: 13),
                          ),
                          Container(
                            padding: const EdgeInsets.symmetric(
                              horizontal: 10,
                              vertical: 5,
                            ),
                            decoration: BoxDecoration(
                              color: _green.withValues(alpha: .09),
                              borderRadius: BorderRadius.circular(20),
                            ),
                            child: Text(
                              status,
                              style: const TextStyle(
                                color: _green,
                                fontSize: 12,
                              ),
                            ),
                          ),
                        ],
                      ),
                      const SizedBox(height: 22),
                      SizedBox(
                        width: double.infinity,
                        child: FittedBox(
                          fit: BoxFit.scaleDown,
                          alignment: Alignment.centerLeft,
                          child: Row(
                            crossAxisAlignment: CrossAxisAlignment.baseline,
                            textBaseline: TextBaseline.alphabetic,
                            children: [
                              Text(
                                number('watts'),
                                style: const TextStyle(
                                  fontSize: 78,
                                  height: 1.1,
                                  fontWeight: FontWeight.w600,
                                  color: _purple,
                                  letterSpacing: -3,
                                ),
                              ),
                              const Text(
                                '  W',
                                style: TextStyle(fontSize: 28, color: _purple),
                              ),
                            ],
                          ),
                        ),
                      ),
                      const SizedBox(height: 27),
                      Row(
                        children: [
                          Expanded(
                            child: Text(
                              tr('电池电量', 'Battery level'),
                              style: const TextStyle(color: _muted),
                            ),
                          ),
                          Text(
                            validLevel ? '${level.toInt()}%' : '—',
                            style: const TextStyle(
                              fontSize: 22,
                              color: _green,
                              fontWeight: FontWeight.w600,
                            ),
                          ),
                        ],
                      ),
                      const SizedBox(height: 12),
                      ClipRRect(
                        borderRadius: BorderRadius.circular(8),
                        child: LinearProgressIndicator(
                          value: validLevel ? level.toDouble() / 100 : 0,
                          minHeight: 7,
                          color: _green,
                          backgroundColor: Colors.white10,
                        ),
                      ),
                    ],
                  ),
                  hero: true,
                ),
                const SizedBox(height: 16),
                if (_readError)
                  TextButton.icon(
                    onPressed: _refresh,
                    icon: const Icon(Icons.refresh),
                    label: Text(
                      tr('暂时无法读取，点击重试', 'Reading unavailable. Retry'),
                    ),
                  ),
                LayoutBuilder(
                  builder: (context, constraints) {
                    final width = (constraints.maxWidth - 12) / 2;
                    final cells = [
                      _metric(
                        tr('电池温度', 'Temperature'),
                        '${number('temperature')} °C',
                        _data['temperatureAlert'] == true
                            ? const Color(0xFFFFB86C)
                            : _cyan,
                        Icons.thermostat,
                      ),
                      _metric(
                        tr('本次峰值', 'Session peak'),
                        '${number('peak')} W',
                        _purple,
                        Icons.trending_up,
                      ),
                      _metric(
                        tr('电池电流', 'Current'),
                        '${number('amps', 2)} A',
                        const Color(0xFFF8F8F2),
                        Icons.bolt,
                      ),
                      _metric(
                        tr('电池电压', 'Voltage'),
                        '${number('volts', 2)} V',
                        const Color(0xFFF8F8F2),
                        Icons.electric_meter_outlined,
                      ),
                      _metric(
                        tr('已充时长', 'Elapsed'),
                        elapsed,
                        _muted,
                        Icons.schedule,
                      ),
                      _metric(
                        _data['etaSource'] == 'system'
                            ? tr('系统预计充满', 'System ETA')
                            : tr('预计充满（估算）', 'ETA (estimate)'),
                        eta,
                        _muted,
                        Icons.timelapse,
                      ),
                    ];
                    return Wrap(
                      spacing: 12,
                      runSpacing: 12,
                      children: [
                        for (final cell in cells)
                          SizedBox(width: width, child: cell),
                      ],
                    );
                  },
                ),
                const SizedBox(height: 24),
                Text(
                  tr('背屏控制', 'REAR DISPLAY'),
                  style: const TextStyle(
                    fontSize: 13,
                    color: _muted,
                    letterSpacing: 1,
                  ),
                ),
                const SizedBox(height: 12),
                _card(
                  Column(
                    children: [
                      SwitchListTile(
                        key: const ValueKey('rear-enabled'),
                        contentPadding: EdgeInsets.zero,
                        title: Text(tr('插电自动显示', 'Show when connected')),
                        subtitle: Text(
                          tr(
                            '拔线后退出充电页',
                            'Close the charging page when unplugged',
                          ),
                        ),
                        value: _enabled,
                        onChanged: _busy
                            ? null
                            : (v) => _saveControl('toggleChargingService', {
                                'enabled': v,
                              }, () => _enabled = v),
                      ),
                      const Divider(height: 24),
                      SwitchListTile(
                        key: const ValueKey('rear-always-on'),
                        contentPadding: EdgeInsets.zero,
                        title: Text(tr('充电期间常亮', 'Keep on while charging')),
                        value: _alwaysOn,
                        onChanged: _busy
                            ? null
                            : (v) => _saveControl(
                                'setChargingAlwaysOnEnabled',
                                {'enabled': v},
                                () => _alwaysOn = v,
                              ),
                      ),
                      const Divider(height: 24),
                      SwitchListTile(
                        key: const ValueKey('rear-cover-pause'),
                        contentPadding: EdgeInsets.zero,
                        title: Text(
                          tr('遮挡时关闭背屏', 'Pause rear display when covered'),
                        ),
                        subtitle: Text(
                          _coverPauseSupported
                              ? tr(
                                  '仅充电时生效，移开遮挡后自动恢复',
                                  'While charging. Resumes when uncovered.',
                                )
                              : tr(
                                  '未检测到后置接近传感器',
                                  'Rear proximity sensor unavailable',
                                ),
                        ),
                        value: _coverPauseSupported && _coverPauseEnabled,
                        onChanged: _busy || !_coverPauseSupported
                            ? null
                            : (v) => _saveControl('setRearCoverPauseEnabled', {
                                'enabled': v,
                              }, () => _coverPauseEnabled = v),
                      ),
                      const Divider(height: 24),
                      ListTile(
                        key: const ValueKey('rear-countdown'),
                        contentPadding: EdgeInsets.zero,
                        title: Text(tr('定时关闭', 'Turn off after a delay')),
                        subtitle: Text(_countdownSummary),
                        trailing: const Icon(Icons.chevron_right),
                        enabled: !_busy && _data['connected'] == true,
                        onTap: _editCountdown,
                      ),
                      const Divider(height: 24),
                      ListTile(
                        key: const ValueKey('rear-style'),
                        contentPadding: EdgeInsets.zero,
                        leading: const Icon(
                          Icons.palette_outlined,
                          color: _purple,
                        ),
                        title: Text(tr('背屏外观', 'Rear display style')),
                        subtitle: Text(
                          tr('布局与 RGB 自定义', 'Layouts and custom RGB'),
                        ),
                        trailing: const Icon(Icons.chevron_right),
                        onTap: () async {
                          await Navigator.of(context).push<void>(
                            MaterialPageRoute(
                              builder: (_) => const ChargePanelSettingsPage(),
                            ),
                          );
                          if (mounted) _refresh();
                        },
                      ),
                      const Divider(height: 24),
                      ListTile(
                        key: const ValueKey('temperature-settings'),
                        contentPadding: EdgeInsets.zero,
                        leading: const Icon(
                          Icons.thermostat,
                          color: Color(0xFFFFB86C),
                        ),
                        title: Text(tr('温度提醒', 'Temperature reminders')),
                        subtitle: Text(
                          tr(
                            '自定义阈值 · 通知与振动',
                            'Custom threshold · Notifications',
                          ),
                        ),
                        trailing: const Icon(Icons.chevron_right),
                        onTap: () async {
                          await Navigator.of(context).push<void>(
                            MaterialPageRoute(
                              builder: (_) => const TemperatureSettingsPage(),
                            ),
                          );
                          if (mounted) _refresh();
                        },
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 14),
                _card(
                  Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Row(
                        children: [
                          Icon(
                            _shizuku ? Icons.verified_outlined : Icons.link_off,
                            color: _shizuku ? _green : _purple,
                          ),
                          const SizedBox(width: 10),
                          Expanded(
                            child: Text(
                              _shizuku
                                  ? tr('Shizuku 已授权', 'Shizuku authorized')
                                  : tr(
                                      '背屏控制需要 Shizuku',
                                      'Shizuku is needed for rear control',
                                    ),
                              style: const TextStyle(
                                fontWeight: FontWeight.w600,
                              ),
                            ),
                          ),
                        ],
                      ),
                      const SizedBox(height: 8),
                      Text(
                        _shizuku
                            ? tr(
                                '授权有效，背屏自动显示由上方开关控制。',
                                'Authorized. Use the switch above to enable rear display.',
                              )
                            : tr(
                                '先启动 Shizuku，再授权本应用。前屏电池数据可直接查看。',
                                'Start Shizuku and authorize this app. Battery readings work without it.',
                              ),
                        style: const TextStyle(color: _muted, height: 1.5),
                      ),
                      if (!_shizuku)
                        Padding(
                          padding: const EdgeInsets.only(top: 12),
                          child: FilledButton(
                            onPressed: _authorize,
                            child: Text(tr('授权 / 重新检查', 'Authorize / retry')),
                          ),
                        ),
                      if (_shizuku) ...[
                        const SizedBox(height: 10),
                        Text(rearStatus, style: const TextStyle(color: _cyan)),
                        const SizedBox(height: 8),
                        Text(
                          tr(
                            'HyperOS 设置：允许锁屏显示、后台弹出界面和自启动，电量策略设为无限制。重启或清理后台后，请解锁并打开一次应用。',
                            'HyperOS: allow lock-screen display, background pop-ups and autostart; set battery use to unrestricted. After a restart or task removal, unlock and open the app once.',
                          ),
                          style: const TextStyle(color: _muted, height: 1.5),
                        ),
                        Wrap(
                          spacing: 12,
                          children: [
                            TextButton(
                              onPressed: () async {
                                await _channel.invokeMethod<void>(
                                  'openAppSettings',
                                );
                              },
                              child: Text(
                                tr('应用权限与后台设置', 'App permissions & background'),
                              ),
                            ),
                            TextButton(
                              onPressed: () async {
                                await _channel.invokeMethod<void>(
                                  'retryRearDisplay',
                                );
                                await _refresh();
                              },
                              child: Text(tr('重新检查背屏', 'Retry rear display')),
                            ),
                          ],
                        ),
                      ],
                    ],
                  ),
                ),
                const SizedBox(height: 20),
                Text(
                  tr(
                    '功率、电流按大小显示，充电状态由系统提供。\n电池侧读数不等于充电器输入功率。',
                    'Power and current show magnitude; charging state comes from Android.\nBattery readings are not charger input power.',
                  ),
                  style: const TextStyle(
                    fontSize: 12,
                    color: _muted,
                    height: 1.6,
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _RearCountdownDialog extends StatefulWidget {
  const _RearCountdownDialog({
    required this.minutes,
    required this.hasCountdown,
    required this.tr,
  });

  final int minutes;
  final bool hasCountdown;
  final String Function(String, String) tr;

  @override
  State<_RearCountdownDialog> createState() => _RearCountdownDialogState();
}

class _RearCountdownDialogState extends State<_RearCountdownDialog> {
  static const _maxMinutes = 0x7fffffff;
  late final _input = TextEditingController(text: '${widget.minutes}');

  int? get _minutes {
    final amount = int.tryParse(_input.text);
    return amount != null && amount > 0 && amount <= _maxMinutes
        ? amount
        : null;
  }

  void _step(int delta) {
    final value = ((_minutes ?? 0) + delta).clamp(1, _maxMinutes);
    final text = value.toString();
    setState(() {
      _input.value = TextEditingValue(
        text: text,
        selection: TextSelection.collapsed(offset: text.length),
      );
    });
  }

  void _confirm() {
    final minutes = _minutes;
    if (minutes != null) Navigator.of(context).pop(minutes);
  }

  @override
  void dispose() {
    _input.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final tr = widget.tr;
    final minutes = _minutes;
    return AlertDialog(
      insetPadding: const EdgeInsets.symmetric(horizontal: 24, vertical: 24),
      title: Row(
        children: [
          Expanded(child: Text(tr('定时关闭', 'Turn off after a delay'))),
          IconButton(
            tooltip: tr('关闭时间选择', 'Close time picker'),
            icon: const Icon(Icons.close),
            onPressed: () => Navigator.of(context).pop(),
          ),
        ],
      ),
      content: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(tr('时长（分钟）', 'Duration (minutes)')),
          const SizedBox(height: 8),
          Row(
            children: [
              IconButton(
                tooltip: tr('减少一分钟', 'Subtract one minute'),
                onPressed: (minutes ?? 0) > 1 ? () => _step(-1) : null,
                icon: const Icon(Icons.remove),
              ),
              Expanded(
                child: TextField(
                  key: const ValueKey('rear-countdown-minutes'),
                  controller: _input,
                  keyboardType: TextInputType.number,
                  textAlign: TextAlign.center,
                  inputFormatters: [
                    FilteringTextInputFormatter.digitsOnly,
                    LengthLimitingTextInputFormatter(10),
                  ],
                  onChanged: (_) => setState(() {}),
                ),
              ),
              IconButton(
                tooltip: tr('增加一分钟', 'Add one minute'),
                onPressed: minutes == _maxMinutes ? null : () => _step(1),
                icon: const Icon(Icons.add),
              ),
            ],
          ),
        ],
      ),
      actions: [
        if (widget.hasCountdown)
          TextButton(
            onPressed: () => Navigator.of(context).pop(0),
            child: Text(tr('取消定时', 'Cancel countdown')),
          ),
        FilledButton(
          onPressed: minutes == null ? null : _confirm,
          child: Text(tr('开始计时', 'Start countdown')),
        ),
      ],
    );
  }
}
