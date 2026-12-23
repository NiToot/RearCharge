import 'dart:async';
import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

enum RearControlMode {
  shizuku('Shizuku'),
  root('Root'),
  lsp('LSPosed');

  const RearControlMode(this.label);
  final String label;
}

/// The platform owns the saved mode. Querying status must never request access.
class RearControl extends ChangeNotifier {
  RearControl(this._channel);
  final MethodChannel _channel;
  RearControlMode mode = RearControlMode.shizuku;
  bool connected = false, authorized = false;
  String? error;
  bool _disposed = false, _reading = false, _selecting = false, _busy = false;
  bool get busy => _selecting || _busy;
  int _revision = 0;

  Future<Map<String, Object?>> _request([RearControlMode? target]) async {
    final response = await _channel
        .invokeMapMethod<String, Object?>(
          target == null ? 'getControlState' : 'selectControlMode',
          target == null ? null : {'mode': target.name},
        )
        .timeout(Duration(seconds: target == null ? 2 : 90));
    if (response == null) throw StateError('Missing control state');
    return response;
  }

  void _update(Map<String, Object?> state) {
    mode = RearControlMode.values.byName(state['mode'] as String);
    authorized = state['authorized'] == true;
    connected = authorized && state['connected'] == true;
    _busy = state['busy'] == true;
    error = connected ? null : state['error'] as String?;
  }

  Future<void> refresh() async {
    if (_disposed || _reading || _selecting) return;
    _reading = true;
    final revision = _revision;
    try {
      final state = await _request();
      if (_disposed || revision != _revision) return;
      _update(state);
    } catch (_) {
      if (_disposed || revision != _revision) return;
      connected = authorized = _busy = false;
      error = 'connection_failed';
    } finally {
      _reading = false;
    }
    notifyListeners();
  }

  /// Returns the error for the selected candidate, separately from the
  /// currently active mode's status. Only invoked by an explicit button tap.
  Future<String?> select(RearControlMode target) async {
    if (_disposed || busy) return 'busy';
    _revision++;
    _selecting = true;
    notifyListeners();
    try {
      final state = await _request(target);
      if (_disposed) return 'connection_failed';
      _update(state);
      if (state['ok'] == true && mode == target && connected) return null;
      final issue = state['error'] as String? ?? 'connection_failed';
      if (mode != target) error = null;
      return issue;
    } on TimeoutException {
      return 'timeout';
    } on PlatformException catch (e) {
      return e.code;
    } catch (_) {
      return 'connection_failed';
    } finally {
      _selecting = false;
      if (!_disposed) notifyListeners();
    }
  }

  @override
  void dispose() {
    _disposed = true;
    super.dispose();
  }
}
