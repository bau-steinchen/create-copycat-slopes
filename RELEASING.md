# Release-Prozess

Releases laufen automatisch über [release-please](https://github.com/googleapis/release-please)
und GitHub Actions. Die Release Notes und `CHANGELOG.md` entstehen aus den Commit-Nachrichten.

## Einmalige Einrichtung

1. **CurseForge-Token**: auf CurseForge unter *Account → API Tokens* einen Token erstellen und im Repo unter
   *Settings → Secrets and variables → Actions → Secrets* als `CURSEFORGE_TOKEN` speichern.
2. **CurseForge-Projekt-ID**: die Zahl aus *About Project* auf der CurseForge-Projektseite unter
   *Settings → Secrets and variables → Actions → Variables* als `CURSEFORGE_PROJECT_ID` speichern
   (ein Secret mit diesem Namen geht auch).
3. **Actions dürfen PRs öffnen**: unter *Settings → Actions → General → Workflow permissions*
   „Read and write permissions“ und „Allow GitHub Actions to create and approve pull requests“ anhaken.
   Sonst kann release-please den Release-PR nicht anlegen.

## Commit-Nachrichten (Conventional Commits)

Nur diese Präfixe landen in den Release Notes und bestimmen die nächste Version:

| Präfix | Bedeutung | Version (solange < 1.0) |
|---|---|---|
| `feat: …` | neue Funktion | 0.0.3 → 0.0.4 |
| `fix: …` | Fehlerbehebung | 0.0.3 → 0.0.4 |
| `feat!: …` oder `BREAKING CHANGE:` im Text | inkompatible Änderung | 0.0.3 → 0.1.0 |
| `docs:`, `chore:`, `ci:`, `refactor:`, `test:`, `build:` | erscheint nicht in den Notes | keine |

Beim Mergen eines PRs per **Squash** wird der PR-Titel zur Commit-Nachricht, also den PR-Titel im selben Format
schreiben, z. B. `feat: Gleisbett-Planer für Schienensteigungen`.

## Discord-Ankündigung (optional)

`announce.yml` postet ein neues Release in Discord, aber erst, wenn die Datei auf CurseForge freigegeben und
herunterladbar ist. Ein neuer Upload schaltet den Watcher ein: er prüft sofort und dann alle 30 Minuten. Sobald die
Ankündigung raus ist, schaltet er sich selbst wieder ab (spätestens nach 14 Tagen oder wenn ein Secret fehlt).
Zwischen zwei Releases läuft also nichts. Jedes Release wird nur einmal angekündigt (danach steht ein unsichtbarer
Marker in den GitHub Release Notes).

Benötigte Secrets:
- `DISCORD_WEBHOOK_URL`: Discord → Kanal bearbeiten → Integrationen → Webhooks → Neuer Webhook → URL kopieren.
- `CURSEFORGE_API_KEY`: kostenloser Key für die CurseForge Core API von https://console.curseforge.com
  (nicht der Upload-Token).

Fehlt eins davon, überspringt der Workflow die Ankündigung einfach. Manuell starten: *Actions → Announce on Discord → Run workflow*.

## Ein Release auslösen

1. Änderungen landen auf `master`. release-please öffnet bzw. aktualisiert dann einen PR
   **„chore(master): release 0.0.x“** mit neuer Version in `gradle.properties` und dem neuen Abschnitt in `CHANGELOG.md`.
2. Wenn du veröffentlichen willst: diesen Release-PR mergen. Das ist der einzige manuelle Schritt.
3. Danach passiert automatisch:
   - Tag `v0.0.x` und GitHub Release mit den Release Notes,
   - `./gradlew build`, die JAR wird an das GitHub Release gehängt,
   - Upload zu CurseForge mit Changelog, Release-Typ, Game Version 1.21.1, Loader NeoForge, Java 21
     und den Abhängigkeiten Create (required), Copycats+ (required) und JEI (optional).

Ein bestehendes Release lässt sich erneut hochladen über *Actions → Publish → Run workflow* mit dem Tag, z. B. `v0.0.3`.

## Beta oder Release

In `gradle.properties`:

```properties
release_type=beta
```

Erlaubt sind `alpha`, `beta` und `release`. Bei `alpha`/`beta` wird die Datei auf CurseForge als Beta markiert und das
GitHub Release als *Pre-release*. Für die erste stabile Version einfach auf `release` umstellen.
