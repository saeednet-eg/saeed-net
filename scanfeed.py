"""The card scanner's update feed.

The Android app asks one small question: which build is the newest? This
module answers it from the APKs themselves, so the numbers can never drift
from the file people download.

It is written twice from the same source: as a static JSON file on the Pages
mirror (which never sleeps) and as /api/scan/latest on the site (a fallback).
"""

import json
import re
from pathlib import Path

import apkcheck

APP_DIR = Path(__file__).resolve().parent / "static" / "app"
PAGES_DOWNLOAD = "https://saeednet-eg.github.io/saeed-net/download/"
NOTES_FILE = APP_DIR / "scan-notes.txt"
SCAN_FILE_RE = re.compile(r"^scan-([0-9][0-9A-Za-z._-]*)\.apk$")
SCANNER_PACKAGE = "com.saeed.idscan"


def notes():
    """The one line shown for the newest build, kept next to the APKs."""
    try:
        return NOTES_FILE.read_text(encoding="utf-8").strip()
    except OSError:
        return ""


def builds():
    """Every scanner APK in static/app, newest last."""
    rows = []
    for path in APP_DIR.glob("scan-*.apk"):
        match = SCAN_FILE_RE.match(path.name)
        if not match:
            continue
        try:
            info = apkcheck.manifest_from_apk_path(path)
        except apkcheck.ApkError:
            continue
        code = info.get("version_code")
        if not isinstance(code, int):
            continue
        if info.get("package") not in (None, SCANNER_PACKAGE):
            continue
        rows.append({"file": path.name,
                     "version_code": code,
                     "version_name": info.get("version_name") or match.group(1)})
    rows.sort(key=lambda row: row["version_code"])
    return rows


def feed():
    """The JSON the app reads. Raises when there is no build to point at."""
    rows = builds()
    if not rows:
        raise RuntimeError("مفيش نسخة سكان في static/app")
    newest = rows[-1]
    return {"versionCode": newest["version_code"],
            "versionName": newest["version_name"],
            "url": PAGES_DOWNLOAD + newest["file"],
            "notes": notes()}


if __name__ == "__main__":
    print(json.dumps(feed(), ensure_ascii=False))
