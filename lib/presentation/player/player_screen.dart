import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:media_kit/media_kit.dart';
import 'package:media_kit_video/media_kit_video.dart';
import 'package:wakelock_plus/wakelock_plus.dart';
import '../../core/brand.dart';
import '../../data/models/channel.dart';
import '../../data/models/media_ref.dart';
import '../../data/repositories/library_repository.dart';
import '../../data/sources/epg_provider.dart';
import 'epg_overlay.dart';

/// Full-screen player (media_kit / libmpv/VLC core) with a full control bar:
/// play/pause, seekbar, ±10s, audio & subtitle tracks, aspect ratio, speed and
/// fullscreen. Live streams hide the seekbar. Keeps favorites, resume and the
/// EPG now/next overlay for live TV.
class PlayerScreen extends StatefulWidget {
  final MediaRef media;
  final EpgProvider? epg;
  final Channel? liveChannel;
  const PlayerScreen({super.key, required this.media, this.epg, this.liveChannel});

  @override
  State<PlayerScreen> createState() => _PlayerScreenState();
}

class _PlayerScreenState extends State<PlayerScreen> {
  late final Player _player = Player();
  late final VideoController _controller = VideoController(_player);
  final _lib = LibraryRepository.instance;
  final _subs = <StreamSubscription>[];

  bool _controls = true;
  bool _resumed = false;
  bool _immersive = false;
  double _speed = 1.0;
  BoxFit _fit = BoxFit.contain;
  Duration _pos = Duration.zero;
  Duration _dur = Duration.zero;
  bool _playing = true;
  double? _dragValue;
  DateTime _lastSave = DateTime.fromMillisecondsSinceEpoch(0);
  Timer? _hideTimer;

  bool get _live => !widget.media.resumable;

