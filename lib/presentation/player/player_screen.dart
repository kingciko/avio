import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:media_kit/media_kit.dart';
import 'package:media_kit_video/media_kit_video.dart';
import 'package:wakelock_plus/wakelock_plus.dart';
import '../../core/brand.dart';
import '../../data/models/media_ref.dart';
import '../../data/repositories/library_repository.dart';

/// Player for movies and episodes.
///
/// Remote: right jumps 30 s forward, left 10 s back (hold to keep jumping),
/// OK plays/pauses, up moves to the icons at the top right (audio track,
/// subtitles, aspect ratio, speed, favorite), down returns to the video.
/// Touch: tap for controls, drag the seek bar.
/// The position is saved and restored automatically.
class PlayerScreen extends StatefulWidget {
  final MediaRef media;
  const PlayerScreen({super.key, required this.media});

  @override
  State<PlayerScreen> createState() => _PlayerScreenState();
}

class _PlayerScreenState extends State<PlayerScreen> {
  static const int _forwardSeconds = 30;
  static const int _backSeconds = 10;
  static const List<BoxFit> _fits = [BoxFit.contain, BoxFit.cover, BoxFit.fill];
  static const List<String> _fitLabels = ['Original', 'Zoom', 'Strecken'];

  late final Player _player = Player();
  late final VideoController _controller = VideoController(_player);
  final LibraryRepository _lib = LibraryRepository.instance;
  final List<StreamSubscription<dynamic>> _subs = [];
  final FocusNode _rootFocus = FocusNode(debugLabel: 'vod-root');
  final FocusNode _firstActionFocus = FocusNode(debugLabel: 'vod-first-action');

  bool _controls = true;
  bool _resumed = false;
  bool _playing = true;
  double _speed = 1.0;
  int _fitIndex = 0;
  Duration _pos = Duration.zero;
  Duration _dur = Duration.zero;
  double? _dragValue;
  String? _hint;
  DateTime _lastSave = DateTime.fromMillisecondsSinceEpoch(0);
  Timer? _hideTimer;
  Timer? _hintTimer;

  /// Live entries (e.g. a favorite channel) cannot be seeked or resumed.
  bool get _live => !widget.media.resumable;

  @override
  void initState() {
    super.initState();
    WakelockPlus.enable();
    _player.open(Media(widget.media.streamUrl));
    _subs.add(_player.stream.position.listen(_onPosition));
    _subs.add(_player.stream.duration.listen((d) {
      if (mounted) setState(() => _dur = d);
    }));
    _subs.add(_player.stream.playing.listen((p) {
      if (mounted) setState(() => _playing = p);
    }));
    _scheduleHide();
  }

  void _onPosition(Duration pos) {
    if (!mounted) return;
    setState(() => _pos = pos);
    if (_live) return;
    final resume = _lib.resumeSecondsFor(widget.media.key);
    if (!_resumed && resume != null) {
      _resumed = true;
      _player.seek(Duration(seconds: resume));
      _showHint('Weiter bei ${_fmt(Duration(seconds: resume))}');
      return;
    }
    final now = DateTime.now();
    if (now.difference(_lastSave) >= LibraryRepository.saveInterval) {
      _lastSave = now;
      if (pos.inSeconds > 0 && _dur.inSeconds > 0) {
        _lib.saveProgress(widget.media, pos.inSeconds, _dur.inSeconds);
      }
    }
  }

  // ---- controls visibility ----

  void _scheduleHide() {
    _hideTimer?.cancel();
    _hideTimer = Timer(const Duration(seconds: 5), () {
      if (!mounted || !_playing) return;
      setState(() => _controls = false);
      _rootFocus.requestFocus();
    });
  }

  void _showControls() {
    if (mounted) setState(() => _controls = true);
    _scheduleHide();
  }

  void _toggleControls() {
    if (_controls) {
      _hideTimer?.cancel();
      setState(() => _controls = false);
      _rootFocus.requestFocus();
    } else {
      _showControls();
    }
  }

  void _showHint(String text) {
    _hintTimer?.cancel();
    if (mounted) setState(() => _hint = text);
    _hintTimer = Timer(const Duration(milliseconds: 1200), () {
      if (mounted) setState(() => _hint = null);
    });
  }

  // ---- transport ----

  void _seekBy(int seconds) {
    if (_live) return;
    var target = _pos + Duration(seconds: seconds);
    if (target < Duration.zero) target = Duration.zero;
    if (_dur > Duration.zero && target > _dur) target = _dur;
    _player.seek(target);
    setState(() => _pos = target);
    _showHint(seconds > 0 ? '+$seconds s' : '$seconds s');
    _showControls();
  }

