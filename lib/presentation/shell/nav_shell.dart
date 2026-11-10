import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../../core/brand.dart';

class NavDest {
  final IconData icon;
  final String label;
  const NavDest(this.icon, this.label);
}

/// App frame shared by the Xtream and M3U shells.
///
/// Phones get a bottom bar. On wide screens (TV, tablet) the side navigation is
/// hidden by default: pressing left on the remote when there is nothing further
/// left slides it in, and it hides again as soon as focus leaves it. Touch
/// users open it with the menu button.
class NavShell extends StatefulWidget {
  final List<Widget> pages;
  final List<NavDest> destinations;
  final List<Widget> actions;

  /// Tabs where the side navigation hides itself (it slides in when the remote
  /// goes past the left edge). On all other tabs it stays visible.
  final Set<int> autoHideTabs;

  const NavShell({
    super.key,
    required this.pages,
    required this.destinations,
    this.actions = const [],
    this.autoHideTabs = const {},
  });

  @override
  State<NavShell> createState() => _NavShellState();
}

class _NavShellState extends State<NavShell> {
  int _index = 0;
  bool _railVisible = false;
  bool _openedByTouch = false;
  bool _railHasFocus = false;
  late final List<FocusNode> _nodes = List.generate(
    widget.destinations.length,
    (i) => FocusNode(debugLabel: 'nav-$i'),
  );

  @override
  void dispose() {
    for (final n in _nodes) {
      n.dispose();
    }
    super.dispose();
  }

  void _showRail() {
    setState(() {
      _railVisible = true;
      _openedByTouch = false;
    });
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted && _railVisible) _nodes[_index].requestFocus();
    });
  }

  void _toggleByTouch() {
    setState(() {
      _railVisible = !_railVisible;
      _openedByTouch = _railVisible;
    });
  }

  bool get _autoHide => widget.autoHideTabs.contains(_index);

  void _select(int i) {
    setState(() {
      _index = i;
      // On auto-hide tabs keep the rail only while the remote is still on it.
      _railVisible = widget.autoHideTabs.contains(i) && _railHasFocus && !_openedByTouch;
      _openedByTouch = false;
    });
  }

  Future<void> _confirmExit() async {
    final leave = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('App beenden?'),
        content: const Text('Möchtest du Azeyn Player wirklich verlassen?'),
        actions: [
          FilledButton(
            autofocus: true,
            onPressed: () => Navigator.pop(ctx, false),
            child: const Text('Abbrechen'),
          ),
          OutlinedButton(
            onPressed: () => Navigator.pop(ctx, true),
            child: const Text('Beenden'),
          ),
        ],
      ),
    );
    if (leave == true) SystemNavigator.pop();
  }

  KeyEventResult _onKey(FocusNode node, KeyEvent event) {
    if (event is KeyUpEvent) return KeyEventResult.ignored;
    if (event.logicalKey != LogicalKeyboardKey.arrowLeft) return KeyEventResult.ignored;
    if (_railHasFocus) return KeyEventResult.handled; // already at the far left
    final focus = FocusManager.instance.primaryFocus;
    if (focus == null) return KeyEventResult.ignored;
    final moved = focus.focusInDirection(TraversalDirection.left);
    if (!moved) _showRail();
    return KeyEventResult.handled;
  }

  void _onRailFocusChange(bool hasFocus) {
    _railHasFocus = hasFocus;
    if (!hasFocus && _autoHide && _railVisible && !_openedByTouch && mounted) {
      setState(() => _railVisible = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final wide = MediaQuery.sizeOf(context).width >= 720;
    final stack = IndexedStack(index: _index, children: widget.pages);
    final showRail = !_autoHide || _railVisible;
    return PopScope(
      canPop: false,
      onPopInvokedWithResult: (didPop, result) {
        if (!didPop) _confirmExit();
      },
      child: Scaffold(
      appBar: AppBar(
        automaticallyImplyLeading: false,
        leading: wide && _autoHide
            ? IconButton(
                tooltip: 'Menü',
                icon: const Icon(Icons.menu),
                onPressed: _toggleByTouch,
              )
            : null,
        titleSpacing: wide && _autoHide ? 4 : 16,
        title: const AzeynHeader(showClaim: true),
        actions: widget.actions,
      ),
      body: wide
          ? Focus(
              canRequestFocus: false,
              skipTraversal: true,
              onKeyEvent: _onKey,
              child: Row(
                children: [
                  if (showRail)
                    Focus(
                      canRequestFocus: false,
                      skipTraversal: true,
                      onFocusChange: _onRailFocusChange,
                      child: Container(
                        width: 188,
                        color: Azeyn.surface,
                        padding: const EdgeInsets.fromLTRB(12, 14, 12, 12),
                        child: Column(
                          children: [
                            for (var i = 0; i < widget.destinations.length; i++)
                              _RailItem(
                                dest: widget.destinations[i],
                                selected: i == _index,
                                focusNode: _nodes[i],
                                onTap: () => _select(i),
                              ),
                          ],
                        ),
                      ),
                    ),
                  Expanded(child: stack),
                ],
              ),
            )
          : stack,
      bottomNavigationBar: wide
          ? null
          : NavigationBar(
              selectedIndex: _index,
              onDestinationSelected: (i) => setState(() => _index = i),
              destinations: [
                for (final d in widget.destinations)
                  NavigationDestination(icon: Icon(d.icon), label: d.label),
              ],
            ),
      ),
    );
  }
}

class _RailItem extends StatefulWidget {
  final NavDest dest;
  final bool selected;
  final FocusNode focusNode;
  final VoidCallback onTap;
  const _RailItem({
    required this.dest,
    required this.selected,
    required this.focusNode,
    required this.onTap,
  });

  @override
  State<_RailItem> createState() => _RailItemState();
}

class _RailItemState extends State<_RailItem> {
  bool _focused = false;

  @override
  Widget build(BuildContext context) {
    final color = widget.selected ? Azeyn.cyan : Azeyn.textSecondary;
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
      child: InkWell(
        focusNode: widget.focusNode,
        onTap: widget.onTap,
        onFocusChange: (f) => setState(() => _focused = f),
        borderRadius: BorderRadius.circular(Azeyn.radiusButton),
        child: Container(
          width: double.infinity,
          padding: const EdgeInsets.symmetric(vertical: 13),
          decoration: BoxDecoration(
            color: widget.selected ? Azeyn.violet.withValues(alpha: 0.22) : null,
            borderRadius: BorderRadius.circular(Azeyn.radiusButton),
            border: Border.all(
              color: _focused ? Azeyn.cyan : Colors.transparent,
              width: 2.5,
            ),
          ),
          child: Row(
            children: [
              const SizedBox(width: 8),
              Icon(widget.dest.icon, color: color, size: 21),
              const SizedBox(width: 14),
              Expanded(child: Text(widget.dest.label,
                style: TextStyle(fontSize: 14, fontWeight: widget.selected ? FontWeight.w700 : FontWeight.w500, color: color))),
              if (widget.selected) Container(width: 4, height: 22,
                decoration: BoxDecoration(color: Azeyn.cyan, borderRadius: BorderRadius.circular(4))),
              const SizedBox(width: 8),
            ],
          ),
        ),
      ),
    );
  }
}
