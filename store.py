# -*- coding: utf-8 -*-
"""Accounts, sessions and download history for Saeed net.

Uses Postgres when DATABASE_URL is set (hosted, durable), and a local SQLite
file otherwise so the app still runs on a laptop.
"""

import datetime
import hashlib
import hmac
import os
import secrets
import sqlite3

DATABASE_URL = (os.environ.get("DATABASE_URL") or "").strip()
IS_PG = DATABASE_URL.startswith("postgres")
SQLITE_PATH = os.environ.get("SQLITE_PATH") or "/tmp/saeed-net.db"
PBKDF2_ROUNDS = int(os.environ.get("PBKDF2_ROUNDS") or "120000")

if IS_PG:
    import psycopg2  # noqa: F401  (installed in the image)

PH = "%s" if IS_PG else "?"


def now():
    return datetime.datetime.now(datetime.timezone.utc).isoformat(timespec="seconds")


def _connect():
    if IS_PG:
        import psycopg2
        return psycopg2.connect(DATABASE_URL, connect_timeout=10)
    conn = sqlite3.connect(SQLITE_PATH, timeout=10)
    conn.row_factory = sqlite3.Row
    return conn


def _rows(cur):
    cols = [d[0] for d in cur.description]
    return [dict(zip(cols, row)) for row in cur.fetchall()]


def run(sql, params=(), fetch=None):
    """Run one statement. fetch: None, 'one' or 'all'."""
    if not IS_PG:
        sql = sql.replace("%s", "?")
    conn = _connect()
    try:
        cur = conn.cursor()
        cur.execute(sql, params)
        if fetch == "one":
            rows = _rows(cur)
            return rows[0] if rows else None
        if fetch == "all":
            return _rows(cur)
        conn.commit()
        return None
    finally:
        conn.close()


def init():
    """Create the tables once. Safe to call on every start."""
    idcol = "SERIAL PRIMARY KEY" if IS_PG else "INTEGER PRIMARY KEY AUTOINCREMENT"
    # accounts moved from email to username; the old table only ever held test rows
    try:
        cols = {c["name"] for c in (run("SELECT * FROM users LIMIT 1", fetch="all") or [])
                } if False else set()
        existing = run("SELECT column_name AS name FROM information_schema.columns "
                       "WHERE table_name = 'users'", fetch="all") if IS_PG else \
                   run("SELECT name FROM pragma_table_info('users')", fetch="all")
        names = {row["name"] for row in (existing or [])}
        if names and "username" not in names:
            run("DROP TABLE IF EXISTS sessions")
            run("DROP TABLE IF EXISTS history")
            run("DROP TABLE IF EXISTS users")
    except Exception:  # noqa: BLE001 - a missing table just means nothing to migrate
        pass
    run(f"CREATE TABLE IF NOT EXISTS users ("
        f"id {idcol}, username TEXT UNIQUE NOT NULL, pw TEXT NOT NULL, "
        f"created_at TEXT NOT NULL)")
    run("CREATE TABLE IF NOT EXISTS sessions ("
        "token TEXT PRIMARY KEY, user_id INTEGER NOT NULL, created_at TEXT NOT NULL)")
    run(f"CREATE TABLE IF NOT EXISTS history ("
        f"id {idcol}, user_id INTEGER NOT NULL, url TEXT, title TEXT, "
        f"quality TEXT, size INTEGER, created_at TEXT NOT NULL)")


# --------------------------------------------------------------------------- #
# passwords
# --------------------------------------------------------------------------- #
def hash_password(password):
    salt = secrets.token_bytes(16)
    dk = hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), salt, PBKDF2_ROUNDS)
    return f"pbkdf2_sha256${PBKDF2_ROUNDS}${salt.hex()}${dk.hex()}"


def check_password(password, stored):
    try:
        algo, rounds, salt, digest = (stored or "").split("$")
        if algo != "pbkdf2_sha256":
            return False
        dk = hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"),
                                 bytes.fromhex(salt), int(rounds))
        return hmac.compare_digest(dk.hex(), digest)
    except (ValueError, TypeError):
        return False


# --------------------------------------------------------------------------- #
# users and sessions
# --------------------------------------------------------------------------- #
class NameTaken(Exception):
    pass


def create_user(username, password):
    username = username.strip().lower()
    try:
        run("INSERT INTO users (username, pw, created_at) VALUES (%s, %s, %s)",
            (username, hash_password(password), now()))
    except Exception as exc:  # unique violation differs per driver
        if "unique" in str(exc).lower() or "duplicate" in str(exc).lower():
            raise NameTaken() from exc
        raise
    return find_user(username)


def find_user(username):
    return run("SELECT id, username, pw FROM users WHERE username = %s",
               ((username or "").strip().lower(),), fetch="one")


def count_users():
    row = run("SELECT COUNT(*) AS n FROM users", fetch="one")
    return int(row["n"]) if row else 0


def create_session(user_id):
    token = secrets.token_urlsafe(32)
    run("INSERT INTO sessions (token, user_id, created_at) VALUES (%s, %s, %s)",
        (token, user_id, now()))
    return token


def user_for_token(token):
    if not token:
        return None
    return run("SELECT u.id, u.username FROM sessions s JOIN users u ON u.id = s.user_id "
               "WHERE s.token = %s", (token,), fetch="one")


def delete_session(token):
    if token:
        run("DELETE FROM sessions WHERE token = %s", (token,))


def add_history(user_id, url, title, quality, size):
    run("INSERT INTO history (user_id, url, title, quality, size, created_at) "
        "VALUES (%s, %s, %s, %s, %s, %s)",
        (user_id, url, title, quality, int(size or 0), now()))


def history_for(user_id, limit=50):
    return run("SELECT url, title, quality, size, created_at FROM history "
               "WHERE user_id = %s ORDER BY id DESC LIMIT %s", (user_id, limit), fetch="all")
