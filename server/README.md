# AVIO-Server – Aktivierung und Admin-Panel

Ein kleiner Server für `avio.cko.pp.ua`:

| Adresse | Was |
|---|---|
| `/` | Startseite |
| `/aktivieren` | Aktivierungsseite (Geräte-ID + Lizenzcode), 7 Sprachen; `?d=GERÄTE-ID` füllt die ID vor (QR-Code der App) |
| `/portal` | Kundenportal: Anmeldung mit Geräte-ID + Device Key, Lizenz aktivieren, Playlists und Jellyfin/Emby ans Gerät senden (Ende-zu-Ende-verschlüsselt, nach Abholung gelöscht) |
| `/admin` | Admin-Panel: Lizenzen erstellen/verlängern/sperren, Geräte verwalten, Testphase, Einstellungen, Protokoll |
| `/api/v1/…` | Schnittstelle für die App und die Aktivierungsseite |

`latest.json`, die APKs, `datenschutz.html` und `impressum.html` liefert nginx weiterhin direkt aus.

**Technik:** Node.js 22 ohne fremde Pakete (nur eingebaute Module), SQLite-Datenbank, Seiten in HTML/CSS/JavaScript.
Alles liegt in einem Docker-Container, die Daten in einem Ordner.

## Einrichten auf Unraid

1. Ordner `server/` aus dem Repository auf den Unraid-Server kopieren, z. B. nach `/mnt/user/appdata/avio-server-src`.
2. In `docker-compose.yml` bei Bedarf `ADMIN_PASSWORD` setzen (sonst wird beim ersten Start ein Passwort erzeugt).
3. Starten (Unraid-Terminal):
   ```bash
   cd /mnt/user/appdata/avio-server-src
   docker compose up -d --build
   docker compose logs avio
   ```
   Im Log steht beim ersten Start das Admin-Passwort.
4. nginx anpassen: Inhalt von `nginx/avio.conf` in die bestehende Konfiguration für `avio.cko.pp.ua` übernehmen.
   `root` muss auf den Ordner zeigen, in dem heute `latest.json` liegt. Läuft nginx selbst als Container
   (z. B. Nginx Proxy Manager oder SWAG), statt `127.0.0.1:8090` die Unraid-IP mit Port 8090 eintragen und
   in `docker-compose.yml` die Port-Zeile auf `"8090:8090"` ändern.
5. nginx neu laden. Der Cloudflare-Tunnel bleibt unverändert, er zeigt weiter auf nginx.
6. `https://avio.cko.pp.ua/admin` öffnen, anmelden, unter **Konto** das Passwort ändern.

## Lizenzprüfung in der App einschalten

Die App prüft Lizenzen erst, wenn der öffentliche Schlüssel des Servers eingebaut ist. Ohne ihn (wie in den
bisherigen Testversionen) ist die App frei nutzbar.

1. Server einrichten und starten (siehe oben).
2. Admin-Panel → **Einstellungen** → „Öffentlicher Signaturschlüssel“ kopieren.
3. Auf GitHub im Repository: Settings → Secrets and variables → Actions → **New repository secret**,
   Name `LICENSE_PUBLIC_KEY`, Wert = der kopierte Schlüssel.
4. Optional: Secret `LICENSE_URL`, falls der Server nicht unter `https://avio.cko.pp.ua` läuft.
5. Neuen Build erstellen. Ab dieser Version gilt: Testphase für neue Geräte, danach Sperrbildschirm mit
   Geräte-ID und QR-Code, bis ein Lizenzcode aktiviert ist.

**Achtung:** Wird `signing-key.pem` gelöscht oder neu erzeugt, passt der Schlüssel in installierten Apps nicht mehr –
dann sperren sich alle Apps, bis eine neue Version mit dem neuen Schlüssel installiert ist.

In der App: Einstellungen → System & Info → **Lizenz** zeigt Geräte-ID, Status und den QR-Code zur Aktivierung.
Ohne Internet läuft die App mit dem zuletzt bestätigten Status bis zu 30 Tage weiter.

