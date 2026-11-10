import 'dart:async';
import 'dart:math' as math;
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:media_kit/media_kit.dart';
import 'package:media_kit_video/media_kit_video.dart';
import 'package:wakelock_plus/wakelock_plus.dart';
import '../../core/brand.dart';
import '../../data/models/category.dart';
import '../../data/models/channel.dart';
import '../../data/models/epg_entry.dart';
import '../../data/models/media_ref.dart';
import '../../data/repositories/iptv_repository.dart';
import '../../data/repositories/library_repository.dart';
import '../../data/sources/epg_provider.dart';

const String _allGroupsId = '__all__';

/// Live TV player that behaves like a set-top box.
///
/// Remote: up/down zaps, OK shows the info bar, left/right reaches the buttons
/// at the top right (audio track, aspect ratio, favorite). Back opens the
/// channel list; left inside the list opens the groups, and moving over a group
/// shows its channels straight away. Back with the list open leaves the player.
/// Touch: tap for the info bar, swipe up/down to zap.
class LivePlayerScreen extends StatefulWidget {
  final List<Channel> channels;
  final int index;
  final EpgProvider? epg;

  /// Needed for browsing other groups from the channel list. Optional.
  final IptvRepository? repo;

  /// Group the [channels] belong to (null = all channels).
  final Category? category;

  const LivePlayerScreen({
    super.key,
    required this.channels,
    required this.index,
    this.epg,
    this.repo,
    this.category,
  });

  @override
  State<LivePlayerScreen> createState() => _LivePlayerScreenState();
}

class _LivePlayerScreenState extends State<LivePlayerScreen> {
  static const double _rowExtent = 60;
  static const List<BoxFit> _fits = [BoxFit.contain, BoxFit.cover, BoxFit.fill];
  static const List<String> _fitLabels = ['Original', 'Zoom', 'Strecken'];

  late final Player _player = Player();
  late final VideoController _controller = VideoController(_player);
  final List<StreamSubscription<dynamic>> _subs = [];

  // What is playing.
  late List<Channel> _channels = widget.channels;
  late int _index = widget.index.clamp(0, widget.channels.length - 1).toInt();
  late String _playGroupId = widget.category?.id ?? _allGroupsId;
  Future<List<EpgEntry>>? _guide;
  int? _videoWidth;
  int? _videoHeight;
  int _fitIndex = 0;

  // Info bar.
  bool _infoVisible = true;
  Timer? _infoTimer;
  final FocusNode _rootFocus = FocusNode(debugLabel: 'live-root');
  final FocusNode _firstButtonFocus = FocusNode(debugLabel: 'live-first-button');

  // Channel list overlay.
  bool _listOpen = false;
  bool _groupsOpen = false;
  bool _focusInGroups = false;
  late List<Channel> _listChannels = widget.channels;
  late String _listGroupId = widget.category?.id ?? _allGroupsId;
  List<Category> _groups = const [];
  int _listFocusIndex = 0;
  int _browseToken = 0;
  ScrollController _channelScroll = ScrollController();
  ScrollController _groupScroll = ScrollController();
  final FocusNode _channelTargetFocus = FocusNode(debugLabel: 'live-list-target');
  final FocusNode _groupTargetFocus = FocusNode(debugLabel: 'live-group-target');

  Channel get _current => _channels[_index];

  @override
  void initState() {
    super.initState();
    WakelockPlus.enable();
    _subs.add(_player.stream.width.listen((w) {
      if (mounted) setState(() => _videoWidth = w);
    }));
    _subs.add(_player.stream.height.listen((h) {
      if (mounted) setState(() => _videoHeight = h);
    }));
    _loadGroups();
    _startCurrent();
  }

  Future<void> _loadGroups() async {
    final repo = widget.repo;
    if (repo == null) return;
    try {
      final cats = await repo.categories();
      if (!mounted) return;
      setState(() {
        _groups = [const Category(id: _allGroupsId, name: 'Alle Sender'), ...cats];
      });
    } catch (_) {
      // Groups stay empty; the channel list still works.
    }
  }

  // ---- playback ----

  void _startCurrent() {
    final c = _current;
    _player.open(Media(c.streamUrl));
    _videoWidth = null;
    _videoHeight = null;
    _guide = widget.epg?.around(c);
    _showInfo();
  }

