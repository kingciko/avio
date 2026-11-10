import 'package:flutter/material.dart';
import '../../core/brand.dart';
import '../../data/models/playlist.dart';
import '../../data/repositories/playlist_repository.dart';
import '../../data/sources/source_factory.dart';
import '../widgets/tv_text_field.dart';

/// Add or edit a playlist: choose Xtream Codes or M3U, fill the form, test the
/// connection, save. Matches the concept's two-card chooser.
class AddPlaylistScreen extends StatefulWidget {
  final Playlist? existing;
  const AddPlaylistScreen({super.key, this.existing});

  @override
  State<AddPlaylistScreen> createState() => _AddPlaylistScreenState();
}

class _AddPlaylistScreenState extends State<AddPlaylistScreen> {
  final _repo = PlaylistRepository.instance;
  late PlaylistType _type = widget.existing?.type ?? PlaylistType.xtream;
  final _name = TextEditingController();
  final _host = TextEditingController();
  final _user = TextEditingController();
  final _pass = TextEditingController();
  final _m3u = TextEditingController();
  bool _obscure = true;
  bool _busy = false;
  String? _error;
  bool? _testOk;

  @override
  void initState() {
    super.initState();
    final e = widget.existing;
    if (e != null) {
      _name.text = e.name;
      _host.text = e.host ?? '';
      _user.text = e.username ?? '';
      _pass.text = e.password ?? '';
      _m3u.text = e.m3uUrl ?? '';
    }
  }

  Playlist _build() {
    final id = widget.existing?.id ??
        'pl_${DateTime.now().microsecondsSinceEpoch}';
    final name = _name.text.trim().isEmpty
        ? (_type == PlaylistType.xtream ? 'Xtream Playlist' : 'M3U Playlist')
        : _name.text.trim();
    return Playlist(
      id: id,
      name: name,
      type: _type,
      host: _type == PlaylistType.xtream ? _host.text.trim() : null,
      username: _type == PlaylistType.xtream ? _user.text.trim() : null,
      password: _type == PlaylistType.xtream ? _pass.text.trim() : null,
      m3uUrl: _type == PlaylistType.m3u ? _m3u.text.trim() : null,
      isDefault: widget.existing?.isDefault ?? false,
      status: widget.existing?.status,
      lastUpdatedMs: widget.existing?.lastUpdatedMs,
    );
  }

  bool _valid() {
    if (_type == PlaylistType.xtream) {
      return _host.text.trim().isNotEmpty &&
          _user.text.trim().isNotEmpty &&
          _pass.text.trim().isNotEmpty;
    }
    return _m3u.text.trim().isNotEmpty;
  }

  Future<void> _test() async {
    if (!_valid()) {
      setState(() => _error = 'Please fill in all required fields.');
      return;
    }
    setState(() { _busy = true; _error = null; _testOk = null; });
    final err = await SourceFactory.test(_build());
    setState(() { _busy = false; _testOk = err == null; _error = err; });
  }

  Future<void> _save() async {
    if (!_valid()) {
      setState(() => _error = 'Please fill in all required fields.');
      return;
    }
    setState(() => _busy = true);
    final pl = _build().copyWith(status: _testOk == true ? 'ok' : null);
    if (widget.existing != null) {
      await _repo.update(pl);
    } else {
      await _repo.add(pl);
    }
    if (!mounted) return;
    // On first-run onboarding this screen is the root; AppRoot swaps to the
    // shell on its own. Only pop when we were pushed (edit / add-from-manager).
    if (Navigator.of(context).canPop()) Navigator.of(context).pop(true);
  }

