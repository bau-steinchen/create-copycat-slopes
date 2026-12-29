"""Announce the newest GitHub release on Discord once it is live on CurseForge."""
import json
import os
import subprocess
import sys
import urllib.error
import urllib.request
from datetime import datetime, timedelta, timezone

MARKER = "<!-- discord-announced -->"
MAX_AGE = timedelta(days=14)  # never announce old releases by accident
ARTIFACT = "create_copycat_slopes"


def gh(*args):
    return subprocess.run(["gh", *args], check=True, capture_output=True, text=True).stdout


def watch(on):
    """Switch the scheduled watcher (this workflow) on or off."""
    repo = os.environ["REPO"]
    action = "enable" if on else "disable"
    try:
        gh("api", "-X", "PUT", f"repos/{repo}/actions/workflows/announce.yml/{action}")
        print(f"Watcher {'on' if on else 'off'}.")
    except subprocess.CalledProcessError as e:
        print(f"Could not {action} the watcher: {e.stderr.strip()}")


def changelog_section(version):
    """The CHANGELOG.md section of this version (the repo's English notes), or None."""
    try:
        lines = open("CHANGELOG.md", encoding="utf-8").read().splitlines()
    except OSError:
        return None
    out, inside = [], False
    for line in lines:
        if line.startswith("## "):
            if inside:
                break
            inside = f"[{version}]" in line or line[3:].strip().startswith(version)
            continue
        if inside:
            out.append(line)
    text = "\n".join(out).strip()
    return text or None


def release_notes(rel):
    """Notes of one release: its CHANGELOG.md section, else the GitHub release text."""
    return changelog_section(rel["tag_name"].removeprefix("v")) or (rel["body"] or "").replace(MARKER, "").strip()


def is_recent(rel):
    published = datetime.fromisoformat(rel["published_at"].replace("Z", "+00:00"))
    return datetime.now(timezone.utc) - published <= MAX_AGE


def missed_releases(releases):
    """Releases before the newest one that never got their own post, because the next one came too soon."""
    out = []
    for rel in releases[1:]:
        if MARKER in (rel["body"] or "") or not is_recent(rel):
            break
        out.append(rel)
    return out


def cf_get(path):
    req = urllib.request.Request(
        "https://api.curseforge.com" + path,
        headers={"x-api-key": os.environ["CF_API_KEY"], "Accept": "application/json"},
    )
    with urllib.request.urlopen(req, timeout=30) as r:
        return json.load(r)["data"]


def main():
    watch(check())


def check():
    """Returns True while the watcher should keep running."""
    repo = os.environ["REPO"]
    for name in ("CF_API_KEY", "CF_PROJECT_ID", "DISCORD_WEBHOOK_URL"):
        if not os.environ.get(name):
            print(f"{name} is not set, skipping.")
            return False

    releases = json.loads(gh("api", f"repos/{repo}/releases?per_page=5"))
    releases = [r for r in releases if not r["draft"]]
    if not releases:
        print("No release yet.")
        return False
    rel = releases[0]
    tag, body = rel["tag_name"], rel["body"] or ""
    if MARKER in body:
        print(f"{tag} was already announced.")
        return False
    if not is_recent(rel):
        print(f"{tag} is older than {MAX_AGE.days} days, not announcing.")
        return False

    version = tag.removeprefix("v")
    project = os.environ["CF_PROJECT_ID"]
    try:
        mod = cf_get(f"/v1/mods/{project}")
        files = cf_get(f"/v1/mods/{project}/files?pageSize=50")
    except urllib.error.HTTPError as e:
        # 403/404 while the project itself is still in moderation.
        print(f"CurseForge API answered {e.code}, trying again later.")
        return True
    wanted = f"{ARTIFACT}-{version}.jar"
    file = next((f for f in files if f["fileName"] == wanted and f.get("isAvailable")), None)
    if not file:
        print(f"{wanted} is not approved on CurseForge yet, trying again later.")
        return True

    site = mod["links"]["websiteUrl"].rstrip("/")
    notes = release_notes(rel) or "No release notes."
    for old in missed_releases(releases):
        print(f"{old['tag_name']} was never announced, adding its notes.")
        notes += f"\n\n## New in {old['tag_name'].removeprefix('v')}\n\n{release_notes(old)}"
    if len(notes) > 3500:
        notes = notes[:3500] + "\n…"
    beta = " (Beta)" if rel["prerelease"] else ""
    payload = {
        "username": mod["name"],
        "avatar_url": mod.get("logo", {}).get("thumbnailUrl"),
        "content": f"**{mod['name']} {version}{beta}** is out!",
        "embeds": [{
            "title": f"{mod['name']} {version}{beta}",
            "url": f"{site}/files/{file['id']}",
            "description": notes,
            "color": 0xE0A040,
            "fields": [
                {"name": "CurseForge", "value": f"[Download]({site}/files/{file['id']})", "inline": True},
                {"name": "GitHub", "value": f"[Release]({rel['html_url']})", "inline": True},
            ],
        }],
    }
    req = urllib.request.Request(
        os.environ["DISCORD_WEBHOOK_URL"],
        data=json.dumps(payload).encode(),
        headers={"Content-Type": "application/json", "User-Agent": "release-announcer"},
        method="POST",
    )
    urllib.request.urlopen(req, timeout=30).read()
    gh("api", "-X", "PATCH", f"repos/{repo}/releases/{rel['id']}", "-f", f"body={body.rstrip()}\n\n{MARKER}\n")
    print(f"Announced {tag} on Discord.")
    return False


if __name__ == "__main__":
    sys.exit(main())
