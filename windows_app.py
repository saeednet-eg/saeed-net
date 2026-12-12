#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""The desktop build of نزّلها: runs the same server on this PC and opens it.

Everything it needs is inside the exe (ffmpeg is bundled). Files it downloads
go to %LOCALAPPDATA%\\Nzilha\\downloads and the little local database lives next
to them, so nothing is written to the folder the exe sits in.
"""

import os
import sys
import threading
import webbrowser
from pathlib import Path


def bundle_dir():
    """Where PyInstaller unpacked our templates, static files and ffmpeg."""
    meipass = getattr(sys, "_MEIPASS", "")
    if meipass:
        return Path(meipass)
    return Path(__file__).resolve().parent


BASE = bundle_dir()
APP_DATA = Path(os.environ.get("LOCALAPPDATA") or Path.home()) / "Nzilha"
DOWNLOADS = APP_DATA / "downloads"

os.makedirs(str(DOWNLOADS), exist_ok=True)
os.environ.setdefault("DOWNLOAD_DIR", str(DOWNLOADS))
os.environ.setdefault("SQLITE_PATH", str(APP_DATA / "nzilha.db"))
os.environ.setdefault("SITE_NAME", "نزّلها")
# the bundled ffmpeg has to win over anything else on the machine
os.environ["PATH"] = str(BASE) + os.pathsep + os.environ.get("PATH", "")

PORT = int(os.environ.get("NZILHA_PORT") or 8080)
URL = "http://127.0.0.1:%d/" % PORT

import app as server  # noqa: E402  (imported after the paths above are set)

server.app.template_folder = str(BASE / "templates")
server.app.static_folder = str(BASE / "static")


def open_browser():
    try:
        webbrowser.open(URL)
    except Exception:
        pass


def main():
    print("نزّلها شغال على %s" % URL)
    print("سيب الشاشة دي مفتوحة، وقفلها لما تخلص.")
    threading.Timer(1.5, open_browser).start()
    server.app.run(host="127.0.0.1", port=PORT, debug=False, threaded=True, use_reloader=False)


if __name__ == "__main__":
    main()
