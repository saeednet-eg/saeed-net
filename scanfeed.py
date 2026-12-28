"""The update feeds the Android apps read.

Each app asks one small question: which build is the newest? This module
answers it from the APKs themselves, so the numbers can never drift from the
file people download.

Each feed is written twice from the same source: as a static JSON file on the
Pages mirror (which never sleeps) and as an /api/... route on the site (a
fallback).
"""

import json
import re
import sys
from pathlib import Path

import apkcheck

APP_DIR = Path(__file__).resolve().parent / "static" / "app"
PAGES_DOWNLOAD = "https://saeednet-eg.github.io/saeed-net/download/"

# name prefix -> (package, notes file)
FEEDS = {
    "scan": ("com.saeed.idscan", "scan-notes.txt"),
    "monabbeh": ("com.saeed.monabbeh", "monabbeh-notes.txt"),
    "zolma": ("com.saeed.zolma", "zolma-notes.txt"),
    "musiqa": ("com.saeed.musiqa", "musiqa-notes.txt"),
    "privacy": ("com.saeed.privacy", "privacy-notes.txt"),
}
FILE_RE = re.compile(r"^(scan|monabbeh|zolma|musiqa|privacy)-([0-9][0-9A-Za-z._-]*)\.apk$")


def notes(name):
    """The one line shown for the newest build, kept next to the APKs."""
    try:
        return (APP_DIR / FEEDS[name][1]).read_text(encoding="utf-8").strip()
    except (OSError, KeyError):
        return ""


def builds(name):
    """Every APK of this app in static/app, newest last."""
    if name not in FEEDS:
        raise KeyError(name)
    package = FEEDS[name][0]
    rows = []
    for path in APP_DIR.glob(name + "-*.apk"):
        match = FILE_RE.match(path.name)
        if not match:
            continue
        try:
            info = apkcheck.manifest_from_apk_path(path)
        except apkcheck.ApkError:
            continue
        code = info.get("version_code")
        if not isinstance(code, int):
            continue
        if info.get("package") not in (None, package):
            continue
        rows.append({"file": path.name,
                     "version_code": code,
                     "version_name": info.get("version_name") or match.group(2)})
    rows.sort(key=lambda row: row["version_code"])
    return rows


def feed(name="scan"):
    """The JSON the app reads. Raises when there is no build to point at."""
    rows = builds(name)
    if not rows:
        raise RuntimeError("مفيش نسخة %s في static/app" % name)
    newest = rows[-1]
    return {"versionCode": newest["version_code"],
            "versionName": newest["version_name"],
            "url": PAGES_DOWNLOAD + newest["file"],
            "notes": notes(name)}


if __name__ == "__main__":
    which = sys.argv[1] if len(sys.argv) > 1 else "scan"
    print(json.dumps(feed(which), ensure_ascii=False))