## Shop (Stripe)

Kunden kaufen im Kundenportal (`/portal`). Bezahlt wird auf der Zahlungsseite von Stripe; welche Zahlarten erscheinen,
stellst du im Stripe-Dashboard ein (Karte, Apple Pay, Google Pay, PayPal, Revolut Pay, Klarna, SEPA …).
Nach Zahlungseingang schickt Stripe einen signierten **Webhook** an den Server. Erst dann wird die Lizenz erzeugt und
sofort auf dem Gerät aktiviert – ohne dein Zutun. Bei Banküberweisungen kommt die Bestätigung später, auch das läuft automatisch.

Einrichten:
1. Konto auf stripe.com anlegen und verifizieren. Unter **Settings → Payment methods** die gewünschten Zahlarten einschalten.
2. **Developers → API keys**: am besten einen **eingeschränkten Schlüssel** (*Restricted key*, `rk_…`) anlegen, der nur
   „Checkout Sessions: Write“ darf, und ihn in `docker-compose.yml` bei `STRIPE_SECRET_KEY` eintragen. Zum Testen den
   Testmodus-Schlüssel verwenden. Den Schlüssel nie in Chats, E-Mails oder ins Git-Repository kopieren.
3. **Developers → Webhooks → Add endpoint**: URL `https://avio.cko.pp.ua/api/v1/stripe/webhook`, Ereignisse
   `checkout.session.completed`, `checkout.session.async_payment_succeeded`, `checkout.session.async_payment_failed`,
   `checkout.session.expired`, `charge.refunded`, `charge.dispute.created` (Erstattung/Rückbuchung sperrt die Lizenz). Den *Signing secret* (`whsec_…`) bei `STRIPE_WEBHOOK_SECRET` eintragen.
4. Stack neu starten. Im Admin-Panel unter **Einstellungen** die Preise eintragen (leer = nicht im Angebot).
5. Mit `sk_test_…` und der Stripe-Testkarte `4242 4242 4242 4242` einen Testkauf machen; danach auf `sk_live_…` umstellen
   (dafür einen eigenen Live-Webhook anlegen).

Optional: `STRIPE_AUTOMATIC_TAX: "1"` berechnet die Umsatzsteuer automatisch (Stripe Tax muss im Dashboard aktiv sein).

## Datenquellen für die App (Sport, TMDB, Zusatz-EPG)

Der Server holt Daten, die die App sonst selbst laden müsste, und gibt sie nur an Geräte mit Testphase oder
Lizenz weiter (signierte Anfragen). Die API-Schlüssel stehen dadurch nicht mehr in der APK.

| Variable | Wofür |
|---|---|
| `APISPORTS_KEY` | api-sports.io: Spielpläne, Live-Stand und Logos für Fußball, Basketball, Eishockey, Handball, Volleyball, American Football |
| `SPORTSDB_KEY` | TheSportsDB (Standard `123` = kostenloser Testschlüssel): Tennis, Motorsport, Kampfsport, Darts, Snooker, Radsport, Golf, Rugby … Mit **Premium-Schlüssel** zusätzlich alle Sportarten, die **TV-Sender je Spiel** und Live-Stände (alle 3 Min., `SPORTSDB_LIVE_MINUTES`); Spielplan dann alle 2 h. |
| `TMDB_API_KEY` | Film-/Serien-Infos, Besetzung, Trailer, Altersfreigaben (Cache 7 Tage) |
| `SPORTS_COUNTRIES` | Länder/Wettbewerbe, die übernommen werden (API-Sports-Namen, z. B. `Germany,England,World,Europe`) |
| `APISPORTS_SPORTS` | optional, Standard `football,basketball,hockey,handball,volleyball,american-football` |
| `APISPORTS_DAILY_LIMIT` | optional, Anfragen pro Sportart und Tag (Standard 95, kostenloser Tarif: 100) |
| `APISPORTS_REFRESH_HOURS` / `APISPORTS_LIVE_MINUTES` | optional: Spielplan alle 3 h, während Spielen Live-Stand alle 20 Min. |
| `EPG_COUNTRIES` | optional, z. B. `DE,TR`: diese Länder vorab laden (sonst beim ersten Abruf einer App) |

