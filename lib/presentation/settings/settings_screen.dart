import 'package:flutter/material.dart';
import 'package:url_launcher/url_launcher.dart';
import '../../core/brand.dart';
import '../../core/config.dart';
import '../../core/constants.dart';
import '../../data/repositories/playlist_repository.dart';
import '../../data/repositories/settings_repository.dart';
import '../../data/sources/data_cache.dart';
import '../library/my_list_screen.dart';
import '../playlists/playlists_screen.dart';

/// Settings + License. No in-app purchase — licenses are bought/managed on the
/// Azeyn website. Prices are never hardcoded; they come from the website.
class SettingsScreen extends StatelessWidget {
  const SettingsScreen({super.key});

  Future<void> _openWebsite(BuildContext context) async {
    final uri = Uri.tryParse(AppConfig.websiteUrl);
    if (uri == null) return;
    final ok = await launchUrl(uri, mode: LaunchMode.externalApplication);
    if (!ok && context.mounted) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Website: ${AppConfig.websiteUrl}')),
      );
    }
  }

  Future<void> _refreshNow(BuildContext context) async {
    final navigator = Navigator.of(context);
    final messenger = ScaffoldMessenger.of(context);
    await DataCache.instance.clear();
    PlaylistRepository.instance.requestReload();
    navigator.popUntil((route) => route.isFirst);
    messenger.showSnackBar(
      const SnackBar(content: Text('Playlist wird neu geladen …')),
    );
  }

  @override
  Widget build(BuildContext context) {
    final set = SettingsRepository.instance;
    return Scaffold(
      appBar: AppBar(titleSpacing: 16, title: const Text('Einstellungen')),
      body: ListenableBuilder(
        listenable: set,
        builder: (context, _) {
          return ListView(
            padding: const EdgeInsets.all(16),
            children: [
              _LicenseCard(onWebsite: () => _openWebsite(context)),
              const SizedBox(height: 20),

              _section('Wiedergabe'),
              _card([
                SwitchListTile(
                  value: set.autoplayNext,
                  onChanged: set.setAutoplayNext,
                  title: const Text('Nächste Episode automatisch'),
                  subtitle: const Text('Nur wenn eine Folgeepisode verfügbar ist'),
                  activeThumbColor: Azeyn.cyan,
                ),
                const Divider(height: 1),
                SwitchListTile(
                  value: set.startOnBoot,
                  onChanged: set.setStartOnBoot,
                  title: const Text('Beim Hochfahren starten (TV)'),
                  subtitle: const Text('Automatischer Start auf TV-Boxen'),
                  activeThumbColor: Azeyn.cyan,
                ),
              ]),

              _section('Sprache'),
              _card([
                ListTile(
                  leading: const Icon(Icons.language),
                  title: const Text('App-Sprache'),
                  trailing: DropdownButton<String>(
                    value: set.language,
                    underline: const SizedBox.shrink(),
                    dropdownColor: Azeyn.surfaceElevated,
                    items: const [
                      DropdownMenuItem(value: 'de', child: Text('Deutsch')),
                      DropdownMenuItem(value: 'en', child: Text('English')),
                      DropdownMenuItem(value: 'tr', child: Text('Türkçe')),
                      DropdownMenuItem(value: 'es', child: Text('Español')),
                      DropdownMenuItem(value: 'it', child: Text('Italiano')),
                    ],
                    onChanged: (v) { if (v != null) set.setLanguage(v); },
                  ),
                ),
              ]),

              _section('Playlist-Aktualisierung'),
              _card([
                ListTile(
                  leading: const Icon(Icons.schedule),
                  title: const Text('Automatisch aktualisieren'),
                  trailing: DropdownButton<String>(
                    value: set.refreshMode,
                    underline: const SizedBox.shrink(),
                    dropdownColor: Azeyn.surfaceElevated,
                    items: const [
                      DropdownMenuItem(value: 'daily', child: Text('Alle 24 Stunden')),
                      DropdownMenuItem(value: 'weekly', child: Text('Einmal pro Woche')),
                      DropdownMenuItem(value: 'manual', child: Text('Nur manuell')),
                    ],
                    onChanged: (v) {
                      if (v != null) set.setRefreshMode(v);
                    },
                  ),
                ),
                const Divider(height: 1),
                ListTile(
                  leading: const Icon(Icons.refresh),
                  title: const Text('Jetzt aktualisieren'),
                  subtitle: FutureBuilder<DateTime?>(
                    future: DataCache.instance.lastUpdated(),
                    builder: (context, snap) {
                      final t = snap.data;
                      if (t == null) return const Text('Noch keine gespeicherten Daten');
                      String two(int n) => n.toString().padLeft(2, '0');
                      return Text('Zuletzt geladen: ${two(t.day)}.${two(t.month)}.${t.year} '
                          '${two(t.hour)}:${two(t.minute)}');
                    },
                  ),
                  onTap: () => _refreshNow(context),
                ),
              ]),

              _section('Inhalte'),
              _card([
                ListTile(
                  leading: const Icon(Icons.bookmark_border),
                  title: const Text('Meine Liste'),
                  subtitle: const Text('Favoriten & Weiterschauen'),
                  trailing: const Icon(Icons.chevron_right),
                  onTap: () => Navigator.of(context).push(
                    MaterialPageRoute(builder: (_) => const MyListScreen()),
                  ),
                ),
                const Divider(height: 1),
                ListTile(
                  leading: const Icon(Icons.playlist_play),
                  title: const Text('Playlists verwalten'),
                  trailing: const Icon(Icons.chevron_right),
                  onTap: () => Navigator.of(context).push(
                    MaterialPageRoute(builder: (_) => const PlaylistsScreen()),
                  ),
                ),
                const Divider(height: 1),
                ListTile(
                  leading: const Icon(Icons.cleaning_services_outlined),
                  title: const Text('Bildcache leeren'),
                  onTap: () {
                    PaintingBinding.instance.imageCache.clear();
                    ScaffoldMessenger.of(context).showSnackBar(
                      const SnackBar(content: Text('Cache geleert')),
                    );
                  },
                ),
              ]),

              const SizedBox(height: 24),
              const Center(
                child: Text('${AppInfo.appName} · ${AppInfo.claim}',
                    style: TextStyle(fontSize: 12, color: Azeyn.textSecondary)),
              ),
              const SizedBox(height: 8),
            ],
          );
        },
      ),
    );
  }

  Widget _section(String t) => Padding(
        padding: const EdgeInsets.fromLTRB(4, 18, 4, 8),
        child: Text(t, style: const TextStyle(fontSize: 13, color: Azeyn.textSecondary, letterSpacing: 1)),
      );

  Widget _card(List<Widget> children) => Container(
        decoration: BoxDecoration(
          color: Azeyn.surface,
          borderRadius: BorderRadius.circular(Azeyn.radiusCard),
          border: Border.all(color: Colors.white.withValues(alpha: 0.07)),
        ),
        clipBehavior: Clip.antiAlias,
        child: Column(children: children),
      );
}

