# Release process

Releases are automated with [release-please](https://github.com/googleapis/release-please) and GitHub Actions.
Release notes and `CHANGELOG.md` are generated from the commit messages.

The project language is English: commit messages, PR titles, release notes and announcements are written in English.

## One-time setup

1. **CurseForge upload token**: create one on CurseForge under *Account → API Tokens* and store it in the repository under
   *Settings → Secrets and variables → Actions → Secrets* as `CURSEFORGE_TOKEN`.
2. **CurseForge project ID**: the number from *About Project* on the CurseForge project page, stored under
   *Settings → Secrets and variables → Actions → Variables* as `CURSEFORGE_PROJECT_ID` (a secret with that name works too).
3. **Let Actions open PRs**: under *Settings → Actions → General → Workflow permissions* enable
   "Read and write permissions" and "Allow GitHub Actions to create and approve pull requests".
   Otherwise release-please cannot open the release PR.

## Commit messages (Conventional Commits)

Only these prefixes end up in the release notes and decide the next version:

| Prefix | Meaning | Version (while < 1.0) |
|---|---|---|
| `feat: …` | new feature | 0.0.3 → 0.0.4 |
| `fix: …` | bug fix | 0.0.3 → 0.0.4 |
| `feat!: …` or `BREAKING CHANGE:` in the body | incompatible change | 0.0.3 → 0.1.0 |
| `docs:`, `chore:`, `ci:`, `refactor:`, `test:`, `build:` | not shown in the notes | none |

When a PR is merged with **squash**, the PR title becomes the commit message, so write the PR title in the same format,
e.g. `feat: add track bed planner for track slopes`.

## Discord announcement

`announce.yml` posts a new release to Discord, but only once its file is approved and downloadable on CurseForge.
A new upload switches the watcher on: it checks right away and then about every 15 minutes (GitHub may skip some scheduled runs). Once the announcement is posted
it switches itself off again (at the latest after 14 days, or if a secret is missing), so nothing runs between
releases. Each release is announced only once (a hidden marker is added to the GitHub release notes afterwards).
If a new release follows before the previous one was announced, there is one post for the newest version that also
lists the changes of the skipped one.

The message contains the project name and logo, "**<name> <version> (Beta)** is out!", the release notes and links to
CurseForge and GitHub. To change the notes, edit the GitHub release before CurseForge approves the file.

Required secrets:
- `DISCORD_WEBHOOK_URL`: Discord → Edit Channel → Integrations → Webhooks → New Webhook → Copy URL.
- `CURSEFORGE_API_KEY`: free key for the CurseForge Core API from https://console.curseforge.com
  (not the upload token).

Run it by hand: *Actions → Announce on Discord → Run workflow*.

## Making a release

1. Changes land on `master`. release-please then opens or updates a PR **"chore(master): release 0.0.x"** with the new
   version in `gradle.properties` and the new section in `CHANGELOG.md`.
2. When you want to publish: merge that release PR. This is the only manual step.
3. Then, automatically:
   - tag `v0.0.x` and a GitHub release with the release notes,
   - `./gradlew build`, the jar is attached to the GitHub release,
   - upload to CurseForge with changelog, release type, game version 1.21.1, NeoForge, Java 21
     and the dependencies Create (required), Copycats+ (required) and JEI (optional),
   - the Discord watcher starts.

An existing release can be uploaded again via *Actions → Publish → Run workflow* with its tag, e.g. `v0.0.3`.

## Beta or release

In `gradle.properties`:

```properties
release_type=release
```

Allowed values are `alpha`, `beta` and `release`. With `alpha`/`beta` the file is marked as beta on CurseForge and the
GitHub release as a *pre-release*. It is `release` since 0.1.0.