  @override
  void initState() {
    super.initState();
    WakelockPlus.enable();
    _player.open(Media(widget.media.streamUrl));
    _subs.add(_player.stream.position.listen(_onPosition));
    _subs.add(_player.stream.duration.listen((d) => setState(() => _dur = d)));
    _subs.add(_player.stream.playing.listen((p) => setState(() => _playing = p)));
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

  void _scheduleHide() {
    _hideTimer?.cancel();
    _hideTimer = Timer(const Duration(seconds: 5), () {
      if (mounted && _playing) setState(() => _controls = false);
    });
  }

  void _toggleControls() {
    setState(() => _controls = !_controls);
    if (_controls) _scheduleHide();
  }

  void _seekBy(int seconds) {
    final target = _pos + Duration(seconds: seconds);
    _player.seek(target < Duration.zero ? Duration.zero : target);
    _scheduleHide();
  }

  void _toggleFullscreen() {
    setState(() => _immersive = !_immersive);
    SystemChrome.setEnabledSystemUIMode(
      _immersive ? SystemUiMode.immersiveSticky : SystemUiMode.edgeToEdge);
  }

  String _fmt(Duration d) {
    final h = d.inHours, m = d.inMinutes % 60, s = d.inSeconds % 60;
    final mm = m.toString().padLeft(2, '0'), ss = s.toString().padLeft(2, '0');
    return h > 0 ? '$h:$mm:$ss' : '$mm:$ss';
  }

  @override
  void dispose() {
    if (!_live && _pos.inSeconds > 0 && _dur.inSeconds > 0) {
      _lib.saveProgress(widget.media, _pos.inSeconds, _dur.inSeconds);
    }
    _hideTimer?.cancel();
    for (final s in _subs) {
      s.cancel();
    }
    SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge);
    WakelockPlus.disable();
    _player.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: Colors.black,
      body: GestureDetector(
        onTap: _toggleControls,
        child: Stack(
          fit: StackFit.expand,
          children: [
            Center(child: Video(controller: _controller, fit: _fit, controls: NoVideoControls)),
            if (_controls) _buildControls(context),
          ],
        ),
      ),
    );
  }

  Widget _buildControls(BuildContext context) {
    final maxMs = _dur.inMilliseconds.toDouble();
    final value = (_dragValue ?? _pos.inMilliseconds.toDouble()).clamp(0, maxMs <= 0 ? 1 : maxMs);
    return Container(
      decoration: BoxDecoration(
        gradient: LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: [Colors.black.withValues(alpha: 0.55), Colors.transparent, Colors.black.withValues(alpha: 0.75)],
          stops: const [0, 0.4, 1],
        ),
      ),
      child: SafeArea(
        child: Column(
          children: [
            // Top bar
            Row(
              children: [
                IconButton(
                  icon: const Icon(Icons.arrow_back),
                  onPressed: () => Navigator.of(context).pop(),
                ),
                Expanded(
                  child: Text(widget.media.name,
                      maxLines: 1, overflow: TextOverflow.ellipsis,
                      style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600)),
                ),
                _FavoriteButton(media: widget.media),
                if (_hasTracks(TrackKind.subtitle))
                  IconButton(icon: const Icon(Icons.closed_caption_outlined), onPressed: _pickSubtitle),
                PopupMenuButton<String>(
                  icon: const Icon(Icons.settings_outlined),
                  color: Azeyn.surfaceElevated,
                  onSelected: _onSettings,
                  itemBuilder: (_) => [
                    const PopupMenuItem(value: 'speed', child: Text('Geschwindigkeit')),
                    const PopupMenuItem(value: 'aspect', child: Text('Seitenverhältnis')),
                  ],
                ),
              ],
            ),
            const Spacer(),
            // Center transport
            Row(
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                if (!_live)
                  _RoundBtn(icon: Icons.replay_10, onTap: () => _seekBy(-10)),
                const SizedBox(width: 28),
                _RoundBtn(
                  icon: _playing ? Icons.pause : Icons.play_arrow,
                  big: true,
                  onTap: () { _player.playOrPause(); _scheduleHide(); },
                ),
                const SizedBox(width: 28),
                if (!_live)
                  _RoundBtn(icon: Icons.forward_10, onTap: () => _seekBy(10)),
              ],
            ),
            const Spacer(),
            // Bottom: live overlay OR seekbar
            if (_live && widget.epg != null && widget.liveChannel != null)
              EpgOverlay(channel: widget.liveChannel!, provider: widget.epg!)
            else if (!_live) ...[
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: 12),
                child: Row(
                  children: [
                    Text(_fmt(_pos), style: const TextStyle(fontSize: 12, color: Azeyn.textSecondary)),
                    Expanded(
                      child: SliderTheme(
                        data: SliderTheme.of(context).copyWith(
                          activeTrackColor: Azeyn.cyan,
                          thumbColor: Azeyn.cyan,
                          inactiveTrackColor: Colors.white24,
                          overlayShape: const RoundSliderOverlayShape(overlayRadius: 14),
                        ),
                        child: Slider(
                          min: 0,
                          max: maxMs <= 0 ? 1 : maxMs,
                          value: value.toDouble(),
                          onChanged: (v) => setState(() => _dragValue = v),
                          onChangeEnd: (v) {
                            _player.seek(Duration(milliseconds: v.toInt()));
                            setState(() => _dragValue = null);
                            _scheduleHide();
                          },
                        ),
                      ),
                    ),
                    Text(_fmt(_dur), style: const TextStyle(fontSize: 12, color: Azeyn.textSecondary)),
                  ],
                ),
              ),
            ],
            // Control chips
            SingleChildScrollView(
              scrollDirection: Axis.horizontal,
              padding: const EdgeInsets.fromLTRB(12, 4, 12, 10),
              child: Row(
                children: [
                  if (_hasTracks(TrackKind.audio))
                    _Chip(icon: Icons.volume_up, label: 'Audio', onTap: _pickAudio),
                  if (_hasTracks(TrackKind.subtitle))
                    _Chip(icon: Icons.subtitles, label: 'Untertitel', onTap: _pickSubtitle),
                  _Chip(icon: Icons.aspect_ratio, label: 'Seitenverhältnis', onTap: _toggleAspect),
                  _Chip(icon: Icons.speed, label: '${_speed}x', onTap: _pickSpeed),
                  _Chip(
                    icon: _immersive ? Icons.fullscreen_exit : Icons.fullscreen,
                    label: 'Vollbild',
                    onTap: _toggleFullscreen,
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }

  // ---- tracks ----
  bool _hasTracks(TrackKind kind) {
    final tracks = kind == TrackKind.audio
        ? _player.state.tracks.audio
        : _player.state.tracks.subtitle;
    return tracks.length > 1;
  }

  void _pickAudio() {
    final tracks = _player.state.tracks.audio;
    _showTrackSheet(
      title: 'Audiospur',
      items: tracks.map((t) => _TrackItem(
            label: t.title ?? t.language ?? t.id,
            selected: _player.state.track.audio.id == t.id,
            onTap: () => _player.setAudioTrack(t),
          )).toList(),
    );
  }

  void _pickSubtitle() {
    final tracks = _player.state.tracks.subtitle;
    _showTrackSheet(
      title: 'Untertitel',
      items: tracks.map((t) => _TrackItem(
            label: t.id == 'no' ? 'Aus' : (t.title ?? t.language ?? t.id),
            selected: _player.state.track.subtitle.id == t.id,
            onTap: () => _player.setSubtitleTrack(t),
          )).toList(),
    );
  }

  void _pickSpeed() {
    _showTrackSheet(
      title: 'Geschwindigkeit',
      items: [0.5, 0.75, 1.0, 1.25, 1.5, 2.0].map((r) => _TrackItem(
            label: '${r}x',
            selected: _speed == r,
            onTap: () { _player.setRate(r); setState(() => _speed = r); },
          )).toList(),
    );
  }

  void _toggleAspect() {
    setState(() => _fit = _fit == BoxFit.contain ? BoxFit.cover : BoxFit.contain);
    _scheduleHide();
  }

  void _onSettings(String v) {
    if (v == 'speed') _pickSpeed();
    if (v == 'aspect') _toggleAspect();
  }

  void _showTrackSheet({required String title, required List<_TrackItem> items}) {
    _hideTimer?.cancel();
    showModalBottomSheet<void>(
      context: context,
      backgroundColor: Azeyn.surfaceElevated,
      showDragHandle: true,
      builder: (ctx) => SafeArea(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 0, 20, 8),
              child: Text(title, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.bold)),
            ),
            ...items.map((it) => ListTile(
                  title: Text(it.label),
                  trailing: it.selected ? const Icon(Icons.check, color: Azeyn.cyan) : null,
                  onTap: () { it.onTap(); Navigator.pop(ctx); setState(() {}); },
                )),
          ],
        ),
      ),
    ).whenComplete(_scheduleHide);
  }
}