Ablauf: Spielpläne für heute und morgen werden alle 3 Stunden geholt, solange Spiele laufen zusätzlich der
Live-Stand. Das Zusatz-EPG von epgshare01 wird einmal täglich je Land geladen und in eine kleine Datei
(−3 h bis +36 h) umgewandelt. Den Zustand zeigt das Admin-Panel unter **Einstellungen → Datenquellen**.
Fehlt ein Schlüssel, holt die App diese Daten wie bisher selbst (falls ein Schlüssel eingebaut ist).

## Sichern

Der Ordner `/mnt/user/appdata/avio-server` enthält:

- `avio.db` – Lizenzen, Geräte, Einstellungen
- `signing-key.pem` – **geheimer Schlüssel**. Damit unterschreibt der Server die Lizenzantworten. Der passende
  öffentliche Schlüssel wird in die App eingebaut. Geht diese Datei verloren, erkennen bereits installierte Apps
  den Server nicht mehr. Unbedingt mitsichern und niemandem geben.

## So funktioniert die Lizenzierung

- Die App erzeugt beim ersten Start eine **Geräte-ID** (z. B. `K7Q2-9XFA-3MDP`) und ein geheimes Gerätepasswort.
  Sie meldet sich damit beim Server; neue Geräte bekommen automatisch die **Testphase** (Standard 7 Tage, im
  Admin-Panel einstellbar).
- Gekaufte **Lizenzcodes** (`AVIO-XXXX-XXXX-XXXX`) erstellst du im Admin-Panel: 1 Monat, 1 Jahr, Lifetime oder
  eigene Anzahl Tage, für 1 bis 20 Geräte pro Code. Die Laufzeit beginnt erst bei der Aktivierung.
  Wird ein zweiter Code auf einem Gerät mit noch laufender Lizenz aktiviert, hängt er sich hinten an.
- Der Kunde gibt Geräte-ID und Code auf `/aktivieren` ein (oder scannt den QR-Code in der App).
- Die Antworten an die App sind signiert (ECDSA P-256). Die App prüft die Signatur mit dem öffentlichen Schlüssel
  (Admin-Panel → Einstellungen), damit niemand einen eigenen „Lizenzserver“ vortäuschen kann.

## Sicherheit

- Die App unterschreibt ihre Anfragen mit einem Schlüssel aus dem Android-Keystore (ECDSA P-256, nicht auslesbar).
  Das Geräte-Kennwort wird nur beim allerersten Kontakt geschickt; danach lehnt der Server Anfragen ohne gültige
  Signatur ab. Zeitstempel (± 5 Min.) und Einmal-Nonce verhindern, dass mitgeschnittene Anfragen wiederholt werden.
  Nach einer Neuinstallation: Admin-Panel → Geräte → Aktionen → „Für Neuinstallation freigeben“.

- Admin-Passwort mit scrypt gespeichert, Sitzungs-Cookie `HttpOnly`, `Secure`, `SameSite=Strict`, 12 Stunden gültig.
- Schutz vor Durchprobieren: Anmeldung 8 Versuche / 15 Min., Aktivierung 12 / 10 Min. pro IP.
- Strenge Content-Security-Policy, keine fremden Skripte, keine Cookies für Besucher.
- Optional: Admin-Panel nur aus dem Heimnetz – siehe Kommentar in `nginx/avio.conf`.

## Tests

```bash
cd server
npm test
```

## Noch offen

- **Impressum:** Für eine Website mit Verkauf ist in Deutschland ein Impressum Pflicht (`impressum.html` neben
  `datenschutz.html` ablegen; Vorlage unter `docs/impressum.html`).