  @override
  Widget build(BuildContext context) {
    final editing = widget.existing != null;
    return Scaffold(
      appBar: AppBar(
        titleSpacing: 16,
        title: Text(editing ? 'Playlist bearbeiten' : 'Playlist hinzufügen'),
      ),
      body: Center(
        child: ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 560),
          child: ListView(
            padding: const EdgeInsets.all(20),
            children: [
              if (!editing) ...[
                const AzeynHeader(showClaim: true),
                const SizedBox(height: 20),
              ],
              Row(
                children: [
                  Expanded(
                    child: _TypeCard(
                      icon: Icons.dns_outlined,
                      title: 'Xtream Codes',
                      subtitle: 'Server-Zugangsdaten',
                      accent: Azeyn.violet,
                      selected: _type == PlaylistType.xtream,
                      onTap: () => setState(() { _type = PlaylistType.xtream; _testOk = null; }),
                    ),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: _TypeCard(
                      icon: Icons.link,
                      title: 'M3U Playlist',
                      subtitle: 'Playlist-URL',
                      accent: Azeyn.cyan,
                      selected: _type == PlaylistType.m3u,
                      onTap: () => setState(() { _type = PlaylistType.m3u; _testOk = null; }),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 20),
              if (_type == PlaylistType.xtream) ...[
                _field(_host, 'Server / URL', hint: 'http://server.de:8080'),
                _field(_user, 'Benutzername'),
                _field(_pass, 'Passwort', obscure: _obscure, toggle: () => setState(() => _obscure = !_obscure)),
              ] else
                _field(_m3u, 'Playlist-URL', hint: 'http://server.de/get.php?...type=m3u'),
              _field(_name, 'Playlist-Name (optional)'),
              if (_testOk == true)
                const Padding(
                  padding: EdgeInsets.only(top: 6),
                  child: Row(children: [
                    Icon(Icons.check_circle, color: Azeyn.success, size: 18),
                    SizedBox(width: 8),
                    Text('Verbindung erfolgreich', style: TextStyle(color: Azeyn.success)),
                  ]),
                ),
              if (_error != null)
                Padding(
                  padding: const EdgeInsets.only(top: 6),
                  child: Text(_error!, style: const TextStyle(color: Azeyn.error)),
                ),
              const SizedBox(height: 18),
              Row(
                children: [
                  Expanded(
                    child: OutlinedButton.icon(
                      onPressed: _busy ? null : _test,
                      icon: _busy
                          ? const SizedBox(width: 16, height: 16, child: CircularProgressIndicator(strokeWidth: 2))
                          : const Icon(Icons.wifi_tethering),
                      label: const Text('Verbindung testen'),
                    ),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: FilledButton.icon(
                      onPressed: _busy ? null : _save,
                      icon: const Icon(Icons.add),
                      label: Text(editing ? 'Speichern' : 'Hinzufügen'),
                    ),
                  ),
                ],
              ),
            ],
          ),
        ),
      ),
    );
  }

  Widget _field(TextEditingController c, String label,
      {String? hint, bool obscure = false, VoidCallback? toggle}) {
    final field = TvTextField(
      controller: c,
      label: label,
      hint: hint,
      obscure: obscure,
      onChanged: (_) => setState(() => _testOk = null),
    );
    return Padding(
      padding: const EdgeInsets.only(bottom: 12),
      child: toggle == null
          ? field
          : Row(
              children: [
                Expanded(child: field),
                const SizedBox(width: 8),
                IconButton(
                  tooltip: 'Passwort anzeigen',
                  icon: Icon(obscure ? Icons.visibility : Icons.visibility_off),
                  onPressed: toggle,
                ),
              ],
            ),
    );
  }
}

class _TypeCard extends StatelessWidget {
  final IconData icon;
  final String title;
  final String subtitle;
  final Color accent;
  final bool selected;
  final VoidCallback onTap;
  const _TypeCard({
    required this.icon,
    required this.title,
    required this.subtitle,
    required this.accent,
    required this.selected,
    required this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    return InkWell(
      onTap: onTap,
      focusColor: accent.withValues(alpha: 0.3),
      borderRadius: BorderRadius.circular(Azeyn.radiusCard),
      child: AnimatedContainer(
        duration: const Duration(milliseconds: 120),
        padding: const EdgeInsets.symmetric(vertical: 20, horizontal: 14),
        decoration: BoxDecoration(
          gradient: LinearGradient(
            begin: Alignment.topLeft,
            end: Alignment.bottomRight,
            colors: [accent.withValues(alpha: selected ? 0.3 : 0.12), Azeyn.surface],
          ),
          borderRadius: BorderRadius.circular(Azeyn.radiusCard),
          border: Border.all(
            color: selected ? accent : Colors.white.withValues(alpha: 0.08),
            width: selected ? 2 : 1,
          ),
          boxShadow: selected
              ? [BoxShadow(color: accent.withValues(alpha: 0.3), blurRadius: 16, spreadRadius: -2)]
              : null,
        ),
        child: Column(
          children: [
            Icon(icon, color: accent, size: 30),
            const SizedBox(height: 10),
            Text(title, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700)),
            Text(subtitle, style: const TextStyle(fontSize: 11, color: Azeyn.textSecondary)),
          ],
        ),
      ),
    );
  }
}