enum TrackKind { audio, subtitle }

class _TrackItem {
  final String label;
  final bool selected;
  final VoidCallback onTap;
  _TrackItem({required this.label, required this.selected, required this.onTap});
}

class _RoundBtn extends StatelessWidget {
  final IconData icon;
  final VoidCallback onTap;
  final bool big;
  const _RoundBtn({required this.icon, required this.onTap, this.big = false});
  @override
  Widget build(BuildContext context) {
    final size = big ? 64.0 : 48.0;
    return InkWell(
      onTap: onTap,
      customBorder: const CircleBorder(),
      child: Container(
        width: size, height: size,
        decoration: BoxDecoration(
          shape: BoxShape.circle,
          color: Colors.white.withValues(alpha: 0.12),
          border: big ? Border.all(color: Azeyn.cyan.withValues(alpha: 0.5), width: 2) : null,
        ),
        child: Icon(icon, size: big ? 36 : 24, color: Colors.white),
      ),
    );
  }
}

class _Chip extends StatelessWidget {
  final IconData icon;
  final String label;
  final VoidCallback onTap;
  const _Chip({required this.icon, required this.label, required this.onTap});
  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(right: 8),
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(12),
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
          decoration: BoxDecoration(
            color: Azeyn.surface.withValues(alpha: 0.8),
            borderRadius: BorderRadius.circular(12),
            border: Border.all(color: Colors.white.withValues(alpha: 0.1)),
          ),
          child: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              Icon(icon, size: 16, color: Azeyn.cyan),
              const SizedBox(width: 6),
              Text(label, style: const TextStyle(fontSize: 12)),
            ],
          ),
        ),
      ),
    );
  }
}

class _FavoriteButton extends StatelessWidget {
  final MediaRef media;
  const _FavoriteButton({required this.media});
  @override
  Widget build(BuildContext context) {
    final lib = LibraryRepository.instance;
    return ListenableBuilder(
      listenable: lib,
      builder: (context, _) {
        final fav = lib.isFavorite(media.key);
        return IconButton(
          icon: Icon(fav ? Icons.favorite : Icons.favorite_border,
              color: fav ? Azeyn.error : Colors.white),
          onPressed: () => lib.toggleFavorite(media),
        );
      },
    );
  }
}