/// License status card. Without a configured backend it shows an honest
/// "not configured" state and the website link — no fake prices or status.
class _LicenseCard extends StatelessWidget {
  final VoidCallback onWebsite;
  const _LicenseCard({required this.onWebsite});

  @override
  Widget build(BuildContext context) {
    final configured = AppConfig.hasLicenseApi;
    return Container(
      padding: const EdgeInsets.all(18),
      decoration: BoxDecoration(
        gradient: LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [Azeyn.violet.withValues(alpha: 0.28), Azeyn.surface],
        ),
        borderRadius: BorderRadius.circular(Azeyn.radiusCard),
        border: Border.all(color: Azeyn.violet.withValues(alpha: 0.4)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              const Icon(Icons.workspace_premium, color: Azeyn.cyan),
              const SizedBox(width: 10),
              const Expanded(
                child: Text('Azeyn Player Lizenz',
                    style: TextStyle(fontSize: 16, fontWeight: FontWeight.w700)),
              ),
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
                decoration: BoxDecoration(
                  color: (configured ? Azeyn.success : Azeyn.textSecondary).withValues(alpha: 0.16),
                  borderRadius: BorderRadius.circular(999),
                ),
                child: Text(
                  configured ? 'Prüfung aktiv' : 'Nicht konfiguriert',
                  style: TextStyle(
                      fontSize: 11,
                      color: configured ? Azeyn.success : Azeyn.textSecondary,
                      fontWeight: FontWeight.w600),
                ),
              ),
            ],
          ),
          const SizedBox(height: 10),
          const Text(
            'Lizenzen (monatlich, jährlich, Lifetime) werden ausschließlich auf der '
            'Azeyn-Website gekauft und verwaltet. Preise und Laufzeiten liefert die '
            'Website — es gibt keine In-App-Käufe.',
            style: TextStyle(fontSize: 13, color: Azeyn.textSecondary, height: 1.4),
          ),
          const SizedBox(height: 14),
          Row(
            children: [
              Expanded(
                child: FilledButton.icon(
                  onPressed: onWebsite,
                  icon: const Icon(Icons.open_in_new, size: 18),
                  label: const Text('Zur Website'),
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: OutlinedButton.icon(
                  onPressed: onWebsite,
                  icon: const Icon(Icons.devices, size: 18),
                  label: const Text('Geräte'),
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }
}
