#!/usr/bin/env bash
set -e
cd "$(dirname "$0")"
python3 -m pip install -r requirements.txt
PORT="${PORT:-8080}" python3 app.py