  void _zap(int delta) {
    final n = _channels.length;
    if (n < 2) {
      _showInfo();
      return;
    }
    setState(() => _index = ((_index + delta) % n + n) % n);
    _startCurrent();
  }

  // ---- info bar ----

  void _showInfo() {
    _infoTimer?.cancel();
    if (mounted) setState(() => _infoVisible = true);
    _infoTimer = Timer(const Duration(seconds: 6), _hideInfo);
  }

  void _hideInfo() {
    _infoTimer?.cancel();
    if (!mounted) return;
    setState(() => _infoVisible = false);
    if (!_listOpen) _rootFocus.requestFocus();
  }

  void _toggleInfo() {
    if (_infoVisible) {
      _hideInfo();
    } else {
      _showInfo();
    }
  }

  void _focusButtons() {
    _showInfo();
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted && _firstButtonFocus.context != null) _firstButtonFocus.requestFocus();
    });
  }

  void _cycleFit() {
    setState(() => _fitIndex = (_fitIndex + 1) % _fits.length);
    _showInfo();
  }

  void _pickAudio() {
    _infoTimer?.cancel();
    final tracks = _player.state.tracks.audio;
    final currentId = _player.state.track.audio.id;
    showModalBottomSheet<void>(
      context: context,
      backgroundColor: Azeyn.surfaceElevated,
      showDragHandle: true,
      builder: (ctx) => SafeArea(
        child: ListView(
          shrinkWrap: true,
          children: [
            const Padding(
              padding: EdgeInsets.fromLTRB(20, 0, 20, 8),
              child: Text('Tonspur', style: TextStyle(fontSize: 16, fontWeight: FontWeight.bold)),
            ),
            for (final t in tracks)
              ListTile(
                autofocus: t.id == currentId,
                title: Text(_audioLabel(t)),
                trailing: t.id == currentId ? const Icon(Icons.check, color: Azeyn.cyan) : null,
                onTap: () {
                  _player.setAudioTrack(t);
                  Navigator.pop(ctx);
                },
              ),
          ],
        ),
      ),
    ).whenComplete(() {
      if (!mounted) return;
      _rootFocus.requestFocus();
      _showInfo();
    });
  }

  String _audioLabel(AudioTrack t) {
    if (t.id == 'auto') return 'Automatisch';
    if (t.id == 'no') return 'Aus';
    final parts = <String>[];
    final title = t.title;
    final language = t.language;
    if (title != null && title.isNotEmpty) parts.add(title);
    if (language != null && language.isNotEmpty) parts.add(language.toUpperCase());
    return parts.isEmpty ? 'Spur ${t.id}' : parts.join(' · ');
  }

  String? get _qualityLabel {
    final h = _videoHeight;
    final w = _videoWidth;
    if (h == null || w == null || h <= 0 || w <= 0) return null;
    final String tier;
    if (h >= 2160) {
      tier = '4K';
    } else if (h >= 1080) {
      tier = 'FHD';
    } else if (h >= 720) {
      tier = 'HD';
    } else {
      tier = 'SD';
    }
    return '$tier · $w×$h';
  }

  // ---- channel list overlay ----

  void _openList() {
    _infoTimer?.cancel();
    final old = _channelScroll;
    _channelScroll = ScrollController(
      initialScrollOffset: math.max(0, _index - 3) * _rowExtent,
    );
    WidgetsBinding.instance.addPostFrameCallback((_) => old.dispose());
    setState(() {
      _infoVisible = false;
      _listOpen = true;
      _groupsOpen = false;
      _focusInGroups = false;
      _listChannels = _channels;
      _listGroupId = _playGroupId;
      _listFocusIndex = _index;
    });
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted && _channelTargetFocus.context != null) _channelTargetFocus.requestFocus();
    });
  }

  void _closeList() {
    setState(() {
      _listOpen = false;
      _groupsOpen = false;
      _focusInGroups = false;
    });
    _rootFocus.requestFocus();
  }

  void _showGroups() {
    if (_groups.isEmpty) return;
    final selected = _groups.indexWhere((g) => g.id == _listGroupId);
    final old = _groupScroll;
    _groupScroll = ScrollController(
      initialScrollOffset: math.max(0, selected - 3) * _rowExtent,
    );
    WidgetsBinding.instance.addPostFrameCallback((_) => old.dispose());
    setState(() => _groupsOpen = true);
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted && _groupTargetFocus.context != null) _groupTargetFocus.requestFocus();
    });
  }

  Future<void> _browseGroup(Category group) async {
    final repo = widget.repo;
    if (repo == null || group.id == _listGroupId) return;
    final token = ++_browseToken;
    setState(() => _listGroupId = group.id);
    try {
      final channels =
          await repo.channels(categoryId: group.id == _allGroupsId ? null : group.id);
      if (!mounted || token != _browseToken) return;
      setState(() {
        _listChannels = channels;
        _listFocusIndex = 0;
      });
      if (_channelScroll.hasClients) _channelScroll.jumpTo(0);
    } catch (_) {
      // Keep the previous list on failure.
    }
  }

  void _playFromList(int i) {
    setState(() {
      _channels = _listChannels;
      _index = i;
      _playGroupId = _listGroupId;
    });
    _closeList();
    _startCurrent();
  }

  // ---- remote keys ----

  KeyEventResult _onKey(FocusNode node, KeyEvent event) {
    if (event is! KeyDownEvent) return KeyEventResult.ignored;
    final key = event.logicalKey;

    if (_listOpen) {
      if (key == LogicalKeyboardKey.arrowLeft && !_focusInGroups) {
        _showGroups();
        return KeyEventResult.handled;
      }
      return KeyEventResult.ignored; // list rows handle the rest
    }

    if (key == LogicalKeyboardKey.arrowUp || key == LogicalKeyboardKey.channelDown) {
      _zap(-1);
      return KeyEventResult.handled;
    }
    if (key == LogicalKeyboardKey.arrowDown || key == LogicalKeyboardKey.channelUp) {
      _zap(1);
      return KeyEventResult.handled;
    }
    final onRoot = _rootFocus.hasPrimaryFocus;
    if (key == LogicalKeyboardKey.select ||
        key == LogicalKeyboardKey.enter ||
        key == LogicalKeyboardKey.numpadEnter ||
        key == LogicalKeyboardKey.gameButtonA) {
      if (!onRoot) return KeyEventResult.ignored; // a button is focused: let it act
      _toggleInfo();
      return KeyEventResult.handled;
    }
    if ((key == LogicalKeyboardKey.arrowLeft || key == LogicalKeyboardKey.arrowRight) && onRoot) {
      _focusButtons();
      return KeyEventResult.handled;
    }
    return KeyEventResult.ignored;
  }

  @override
  void dispose() {
    _infoTimer?.cancel();
    for (final s in _subs) {
      s.cancel();
    }
    _rootFocus.dispose();
    _firstButtonFocus.dispose();
    _channelTargetFocus.dispose();
    _groupTargetFocus.dispose();
    _channelScroll.dispose();
    _groupScroll.dispose();
    WakelockPlus.disable();
    _player.dispose();
    super.dispose();
  }

  // ---- UI ----

  @override
  Widget build(BuildContext context) {
    return PopScope(
      canPop: _listOpen,
      onPopInvokedWithResult: (didPop, result) {
        if (!didPop) _openList();
      },
      child: Scaffold(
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
                onTap: _listOpen ? _closeList : _toggleInfo,
                onVerticalDragEnd: (details) {
                  if (_listOpen) return;
                  final v = details.primaryVelocity ?? 0;
                  if (v < -300) _zap(1);
                  if (v > 300) _zap(-1);
                },
                child: Center(
                  child: Video(
                    controller: _controller,
                    fit: _fits[_fitIndex],
                    controls: NoVideoControls,
                  ),
                ),
              ),
              if (_infoVisible && !_listOpen) _buildTopBar(context),
              if (_infoVisible && !_listOpen)
                Positioned(left: 0, right: 0, bottom: 0, child: _buildInfoBar(context)),
              if (_listOpen) _buildListPanel(context),
            ],
          ),
        ),
      ),
    );
  }

  Widget _buildTopBar(BuildContext context) {
    final ref = MediaRef.live(_current);
    final lib = LibraryRepository.instance;
    return Positioned(
      left: 0,
      right: 0,
      top: 0,
      child: Container(
        decoration: BoxDecoration(
          gradient: LinearGradient(
            begin: Alignment.topCenter,
            end: Alignment.bottomCenter,
            colors: [Colors.black.withValues(alpha: 0.7), Colors.transparent],
          ),
        ),
        child: SafeArea(
          bottom: false,
          child: Padding(
            padding: const EdgeInsets.fromLTRB(8, 6, 12, 18),
            child: Row(
              children: [
                IconButton(
                  tooltip: 'Schließen',
                  icon: const Icon(Icons.arrow_back),
                  onPressed: () => Navigator.of(context).pop(),
                ),
                IconButton(
                  tooltip: 'Senderliste',
                  icon: const Icon(Icons.format_list_bulleted),
                  onPressed: _openList,
                ),
                const Spacer(),
                _TopAction(
                  focusNode: _firstButtonFocus,
                  icon: Icons.audiotrack,
                  label: 'Tonspur',
                  onTap: _pickAudio,
                ),
                const SizedBox(width: 8),
                _TopAction(
                  icon: Icons.aspect_ratio,
                  label: _fitLabels[_fitIndex],
                  onTap: _cycleFit,
                ),
                const SizedBox(width: 8),
                ListenableBuilder(
                  listenable: lib,
                  builder: (context, _) {
                    final fav = lib.isFavorite(ref.key);
                    return _TopAction(
                      icon: fav ? Icons.favorite : Icons.favorite_border,
                      label: 'Favorit',
                      iconColor: fav ? Azeyn.error : null,
                      onTap: () {
                        lib.toggleFavorite(ref);
                        _showInfo();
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

  String _clock(DateTime t) {
    final l = t.toLocal();
    return '${l.hour.toString().padLeft(2, '0')}:${l.minute.toString().padLeft(2, '0')}';
  }

  Widget _buildInfoBar(BuildContext context) {
    final c = _current;
    final quality = _qualityLabel;
    return Container(
      decoration: BoxDecoration(
        gradient: LinearGradient(
          begin: Alignment.bottomCenter,
          end: Alignment.topCenter,
          colors: [
            Colors.black.withValues(alpha: 0.92),
            Colors.black.withValues(alpha: 0.7),
            Colors.transparent,
          ],
          stops: const [0, 0.7, 1],
        ),
      ),
      child: SafeArea(
        top: false,
        child: Padding(
          padding: const EdgeInsets.fromLTRB(24, 36, 24, 20),
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.center,
            children: [
              Container(
                width: 84,
                height: 84,
                padding: const EdgeInsets.all(8),
                decoration: BoxDecoration(
                  color: Azeyn.surface.withValues(alpha: 0.9),
                  borderRadius: BorderRadius.circular(Azeyn.radiusCard),
                ),
                child: c.logoUrl != null
                    ? Image.network(c.logoUrl!,
                        fit: BoxFit.contain,
                        errorBuilder: (_, __, ___) => const Icon(Icons.tv, size: 36))
                    : const Icon(Icons.tv, size: 36),
              ),
              const SizedBox(width: 18),
              Expanded(
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        Text('${_index + 1}',
                            style: const TextStyle(fontSize: 20, color: Azeyn.cyan)),
                        const SizedBox(width: 12),
                        Expanded(
                          child: Text(c.name,
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: const TextStyle(fontSize: 22, fontWeight: FontWeight.w700)),
                        ),
                        if (quality != null) _Badge(text: quality),
                        const SizedBox(width: 10),
                        Text(_clock(DateTime.now()),
                            style: const TextStyle(fontSize: 16, color: Azeyn.textSecondary)),
                      ],
                    ),
                    const SizedBox(height: 8),
                    _buildProgramme(),
                  ],
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  Widget _buildProgramme() {
    final guide = _guide;
    if (guide == null) {
      return const Text('Keine Programminfo für diese Playlist',
          style: TextStyle(color: Azeyn.textSecondary));
    }
    return FutureBuilder<List<EpgEntry>>(
      future: guide,
      builder: (context, snap) {
        if (snap.connectionState != ConnectionState.done) {
          return const Text('Programminfo wird geladen …',
              style: TextStyle(color: Azeyn.textSecondary));
        }
        final entries = snap.data ?? const <EpgEntry>[];
        final now = DateTime.now().toUtc();
        final current = entries.nowAt(now);
        final next = entries.nextAfter(now);
        if (current == null && next == null) {
          return const Text('Keine Programminfo',
              style: TextStyle(color: Azeyn.textSecondary));
        }
        double fraction = 0;
        if (current != null) {
          final total = current.stop.difference(current.start).inSeconds;
          final done = now.difference(current.start).inSeconds;
          if (total > 0) fraction = (done / total).clamp(0.0, 1.0).toDouble();
        }
        return Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            if (current != null) ...[
              Text(
                'Jetzt  ${_clock(current.start)}–${_clock(current.stop)}   ${current.title}',
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: const TextStyle(fontSize: 16),
              ),
              const SizedBox(height: 6),
              LinearProgressIndicator(
                value: fraction,
                minHeight: 4,
                backgroundColor: Colors.white24,
              ),
            ],
            if (next != null) ...[
              const SizedBox(height: 8),
              Text(
                'Danach  ${_clock(next.start)}   ${next.title}',
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: const TextStyle(fontSize: 14, color: Azeyn.textSecondary),
              ),
            ],
          ],
        );
      },
    );
  }

  Widget _buildListPanel(BuildContext context) {
    final screenWidth = MediaQuery.sizeOf(context).width;
    final panelWidth = math.min(screenWidth, _groupsOpen ? 660.0 : 400.0);
    final groupsWidth = math.min(260.0, panelWidth * 0.42);
    final currentGroupName = _groups
        .where((g) => g.id == _listGroupId)
        .map((g) => g.name)
        .fold<String>('Sender', (prev, name) => name);
    return Align(
      alignment: Alignment.centerLeft,
      child: Container(
        width: panelWidth,
        height: double.infinity,
        color: Azeyn.bg.withValues(alpha: 0.95),
        child: SafeArea(
          child: Row(
            children: [
              if (_groupsOpen) ...[
                SizedBox(
                  width: groupsWidth,
                  child: Focus(
                    canRequestFocus: false,
                    skipTraversal: true,
                    onFocusChange: (has) => _focusInGroups = has,
                    child: ListView.builder(
                      controller: _groupScroll,
                      itemExtent: _rowExtent,
                      padding: const EdgeInsets.symmetric(vertical: 8),
                      itemCount: _groups.length,
                      itemBuilder: (context, i) {
                        final g = _groups[i];
                        final selected = g.id == _listGroupId;
                        return _PanelRow(
                          focusNode: selected ? _groupTargetFocus : null,
                          selected: selected,
                          onFocus: () => _browseGroup(g),
                          onTap: () => _browseGroup(g),
                          child: Text(g.name, maxLines: 1, overflow: TextOverflow.ellipsis),
                        );
                      },
                    ),
                  ),
                ),
                const VerticalDivider(width: 1),
              ],
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Padding(
                      padding: const EdgeInsets.fromLTRB(8, 4, 8, 0),
                      child: Row(
                        children: [
                          if (_groups.isNotEmpty)
                            IconButton(
                              tooltip: 'Gruppen',
                              icon: Icon(_groupsOpen ? Icons.folder_open : Icons.folder),
                              onPressed: () {
                                if (_groupsOpen) {
                                  setState(() => _groupsOpen = false);
                                } else {
                                  _showGroups();
                                }
                              },
                            ),
                          Expanded(
                            child: Text(currentGroupName,
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis,
                                style: const TextStyle(
                                    fontSize: 16, fontWeight: FontWeight.w700)),
                          ),
                          IconButton(
                            tooltip: 'Schließen',
                            icon: const Icon(Icons.close),
                            onPressed: _closeList,
                          ),
                        ],
                      ),
                    ),
                    Expanded(
                      child: ListView.builder(
                        controller: _channelScroll,
                        itemExtent: _rowExtent,
                        padding: const EdgeInsets.symmetric(vertical: 4),
                        itemCount: _listChannels.length,
                        itemBuilder: (context, i) {
                          final ch = _listChannels[i];
                          final playing =
                              _listGroupId == _playGroupId && i == _index;
                          return _PanelRow(
                            focusNode: i == _listFocusIndex ? _channelTargetFocus : null,
                            selected: playing,
                            onTap: () => _playFromList(i),
                            child: Row(
                              children: [
                                SizedBox(
                                  width: 40,
                                  child: Text('${i + 1}',
                                      style: const TextStyle(
                                          fontSize: 13, color: Azeyn.textSecondary)),
                                ),
                                SizedBox(
                                  width: 36,
                                  height: 36,
                                  child: ch.logoUrl != null
                                      ? Image.network(ch.logoUrl!,
                                          fit: BoxFit.contain,
                                          errorBuilder: (_, __, ___) =>
                                              const Icon(Icons.tv, size: 20))
                                      : const Icon(Icons.tv, size: 20),
                                ),
                                const SizedBox(width: 12),
                                Expanded(
                                  child: Text(ch.name,
                                      maxLines: 1, overflow: TextOverflow.ellipsis),
                                ),
                                if (playing)
                                  const Icon(Icons.play_arrow, size: 18, color: Azeyn.cyan),
                              ],
                            ),
                          );
                        },
                      ),
                    ),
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

class _Badge extends StatelessWidget {
  final String text;
  const _Badge({required this.text});

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
      decoration: BoxDecoration(
        color: Azeyn.cyan.withValues(alpha: 0.18),
        borderRadius: BorderRadius.circular(8),
      ),
      child: Text(text,
          style: const TextStyle(fontSize: 13, color: Azeyn.cyan, fontWeight: FontWeight.w600)),
    );
  }
}

/// Labelled action at the top right of the live player.
class _TopAction extends StatefulWidget {
  final IconData icon;
  final String label;
  final VoidCallback onTap;
  final FocusNode? focusNode;
  final Color? iconColor;
  const _TopAction({
    required this.icon,
    required this.label,
    required this.onTap,
    this.focusNode,
    this.iconColor,
  });

  @override
  State<_TopAction> createState() => _TopActionState();
}

class _TopActionState extends State<_TopAction> {
  bool _focused = false;

  @override
  Widget build(BuildContext context) {
    return InkWell(
      focusNode: widget.focusNode,
      onTap: widget.onTap,
      onFocusChange: (f) => setState(() => _focused = f),
      borderRadius: BorderRadius.circular(Azeyn.radiusButton),
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
        decoration: BoxDecoration(
          color: _focused ? Azeyn.violet : Azeyn.surface.withValues(alpha: 0.85),
          borderRadius: BorderRadius.circular(Azeyn.radiusButton),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(widget.icon, size: 20, color: widget.iconColor ?? Colors.white),
            const SizedBox(width: 8),
            Text(widget.label, style: const TextStyle(fontSize: 14)),
          ],
        ),
      ),
    );
  }
}

/// One row in the channel / group panel.
class _PanelRow extends StatefulWidget {
  final Widget child;
  final VoidCallback onTap;
  final VoidCallback? onFocus;
  final FocusNode? focusNode;
  final bool selected;
  const _PanelRow({
    required this.child,
    required this.onTap,
    this.onFocus,
    this.focusNode,
    this.selected = false,
  });

  @override
  State<_PanelRow> createState() => _PanelRowState();
}

class _PanelRowState extends State<_PanelRow> {
  bool _focused = false;

  @override
  Widget build(BuildContext context) {
    final Color? background;
    if (_focused) {
      background = Azeyn.violet;
    } else if (widget.selected) {
      background = Azeyn.violet.withValues(alpha: 0.25);
    } else {
      background = null;
    }
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 2),
      child: InkWell(
        focusNode: widget.focusNode,
        onTap: widget.onTap,
        onFocusChange: (f) {
          setState(() => _focused = f);
          if (f) widget.onFocus?.call();
        },
        borderRadius: BorderRadius.circular(Azeyn.radiusButton),
        child: Container(
          alignment: Alignment.centerLeft,
          padding: const EdgeInsets.symmetric(horizontal: 12),
          decoration: BoxDecoration(
            color: background,
            borderRadius: BorderRadius.circular(Azeyn.radiusButton),
          ),
          child: widget.child,
        ),
      ),
    );
  }
}