  void _playPause() {
    _player.playOrPause();
    _showControls();
  }

  void _cycleFit() {
    setState(() => _fitIndex = (_fitIndex + 1) % _fits.length);
    _showHint(_fitLabels[_fitIndex]);
    _showControls();
  }

  String _fmt(Duration d) {
    final h = d.inHours, m = d.inMinutes % 60, s = d.inSeconds % 60;
    final mm = m.toString().padLeft(2, '0'), ss = s.toString().padLeft(2, '0');
    return h > 0 ? '$h:$mm:$ss' : '$mm:$ss';
  }

  // ---- remote keys ----

  KeyEventResult _onKey(FocusNode node, KeyEvent event) {
    if (event is KeyUpEvent) return KeyEventResult.ignored;
    final key = event.logicalKey;
    final repeat = event is KeyRepeatEvent;

    if (!_rootFocus.hasPrimaryFocus) {
      // An icon at the top is focused: down returns to the video.
      if (key == LogicalKeyboardKey.arrowDown && !repeat) {
        _rootFocus.requestFocus();
        _showControls();
        return KeyEventResult.handled;
      }
      return KeyEventResult.ignored;
    }

    if (key == LogicalKeyboardKey.arrowRight || key == LogicalKeyboardKey.mediaFastForward) {
      _seekBy(_forwardSeconds);
      return KeyEventResult.handled;
    }
    if (key == LogicalKeyboardKey.arrowLeft || key == LogicalKeyboardKey.mediaRewind) {
      _seekBy(-_backSeconds);
      return KeyEventResult.handled;
    }
    if (repeat) return KeyEventResult.ignored;
    if (key == LogicalKeyboardKey.select ||
        key == LogicalKeyboardKey.enter ||
        key == LogicalKeyboardKey.numpadEnter ||
        key == LogicalKeyboardKey.gameButtonA ||
        key == LogicalKeyboardKey.mediaPlayPause) {
      _playPause();
      return KeyEventResult.handled;
    }
    if (key == LogicalKeyboardKey.arrowUp) {
      _showControls();
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted && _firstActionFocus.context != null) _firstActionFocus.requestFocus();
      });
      return KeyEventResult.handled;
    }
    if (key == LogicalKeyboardKey.arrowDown) {
      _toggleControls();
      return KeyEventResult.handled;
    }
    return KeyEventResult.ignored;
  }

  // ---- track / speed sheets ----

  void _pickAudio() {
    final tracks = _player.state.tracks.audio;
    final currentId = _player.state.track.audio.id;
    _showSheet(
      title: 'Tonspur',
      items: [
        for (final t in tracks)
          _SheetItem(
            label: _trackLabel(t.id, t.title, t.language),
            selected: t.id == currentId,
            onTap: () => _player.setAudioTrack(t),
          ),
      ],
    );
  }

  void _pickSubtitle() {
    final tracks = _player.state.tracks.subtitle;
    final currentId = _player.state.track.subtitle.id;
    _showSheet(
      title: 'Untertitel',
      items: [
        for (final t in tracks)
          _SheetItem(
            label: _trackLabel(t.id, t.title, t.language),
            selected: t.id == currentId,
            onTap: () => _player.setSubtitleTrack(t),
          ),
      ],
    );
  }

  void _pickSpeed() {
    _showSheet(
      title: 'Geschwindigkeit',
      items: [
        for (final r in const [0.5, 0.75, 1.0, 1.25, 1.5, 2.0])
          _SheetItem(
            label: '${r}x',
            selected: _speed == r,
            onTap: () {
              _player.setRate(r);
              setState(() => _speed = r);
            },
          ),
      ],
    );
  }

  String _trackLabel(String id, String? title, String? language) {
    if (id == 'auto') return 'Automatisch';
    if (id == 'no') return 'Aus';
    final parts = <String>[];
    if (title != null && title.isNotEmpty) parts.add(title);
    if (language != null && language.isNotEmpty) parts.add(language.toUpperCase());
    return parts.isEmpty ? 'Spur $id' : parts.join(' · ');
  }

  void _showSheet({required String title, required List<_SheetItem> items}) {
    _hideTimer?.cancel();
    showModalBottomSheet<void>(
      context: context,
      backgroundColor: Azeyn.surfaceElevated,
      showDragHandle: true,
      builder: (ctx) => SafeArea(
        child: ListView(
          shrinkWrap: true,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 0, 20, 8),
              child: Text(title,
                  style: const TextStyle(fontSize: 16, fontWeight: FontWeight.bold)),
            ),
            for (final it in items)
              ListTile(
                autofocus: it.selected,
                title: Text(it.label),
                trailing: it.selected ? const Icon(Icons.check, color: Azeyn.cyan) : null,
                onTap: () {
                  it.onTap();
                  Navigator.pop(ctx);
                },
              ),
          ],
        ),
      ),
    ).whenComplete(() {
      if (!mounted) return;
      _rootFocus.requestFocus();
      _showControls();
    });
  }

  @override
  void dispose() {
    if (!_live && _pos.inSeconds > 0 && _dur.inSeconds > 0) {
      _lib.saveProgress(widget.media, _pos.inSeconds, _dur.inSeconds);
    }
    _hideTimer?.cancel();
    _hintTimer?.cancel();
    for (final s in _subs) {
      s.cancel();
    }
    _rootFocus.dispose();
    _firstActionFocus.dispose();
    WakelockPlus.disable();
    _player.dispose();
    super.dispose();
  }

  // ---- UI ----

  @override
  Widget build(BuildContext context) {
    final hint = _hint;
    return Scaffold(
      backgroundColor: Colors.black,
      body: Focus(
        focusNode: _rootFocus,
        autofocus: true,
        onKeyEvent: _onKey,
        child: Stack(
          fit: StackFit.expand,
          children: [
            GestureDetector(
              behavior: HitTestBehavior.opaque,
              onTap: _toggleControls,
              child: Center(
                child: Video(
                  controller: _controller,
                  fit: _fits[_fitIndex],
                  controls: NoVideoControls,
                ),
              ),
            ),
            if (_controls) _buildTopBar(context),
            if (_controls && !_live) _buildCenterButtons(),
            if (_controls && !_live)
              Positioned(left: 0, right: 0, bottom: 0, child: _buildSeekBar(context)),
            if (hint != null)
              Align(
                alignment: const Alignment(0, -0.35),
                child: Container(
                  padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 10),
                  decoration: BoxDecoration(
                    color: Colors.black.withValues(alpha: 0.7),
                    borderRadius: BorderRadius.circular(Azeyn.radiusButton),
                  ),
                  child: Text(hint,
                      style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w700)),
                ),
              ),
          ],
        ),
      ),
    );
  }

  Widget _buildTopBar(BuildContext context) {
    return Positioned(
      left: 0,
      right: 0,
      top: 0,
      child: Container(
        decoration: BoxDecoration(
          gradient: LinearGradient(
            begin: Alignment.topCenter,
            end: Alignment.bottomCenter,
            colors: [Colors.black.withValues(alpha: 0.75), Colors.transparent],
          ),
        ),
        child: SafeArea(
          bottom: false,
          child: Padding(
            padding: const EdgeInsets.fromLTRB(8, 6, 12, 22),
            child: Row(
              children: [
                _ActionIcon(
                  icon: Icons.arrow_back,
                  tooltip: 'Zurück',
                  onTap: () => Navigator.of(context).pop(),
                ),
                const SizedBox(width: 8),
                Expanded(
                  child: Text(widget.media.name,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w600)),
                ),
                _ActionIcon(
                  focusNode: _firstActionFocus,
                  icon: Icons.audiotrack,
                  tooltip: 'Tonspur',
                  onTap: _pickAudio,
                ),
                _ActionIcon(
                  icon: Icons.subtitles,
                  tooltip: 'Untertitel',
                  onTap: _pickSubtitle,
                ),
                _ActionIcon(
                  icon: Icons.aspect_ratio,
                  tooltip: 'Seitenverhältnis',
                  onTap: _cycleFit,
                ),
                if (!_live)
                  _ActionIcon(
                    icon: Icons.speed,
                    tooltip: 'Geschwindigkeit',
                    onTap: _pickSpeed,
                  ),
                ListenableBuilder(
                  listenable: _lib,
                  builder: (context, _) {
                    final fav = _lib.isFavorite(widget.media.key);
                    return _ActionIcon(
                      icon: fav ? Icons.favorite : Icons.favorite_border,
                      tooltip: 'Favorit',
                      color: fav ? Azeyn.error : null,
                      onTap: () {
                        _lib.toggleFavorite(widget.media);
                        _showControls();
                      },
                    );
                  },
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }

  /// Touch-only transport buttons; the remote uses the D-pad directly.
  Widget _buildCenterButtons() {
    return Center(
      child: ExcludeFocus(
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            _RoundButton(icon: Icons.replay_10, onTap: () => _seekBy(-_backSeconds)),
            const SizedBox(width: 28),
            _RoundButton(
              icon: _playing ? Icons.pause : Icons.play_arrow,
              big: true,
              onTap: _playPause,
            ),
            const SizedBox(width: 28),
            _RoundButton(icon: Icons.forward_30, onTap: () => _seekBy(_forwardSeconds)),
          ],
        ),
      ),
    );
  }

  Widget _buildSeekBar(BuildContext context) {
    final maxMs = _dur.inMilliseconds.toDouble();
    final max = maxMs <= 0 ? 1.0 : maxMs;
    final value = (_dragValue ?? _pos.inMilliseconds.toDouble()).clamp(0.0, max).toDouble();
    return Container(
      decoration: BoxDecoration(
        gradient: LinearGradient(
          begin: Alignment.bottomCenter,
          end: Alignment.topCenter,
          colors: [Colors.black.withValues(alpha: 0.85), Colors.transparent],
        ),
      ),
      child: SafeArea(
        top: false,
        child: Padding(
          padding: const EdgeInsets.fromLTRB(20, 30, 20, 16),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              ExcludeFocus(
                child: SliderTheme(
                  data: SliderTheme.of(context).copyWith(
                    activeTrackColor: Azeyn.cyan,
                    thumbColor: Azeyn.cyan,
                    inactiveTrackColor: Colors.white24,
                    overlayShape: const RoundSliderOverlayShape(overlayRadius: 14),
                  ),
                  child: Slider(
                    min: 0,
                    max: max,
                    value: value,
                    onChanged: (v) => setState(() => _dragValue = v),
                    onChangeEnd: (v) {
                      _player.seek(Duration(milliseconds: v.toInt()));
                      setState(() => _dragValue = null);
                      _scheduleHide();
                    },
                  ),
                ),
              ),
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: 12),
                child: Row(
                  children: [
                    Text(_fmt(_pos), style: const TextStyle(fontSize: 14)),
                    const Spacer(),
                    const Text('◀ 10 s      30 s ▶',
                        style: TextStyle(fontSize: 12, color: Azeyn.textSecondary)),
                    const Spacer(),
                    Text(_fmt(_dur),
                        style: const TextStyle(fontSize: 14, color: Azeyn.textSecondary)),
                  ],
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _SheetItem {
  final String label;
  final bool selected;
  final VoidCallback onTap;
  const _SheetItem({required this.label, required this.selected, required this.onTap});
}

/// Icon button with a clearly visible focus state for the remote.
class _ActionIcon extends StatefulWidget {
  final IconData icon;
  final String tooltip;
  final VoidCallback onTap;
  final FocusNode? focusNode;
  final Color? color;
  const _ActionIcon({
    required this.icon,
    required this.tooltip,
    required this.onTap,
    this.focusNode,
    this.color,
  });

  @override
  State<_ActionIcon> createState() => _ActionIconState();
}

class _ActionIconState extends State<_ActionIcon> {
  bool _focused = false;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 3),
      child: Tooltip(
        message: widget.tooltip,
        child: InkWell(
          focusNode: widget.focusNode,
          onTap: widget.onTap,
          onFocusChange: (f) => setState(() => _focused = f),
          customBorder: const CircleBorder(),
          child: Container(
            width: 46,
            height: 46,
            decoration: BoxDecoration(
              shape: BoxShape.circle,
              color: _focused ? Azeyn.violet : Colors.black.withValues(alpha: 0.35),
            ),
            child: Icon(widget.icon, size: 24, color: widget.color ?? Colors.white),
          ),
        ),
      ),
    );
  }
}

class _RoundButton extends StatelessWidget {
  final IconData icon;
  final VoidCallback onTap;
  final bool big;
  const _RoundButton({required this.icon, required this.onTap, this.big = false});

  @override
  Widget build(BuildContext context) {
    final size = big ? 68.0 : 52.0;
    return InkWell(
      onTap: onTap,
      customBorder: const CircleBorder(),
      child: Container(
        width: size,
        height: size,
        decoration: BoxDecoration(
          shape: BoxShape.circle,
          color: Colors.black.withValues(alpha: 0.45),
        ),
        child: Icon(icon, size: big ? 38 : 28, color: Colors.white),
      ),
    );
  }
}
