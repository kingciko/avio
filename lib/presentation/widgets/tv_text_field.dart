import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../../core/brand.dart';

/// A text field that works with a TV remote.
///
/// The field itself is one focus stop: arrow keys move between fields and never
/// get trapped by the text cursor. Pressing OK/Enter (or tapping) starts
/// editing and opens the keyboard. Submitting, or pressing up/down while
/// editing, leaves edit mode and moves on.
class TvTextField extends StatefulWidget {
  final TextEditingController controller;
  final String label;
  final String? hint;
  final bool obscure;
  final ValueChanged<String>? onChanged;
  final bool autofocus;
  const TvTextField({
    super.key,
    required this.controller,
    required this.label,
    this.hint,
    this.obscure = false,
    this.onChanged,
    this.autofocus = false,
  });

  @override
  State<TvTextField> createState() => _TvTextFieldState();
}

class _TvTextFieldState extends State<TvTextField> {
  final FocusNode _outer = FocusNode(debugLabel: 'tv-field-outer');
  final FocusNode _inner = FocusNode(debugLabel: 'tv-field-inner');
  bool _editing = false;
  bool _highlighted = false;

  @override
  void initState() {
    super.initState();
    _inner.addListener(_onInnerFocusChanged);
  }

  void _onInnerFocusChanged() {
    // Keyboard dismissed / focus moved elsewhere: leave edit mode.
    if (!_inner.hasFocus && _editing && mounted) {
      setState(() => _editing = false);
    }
  }

  void _startEdit() {
    if (_editing) return;
    setState(() => _editing = true);
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) _inner.requestFocus();
    });
  }

  void _stopEdit({TraversalDirection? move}) {
    setState(() => _editing = false);
    _outer.requestFocus();
    if (move != null) {
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted) _outer.focusInDirection(move);
      });
    }
  }

  KeyEventResult _onKey(FocusNode node, KeyEvent event) {
    if (event is! KeyDownEvent) return KeyEventResult.ignored;
    final key = event.logicalKey;
    if (!_editing) {
      if (key == LogicalKeyboardKey.select ||
          key == LogicalKeyboardKey.enter ||
          key == LogicalKeyboardKey.numpadEnter ||
          key == LogicalKeyboardKey.gameButtonA) {
        _startEdit();
        return KeyEventResult.handled;
      }
      return KeyEventResult.ignored; // arrows fall through to focus traversal
    }
    if (key == LogicalKeyboardKey.arrowUp) {
      _stopEdit(move: TraversalDirection.up);
      return KeyEventResult.handled;
    }
    if (key == LogicalKeyboardKey.arrowDown) {
      _stopEdit(move: TraversalDirection.down);
      return KeyEventResult.handled;
    }
    if (key == LogicalKeyboardKey.escape || key == LogicalKeyboardKey.goBack) {
      _stopEdit();
      return KeyEventResult.handled;
    }
    return KeyEventResult.ignored;
  }

  @override
  void dispose() {
    _inner.removeListener(_onInnerFocusChanged);
    _outer.dispose();
    _inner.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final idleColor = _highlighted ? Azeyn.cyan : Colors.white.withValues(alpha: 0.14);
    return Focus(
      focusNode: _outer,
      autofocus: widget.autofocus,
      onKeyEvent: _onKey,
      onFocusChange: (_) {
        if (mounted) setState(() => _highlighted = _outer.hasPrimaryFocus);
      },
      child: ExcludeFocus(
        excluding: !_editing,
        child: TextField(
          controller: widget.controller,
          focusNode: _inner,
          readOnly: !_editing,
          obscureText: widget.obscure,
          onTap: _startEdit,
          onChanged: widget.onChanged,
          textInputAction: TextInputAction.done,
          onSubmitted: (_) => _stopEdit(move: TraversalDirection.down),
          decoration: InputDecoration(
            labelText: widget.label,
            hintText: widget.hint,
            helperText: _highlighted && !_editing ? 'OK drücken zum Bearbeiten' : null,
            filled: true,
            fillColor: Azeyn.surface,
            enabledBorder: OutlineInputBorder(
              borderRadius: BorderRadius.circular(Azeyn.radiusButton),
              borderSide: BorderSide(color: idleColor, width: _highlighted ? 2.5 : 1),
            ),
            focusedBorder: OutlineInputBorder(
              borderRadius: BorderRadius.circular(Azeyn.radiusButton),
              borderSide: const BorderSide(color: Azeyn.violet, width: 2.5),
            ),
          ),
        ),
      ),
    );
  }
}
