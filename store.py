# -*- coding: utf-8 -*-
"""Accounts, sessions and download history for Saeed net.

Uses Postgres when DATABASE_URL is set (hosted, durable), and a local SQLite
file otherwise so the app still runs on a laptop.
"""

import datetime
import re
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
    run("CREATE TABLE IF NOT EXISTS settings (key TEXT PRIMARY KEY, value TEXT)")
    run(f"CREATE TABLE IF NOT EXISTS support_threads ("
        f"id {idcol}, token TEXT UNIQUE NOT NULL, user_id INTEGER, name TEXT, "
        f"created_at TEXT NOT NULL, updated_at TEXT NOT NULL, last_from TEXT)")
    run(f"CREATE TABLE IF NOT EXISTS support_messages ("
        f"id {idcol}, thread_id INTEGER NOT NULL, from_role TEXT NOT NULL, "
        f"body TEXT NOT NULL, created_at TEXT NOT NULL, "
        f"seen_owner INTEGER DEFAULT 0, seen_visitor INTEGER DEFAULT 0)")
    run(f"CREATE TABLE IF NOT EXISTS folders ("
        f"id {idcol}, user_id INTEGER NOT NULL, name TEXT NOT NULL, created_at TEXT NOT NULL)")
    for col in ("is_admin", "disabled"):
        try:
            run(f"ALTER TABLE users ADD COLUMN {col} INTEGER DEFAULT 0")
        except Exception:  # noqa: BLE001 - the column is already there
            pass
    for col, kind in (("kind", "TEXT"), ("folder_id", "INTEGER")):
        try:
            run(f"ALTER TABLE history ADD COLUMN {col} {kind}")
        except Exception:  # noqa: BLE001 - the column is already there
            pass
    # invites and the points shop
    try:
        run("ALTER TABLE withdrawals ADD COLUMN ref TEXT")
    except Exception:  # noqa: BLE001 - already there
        pass
    for col, kind in (("phone", "TEXT"), ("plan", "TEXT"), ("plan_until", "TEXT"),
                      ("invite_code", "TEXT"), ("points", "INTEGER DEFAULT 0"),
                      ("invited_by", "INTEGER"), ("active_theme", "TEXT"),
                      ("signup_ip", "TEXT"), ("flagged", "INTEGER DEFAULT 0"),
                      ("flag_note", "TEXT"), ("invite_paid", "INTEGER DEFAULT 0"),
                      ("badge", "INTEGER DEFAULT 0"), ("handle", "TEXT"),
                      ("check_kind", "TEXT"), ("avatar", "TEXT"), ("cover", "TEXT"),
                      ("handle_set_at", "TEXT")):
        try:
            run(f"ALTER TABLE users ADD COLUMN {col} {kind}")
        except Exception:  # noqa: BLE001 - the column is already there
            pass
    try:
        run("CREATE UNIQUE INDEX IF NOT EXISTS users_invite_code_idx "
            "ON users (invite_code)")
    except Exception:  # noqa: BLE001 - index already exists or old rows clash
        pass
    try:
        run("CREATE UNIQUE INDEX IF NOT EXISTS users_handle_idx ON users (LOWER(handle)) "
            "WHERE handle IS NOT NULL AND handle <> ''")
    except Exception:  # noqa: BLE001 - index already exists
        pass
    run(f"CREATE TABLE IF NOT EXISTS unlocks ("
        f"id {idcol}, user_id INTEGER NOT NULL, theme_id TEXT NOT NULL, "
        f"created_at TEXT NOT NULL)")
    run(f"CREATE TABLE IF NOT EXISTS withdrawals ("
        f"id {idcol}, user_id INTEGER NOT NULL, points INTEGER NOT NULL, "
        f"egp REAL NOT NULL, method TEXT NOT NULL, wallet TEXT NOT NULL, "
        f"status TEXT NOT NULL, created_at TEXT NOT NULL, decided_at TEXT, note TEXT)")
    run(f"CREATE TABLE IF NOT EXISTS points_ledger ("
        f"id {idcol}, user_id INTEGER NOT NULL, delta INTEGER NOT NULL, "
        f"reason TEXT, balance_after INTEGER, actor TEXT, created_at TEXT NOT NULL)")
    run(f"CREATE TABLE IF NOT EXISTS push_subs ("
        f"id {idcol}, user_id INTEGER NOT NULL, endpoint TEXT NOT NULL, "
        f"p256dh TEXT, auth TEXT, ua TEXT, created_at TEXT NOT NULL)")
    run(f"CREATE TABLE IF NOT EXISTS notices ("
        f"id {idcol}, title TEXT NOT NULL, body TEXT NOT NULL, audience TEXT NOT NULL, "
        f"target_user INTEGER, created_at TEXT NOT NULL)")
    run(f"CREATE TABLE IF NOT EXISTS notice_reads ("
        f"id {idcol}, notice_id INTEGER NOT NULL, user_id INTEGER NOT NULL, "
        f"read_at TEXT NOT NULL)")
    run(f"CREATE TABLE IF NOT EXISTS guest_uses ("
        f"id {idcol}, guest_id TEXT NOT NULL, ip TEXT, created_at TEXT NOT NULL)")
    run(f"CREATE TABLE IF NOT EXISTS download_events ("
        f"id {idcol}, host TEXT, title TEXT, user_id INTEGER, kind TEXT, "
        f"created_at TEXT NOT NULL)")
    run(f"CREATE TABLE IF NOT EXISTS app_opens ("
        f"id {idcol}, day TEXT NOT NULL, dev TEXT NOT NULL, created_at TEXT NOT NULL)")
    try:
        run("CREATE INDEX IF NOT EXISTS app_opens_day_idx ON app_opens (day)")
    except Exception:  # noqa: BLE001 - index already there
        pass
    run(f"CREATE TABLE IF NOT EXISTS pro_requests ("
        f"id {idcol}, user_id INTEGER NOT NULL, note TEXT, status TEXT NOT NULL, "
        f"created_at TEXT NOT NULL, decided_at TEXT)")
    run(f"CREATE TABLE IF NOT EXISTS password_resets ("
        f"id {idcol}, user_id INTEGER NOT NULL, phone TEXT, created_at TEXT NOT NULL, "
        "status TEXT NOT NULL, token TEXT, token_expires_at TEXT, used_at TEXT)")
    run(f"CREATE TABLE IF NOT EXISTS media_posts ("
        f"id {idcol}, user_id INTEGER NOT NULL, mime TEXT, filename TEXT, bytes INTEGER, "
        "caption TEXT, data BYTEA, created_at TEXT NOT NULL, "
        "hidden INTEGER DEFAULT 0, reported INTEGER DEFAULT 0)")
    for col in ("hidden", "reported"):
        try:
            run(f"ALTER TABLE media_posts ADD COLUMN {col} INTEGER DEFAULT 0")
        except Exception:  # noqa: BLE001 - already there
            pass
    run(f"CREATE TABLE IF NOT EXISTS media_likes ("
        f"id {idcol}, post_id INTEGER NOT NULL, user_id INTEGER NOT NULL, "
        "created_at TEXT NOT NULL)")
    run("CREATE UNIQUE INDEX IF NOT EXISTS media_likes_pair_idx "
        "ON media_likes (post_id, user_id)")
    run(f"CREATE TABLE IF NOT EXISTS media_comments ("
        f"id {idcol}, post_id INTEGER NOT NULL, user_id INTEGER NOT NULL, "
        "body TEXT NOT NULL, created_at TEXT NOT NULL)")
    run("CREATE TABLE IF NOT EXISTS upload_locks (user_id INTEGER PRIMARY KEY, "
        "started_at TEXT)")
    run(f"CREATE TABLE IF NOT EXISTS wheel_spins ("
        f"id {idcol}, user_id INTEGER NOT NULL, prize_key TEXT, prize_label TEXT, "
        "points INTEGER DEFAULT 0, created_at TEXT NOT NULL)")
    run(f"CREATE TABLE IF NOT EXISTS follows ("
        f"id {idcol}, follower_id INTEGER NOT NULL, following_id INTEGER NOT NULL, "
        "created_at TEXT NOT NULL)")
    run("CREATE UNIQUE INDEX IF NOT EXISTS follows_pair_idx "
        "ON follows (follower_id, following_id)")
    run(f"CREATE TABLE IF NOT EXISTS reset_ips ("
        f"id {idcol}, ip TEXT, created_at TEXT NOT NULL)")
    run(f"CREATE TABLE IF NOT EXISTS monabbeh_releases ("
        f"id {idcol}, version TEXT NOT NULL, notes TEXT, filename TEXT NOT NULL, "
        "bytes INTEGER NOT NULL, sha256 TEXT NOT NULL, data BYTEA, "
        "created_at TEXT NOT NULL, uploaded_by INTEGER)")
    run("CREATE UNIQUE INDEX IF NOT EXISTS monabbeh_releases_version_idx "
        "ON monabbeh_releases (version)")
    try:
        run("ALTER TABLE monabbeh_releases ADD COLUMN version_code INTEGER")
    except Exception:  # noqa: BLE001 - already there
        pass
    run(f"CREATE TABLE IF NOT EXISTS otp_codes ("
        f"id {idcol}, phone TEXT NOT NULL, code_hash TEXT NOT NULL, "
        f"expires_at TEXT NOT NULL, attempts INTEGER DEFAULT 0, "
        f"used INTEGER DEFAULT 0, created_at TEXT NOT NULL)")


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


def create_user(username, password, signup_ip=""):
    username = username.strip().lower()
    try:
        run("INSERT INTO users (username, pw, created_at, signup_ip) VALUES (%s, %s, %s, %s)",
            (username, hash_password(password), now(), (signup_ip or "")[:64]))
    except Exception as exc:  # unique violation differs per driver
        if "unique" in str(exc).lower() or "duplicate" in str(exc).lower():
            raise NameTaken() from exc
        raise
    return find_user(username)


def signups_from_ip(ip, exclude_user_id=0):
    if not ip:
        return 0
    row = run("SELECT COUNT(*) AS n FROM users WHERE signup_ip = %s AND id <> %s",
              (ip, int(exclude_user_id or 0)), fetch="one") or {}
    return int(row.get("n") or 0)


def ip_needs_review(ip, limit=2):
    """True once an IP has more than `limit` accounts: the next one goes to review."""
    return signups_from_ip(ip) >= int(limit)


def set_flag(user_id, flag, note=""):
    run("UPDATE users SET flagged = %s, flag_note = %s WHERE id = %s",
        (int(flag), (note or "")[:200], user_id))


def flagged_users(limit=200):
    return run("SELECT u.id, u.username, u.created_at, u.signup_ip, u.invited_by, "
               "i.username AS inviter, COALESCE(u.flag_note,'') AS flag_note, "
               "(SELECT COUNT(*) FROM users s WHERE s.signup_ip = u.signup_ip) AS same_ip "
               "FROM users u LEFT JOIN users i ON i.id = u.invited_by "
               "WHERE COALESCE(u.flagged,0) = 1 ORDER BY u.id DESC LIMIT %s",
               (limit,), fetch="all")


def flagged_count():
    row = run("SELECT COUNT(*) AS n FROM users WHERE COALESCE(flagged,0) = 1",
              fetch="one") or {}
    return int(row.get("n") or 0)


def wallet_owner(wallet):
    """Which account already used this wallet number, if any."""
    w = (wallet or "").strip()
    if not w:
        return None
    return run("SELECT user_id FROM withdrawals WHERE wallet = %s ORDER BY id ASC LIMIT 1",
               (w,), fetch="one")


def find_user(username):
    return run("SELECT id, username, pw, COALESCE(is_admin,0) AS is_admin, "
               "COALESCE(disabled,0) AS disabled, invite_code, "
               "COALESCE(points,0) AS points, COALESCE(active_theme,'') AS active_theme "
               "FROM users WHERE username = %s",
               ((username or "").strip().lower(),), fetch="one")


def user_by_username(name):
    """A public profile row, matched case-insensitively like sign-in."""
    nm = (name or "").strip()
    if not nm:
        return None
    return run("SELECT id, username, COALESCE(badge,0) AS badge, "
               "COALESCE(is_admin,0) AS is_admin, COALESCE(points,0) AS points, "
               "COALESCE(handle,'') AS handle, COALESCE(check_kind,'') AS check_kind, "
               "(avatar IS NOT NULL AND avatar <> '') AS has_avatar, "
               "(cover IS NOT NULL AND cover <> '') AS has_cover, created_at "
               "FROM users WHERE LOWER(username) = LOWER(%s) OR LOWER(handle) = LOWER(%s) "
               "LIMIT 1", (nm, nm), fetch="one")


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


def add_history(user_id, url, title, quality, size, kind=""):
    run("INSERT INTO history (user_id, url, title, quality, size, created_at, kind) "
        "VALUES (%s, %s, %s, %s, %s, %s, %s)",
        (user_id, url, title, quality, int(size or 0), now(), (kind or "")[:8]))


def history_for(user_id, limit=50):
    return run("SELECT url, title, quality, size, created_at FROM history "
               "WHERE user_id = %s ORDER BY id DESC LIMIT %s", (user_id, limit), fetch="all")


# --------------------------------------------------------------------------- #
# settings
# --------------------------------------------------------------------------- #
def get_setting(key, default=""):
    row = run("SELECT value FROM settings WHERE key = %s", (key,), fetch="one")
    return row["value"] if row else default


def set_setting(key, value):
    existing = run("SELECT key FROM settings WHERE key = %s", (key,), fetch="one")
    if existing:
        run("UPDATE settings SET value = %s WHERE key = %s", (str(value), key))
    else:
        run("INSERT INTO settings (key, value) VALUES (%s, %s)", (key, str(value)))


# --------------------------------------------------------------------------- #
# admin
# --------------------------------------------------------------------------- #
def set_admin(user_id, flag=1):
    run("UPDATE users SET is_admin = %s WHERE id = %s", (int(flag), user_id))


def user_by_id(user_id):
    return run("SELECT id, username, pw, is_admin, disabled, created_at, invite_code, "
               "COALESCE(points,0) AS points, invited_by, active_theme, phone, "
               "COALESCE(plan,'') AS plan, plan_until, COALESCE(badge,0) AS badge, "
               "COALESCE(handle,'') AS handle, COALESCE(check_kind,'') AS check_kind, "
               "(avatar IS NOT NULL AND avatar <> '') AS has_avatar, "
               "(cover IS NOT NULL AND cover <> '') AS has_cover FROM users "
               "WHERE id = %s", (user_id,), fetch="one")


def list_users(search="", limit=200):
    base = ("SELECT u.id, u.username, u.is_admin, u.disabled, u.created_at, u.invite_code, "
            "COALESCE(u.points,0) AS points, u.active_theme, COALESCE(u.flagged,0) AS flagged, "
            "COALESCE(u.badge,0) AS badge, COALESCE(u.handle,'') AS handle, "
            "COALESCE(u.check_kind,'') AS check_kind, "
            "(u.avatar IS NOT NULL AND u.avatar <> '') AS has_avatar, "
            "(SELECT COUNT(*) FROM users i WHERE i.invited_by = u.id) AS invited, "
            "COUNT(h.id) AS downloads, MAX(h.created_at) AS last_download "
            "FROM users u LEFT JOIN history h ON h.user_id = u.id ")
    group = ("GROUP BY u.id, u.username, u.is_admin, u.disabled, u.created_at, "
             "u.invite_code, u.points, u.active_theme, u.flagged, u.badge ")
    if search:
        sql = base + "WHERE u.username LIKE %s " + group + "ORDER BY u.id DESC LIMIT %s"
        return run(sql, ("%" + search.lower() + "%", limit), fetch="all")
    sql = base + group + "ORDER BY u.id DESC LIMIT %s"
    return run(sql, (limit,), fetch="all")


def set_disabled(user_id, flag):
    run("UPDATE users SET disabled = %s WHERE id = %s", (int(flag), user_id))


def delete_user(user_id):
    run("DELETE FROM sessions WHERE user_id = %s", (user_id,))
    run("DELETE FROM history WHERE user_id = %s", (user_id,))
    try:
        run("DELETE FROM unlocks WHERE user_id = %s", (user_id,))
    except Exception:  # noqa: BLE001
        pass
    try:
        run("DELETE FROM withdrawals WHERE user_id = %s", (user_id,))
    except Exception:  # noqa: BLE001
        pass
    try:
        run("DELETE FROM points_ledger WHERE user_id = %s", (user_id,))
    except Exception:  # noqa: BLE001
        pass
    run("DELETE FROM users WHERE id = %s", (user_id,))


# --------------------------------------------------------------------------- #
# invites and points
# --------------------------------------------------------------------------- #
INVITE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"


def new_invite_code(n=6):
    return "".join(secrets.choice(INVITE_ALPHABET) for _ in range(n))


def ensure_invite_code(user_id):
    row = run("SELECT invite_code FROM users WHERE id = %s", (user_id,), fetch="one")
    if row and row.get("invite_code"):
        return row["invite_code"]
    for _ in range(15):
        code = new_invite_code()
        try:
            run("UPDATE users SET invite_code = %s WHERE id = %s", (code, user_id))
            return code
        except Exception:  # noqa: BLE001 - code already taken, try another
            continue
    return ""


def user_by_invite_code(code):
    code = (code or "").strip().upper()
    if not code:
        return None
    return run("SELECT id, username, COALESCE(points,0) AS points FROM users "
               "WHERE invite_code = %s", (code,), fetch="one")


def invite_points():
    try:
        return max(0, int(get_setting("invite_points", "10") or 10))
    except (TypeError, ValueError):
        return 10


def attribute_invite(new_user_id, inviter_id, pay=True):
    """Record who invited this account. Pay the inviter unless the signup is under review."""
    if not new_user_id or not inviter_id or int(new_user_id) == int(inviter_id):
        return 0
    row = run("SELECT COALESCE(invited_by,0) AS invited_by, COALESCE(invite_paid,0) AS paid "
              "FROM users WHERE id = %s", (new_user_id,), fetch="one")
    if not row or int(row.get("invited_by") or 0):
        return 0
    run("UPDATE users SET invited_by = %s WHERE id = %s", (inviter_id, new_user_id))
    if not pay:
        return 0
    pts = invite_points()
    if pts:
        add_points(inviter_id, pts, "دعوة %s" % _name_of(new_user_id), "invite")
    run("UPDATE users SET invite_paid = 1 WHERE id = %s", (new_user_id,))
    return pts


def _name_of(user_id):
    row = run("SELECT username FROM users WHERE id = %s", (user_id,), fetch="one") or {}
    return row.get("username") or ("#%s" % user_id)


def pay_pending_invite(user_id):
    """Owner released a flagged signup: pay the inviter now, once."""
    row = run("SELECT invited_by, COALESCE(invite_paid,0) AS paid FROM users WHERE id = %s",
              (user_id,), fetch="one") or {}
    inviter = int(row.get("invited_by") or 0)
    if not inviter or int(row.get("paid") or 0):
        return 0
    pts = invite_points()
    if pts:
        add_points(inviter, pts, "دعوة %s (بعد المراجعة)" % _name_of(user_id), "invite")
    run("UPDATE users SET invite_paid = 1 WHERE id = %s", (user_id,))
    return pts


def invite_summary(user_id):
    code = ensure_invite_code(user_id)
    row = run("SELECT COALESCE(points,0) AS points, COALESCE(active_theme,'') AS active_theme "
              "FROM users WHERE id = %s", (user_id,), fetch="one") or {}
    cnt = run("SELECT COUNT(*) AS n FROM users WHERE invited_by = %s", (user_id,),
              fetch="one") or {}
    return {"code": code, "points": int(row.get("points") or 0),
            "invited": int(cnt.get("n") or 0),
            "active_theme": row.get("active_theme") or ""}


def invites_total():
    row = run("SELECT COUNT(*) AS n FROM users WHERE invited_by IS NOT NULL", fetch="one")
    return int((row or {}).get("n") or 0)


def points_total():
    row = run("SELECT COALESCE(SUM(points),0) AS n FROM users", fetch="one")
    return int((row or {}).get("n") or 0)


def backfill_invite_codes():
    rows = run("SELECT id FROM users WHERE invite_code IS NULL OR invite_code = ''",
               fetch="all") or []
    for r in rows:
        ensure_invite_code(r["id"])
    return len(rows)


def owned_themes(user_id):
    rows = run("SELECT theme_id FROM unlocks WHERE user_id = %s", (user_id,), fetch="all") or []
    return {r["theme_id"] for r in rows}


def unlock_theme(user_id, theme_id, price, free=False):
    """Spend points on a look. Returns (ok, message_key, points_left).

    free=True is the owner's bypass: the look is opened without touching the
    balance and without writing a ledger row, so nothing becomes withdrawable.
    """
    theme_id = (theme_id or "").strip()
    if not theme_id:
        return False, "unknown", 0
    if theme_id in owned_themes(user_id):
        return False, "owned", 0
    if free:
        run("INSERT INTO unlocks (user_id, theme_id, created_at) VALUES (%s, %s, %s)",
            (user_id, theme_id, now()))
        row = run("SELECT COALESCE(points,0) AS points FROM users WHERE id = %s",
                  (user_id,), fetch="one") or {}
        return True, "ok", int(row.get("points") or 0)
    row = run("SELECT COALESCE(points,0) AS points FROM users WHERE id = %s",
              (user_id,), fetch="one") or {}
    have = int(row.get("points") or 0)
    if have < int(price):
        return False, "poor", have
    left = add_points(user_id, -int(price), "فتح شكل %s" % theme_id, "shop")
    run("INSERT INTO unlocks (user_id, theme_id, created_at) VALUES (%s, %s, %s)",
        (user_id, theme_id, now()))
    return True, "ok", left


# --------------------------------------------------------------------------- #
# the verification badge: one-time buy in the shop, the owner can gift it
# --------------------------------------------------------------------------- #
def has_badge(user_id):
    row = run("SELECT COALESCE(badge,0) AS badge FROM users WHERE id = %s",
              (int(user_id),), fetch="one") or {}
    return int(row.get("badge") or 0) == 1


def set_badge(user_id, flag=1):
    run("UPDATE users SET badge = %s WHERE id = %s",
        (1 if flag else 0, int(user_id)))


def buy_badge(user_id, price, free=False):
    """One-time purchase that stays. Returns (ok, why, points_left).

    free=True is the owner's bypass: the badge is granted with no charge and no
    ledger row.
    """
    row = run("SELECT COALESCE(points,0) AS points, COALESCE(badge,0) AS badge "
              "FROM users WHERE id = %s", (int(user_id),), fetch="one") or {}
    have = int(row.get("points") or 0)
    if int(row.get("badge") or 0):
        return False, "badge_owned", have
    if free:
        run("UPDATE users SET badge = 1 WHERE id = %s", (int(user_id),))
        return True, "ok", have
    if have < int(price):
        return False, "poor", have
    left = add_points(int(user_id), -int(price), "توثيق الحساب", "shop")
    run("UPDATE users SET badge = 1 WHERE id = %s", (int(user_id),))
    return True, "ok", left


# --------------------------------------------------------------------------- #
# points ledger: every move of points is recorded with a reason
# --------------------------------------------------------------------------- #
def add_points(user_id, delta, reason="", actor=""):
    """Move points and write the ledger row. Returns the new balance."""
    delta = int(delta or 0)
    if not user_id or not delta:
        row = run("SELECT COALESCE(points,0) AS points FROM users WHERE id = %s",
                  (user_id,), fetch="one") or {}
        return int(row.get("points") or 0)
    run("UPDATE users SET points = COALESCE(points,0) + %s WHERE id = %s",
        (delta, user_id))
    row = run("SELECT COALESCE(points,0) AS points FROM users WHERE id = %s",
              (user_id,), fetch="one") or {}
    left = int(row.get("points") or 0)
    run("INSERT INTO points_ledger (user_id, delta, reason, balance_after, actor, created_at) "
        "VALUES (%s, %s, %s, %s, %s, %s)",
        (user_id, delta, (reason or "")[:160], left, (actor or "")[:60], now()))
    return left


def ledger_for(user_id, limit=40):
    return run("SELECT delta, reason, balance_after, actor, created_at FROM points_ledger "
               "WHERE user_id = %s ORDER BY id DESC LIMIT %s", (user_id, limit), fetch="all")


def set_active_theme(user_id, theme_id):
    run("UPDATE users SET active_theme = %s WHERE id = %s",
        ((theme_id or "").strip(), user_id))


# --------------------------------------------------------------------------- #
# cash withdrawals
# --------------------------------------------------------------------------- #
WITHDRAW_STATUSES = ("pending", "paid", "rejected")


def points_per_10egp():
    """How many points make 10 EGP. 100 by default, so 10 points = 1 EGP."""
    try:
        return max(1, int(get_setting("points_per_10egp", "100") or 100))
    except (TypeError, ValueError):
        return 100


def min_withdraw_points():
    try:
        return max(0, int(get_setting("min_withdraw_points", "500") or 500))
    except (TypeError, ValueError):
        return 500


def points_to_egp(points):
    return round(float(points) * 10.0 / float(points_per_10egp()), 2)


def egp_to_points(egp):
    return int(round(float(egp) * float(points_per_10egp()) / 10.0))


def pending_withdrawal(user_id):
    return run("SELECT * FROM withdrawals WHERE user_id = %s AND status = 'pending' "
               "ORDER BY id DESC LIMIT 1", (user_id,), fetch="one")


def withdrawals_for(user_id, limit=20):
    return run("SELECT id, points, egp, method, wallet, status, created_at, decided_at, note "
               "FROM withdrawals WHERE user_id = %s ORDER BY id DESC LIMIT %s",
               (user_id, limit), fetch="all")


def list_withdrawals(status="pending", limit=500, q=""):
    base = ("SELECT w.id, w.user_id, w.points, w.egp, w.method, w.wallet, w.status, "
            "w.created_at, w.decided_at, w.note, w.ref, u.username "
            "FROM withdrawals w LEFT JOIN users u ON u.id = w.user_id ")
    where, params = [], []
    if status and status != "all":
        where.append("w.status = %s")
        params.append(status)
    q = (q or "").strip()
    if q:
        where.append("(u.username ILIKE %s OR w.wallet ILIKE %s)")
        params += ["%" + q + "%", "%" + q + "%"]
    sql = base + ("WHERE " + " AND ".join(where) + " " if where else "")
    sql += "ORDER BY w.id ASC LIMIT %s" if (status and status != "all") else "ORDER BY w.id DESC LIMIT %s"
    params.append(int(limit))
    return run(sql, tuple(params), fetch="all") or []


def withdrawal_counts():
    rows = run("SELECT status, COUNT(*) AS n, COALESCE(SUM(egp),0) AS total "
               "FROM withdrawals GROUP BY status", fetch="all") or []
    out = {"pending": 0, "paid": 0, "rejected": 0,
           "pending_egp": 0.0, "paid_egp": 0.0}
    for r in rows:
        st = r.get("status")
        if st in ("pending", "paid", "rejected"):
            out[st] = int(r.get("n") or 0)
            if st == "pending":
                out["pending_egp"] = float(r.get("total") or 0)
            if st == "paid":
                out["paid_egp"] = float(r.get("total") or 0)
    return out


def request_withdrawal(user_id, points, method, wallet, min_points=None):
    """Hold the points and open one request. Returns (ok, reason, row_or_balance)."""
    points = int(points or 0)
    min_points = min_withdraw_points() if min_points is None else int(min_points)
    if points < min_points:
        return False, "min", 0
    row = run("SELECT COALESCE(points,0) AS points FROM users WHERE id = %s",
              (user_id,), fetch="one") or {}
    have = int(row.get("points") or 0)
    if points > have:
        return False, "short", have
    if pending_withdrawal(user_id):
        return False, "pending", have
    owner = wallet_owner(wallet)
    if owner and int(owner.get("user_id") or 0) != int(user_id):
        return False, "wallet_used", have
    egp = points_to_egp(points)
    left = add_points(user_id, -points, "طلب سحب %s جنيه" % ("%g" % egp), "withdraw")
    run("INSERT INTO withdrawals (user_id, points, egp, method, wallet, status, created_at) "
        "VALUES (%s, %s, %s, %s, %s, 'pending', %s)",
        (user_id, points, egp, method, wallet, now()))
    return True, "ok", left


def decide_withdrawal(wid, action, note="", ref=""):
    """Owner marks a pending request paid or rejected. Rejected points go back."""
    row = run("SELECT * FROM withdrawals WHERE id = %s", (wid,), fetch="one")
    if not row or row.get("status") != "pending":
        return False, "not_pending"
    if action == "pay":
        try:
            run("UPDATE withdrawals SET status = 'paid', decided_at = %s, note = %s, ref = %s "
                "WHERE id = %s", (now(), (note or "")[:200], (ref or "")[:80], wid))
        except Exception:  # noqa: BLE001 - older database without the column
            run("UPDATE withdrawals SET status = 'paid', decided_at = %s, note = %s WHERE id = %s",
                (now(), (note or "")[:200], wid))
        return True, "paid"
    if action == "reject":
        run("UPDATE withdrawals SET status = 'rejected', decided_at = %s, note = %s WHERE id = %s",
            (now(), (note or "")[:200], wid))
        add_points(row.get("user_id"), int(row.get("points") or 0),
                   "استرجاع طلب سحب مرفوض", "withdraw")
        return True, "rejected"
    return False, "unknown",


def stats():
    out = {}
    row = run("SELECT COUNT(*) AS n FROM users", fetch="one")
    out["users"] = int(row["n"]) if row else 0
    row = run("SELECT COUNT(*) AS n FROM history", fetch="one")
    out["downloads_total"] = int(row["n"]) if row else 0
    today = datetime.datetime.now(datetime.timezone.utc).date().isoformat()
    row = run("SELECT COUNT(*) AS n FROM history WHERE created_at LIKE %s",
              (today + "%",), fetch="one")
    out["downloads_today"] = int(row["n"]) if row else 0
    week_ago = (datetime.datetime.now(datetime.timezone.utc).date()
                - datetime.timedelta(days=7)).isoformat()
    row = run("SELECT COUNT(*) AS n FROM history WHERE created_at >= %s",
              (week_ago,), fetch="one")
    out["downloads_week"] = int(row["n"]) if row else 0
    rows = run("SELECT url FROM history ORDER BY id DESC LIMIT 500", fetch="all") or []
    counts = {}
    for r in rows:
        host = (r.get("url") or "").split("//")[-1].split("/")[0].lower()
        host = host.replace("www.", "")
        key = host.split(".")[-2] if host.count(".") >= 1 else host
        counts[key or "?"] = counts.get(key or "?", 0) + 1
    out["top"] = sorted(counts.items(), key=lambda kv: kv[1], reverse=True)[:5]
    return out


# --------------------------------------------------------------------------- #
# support chat
# --------------------------------------------------------------------------- #
def support_thread_by_token(token):
    if not token:
        return None
    return run(f"SELECT * FROM support_threads WHERE token = {PH}", (token,), fetch="one")


def support_thread_for_user(user_id):
    return run(f"SELECT * FROM support_threads WHERE user_id = {PH} ORDER BY id DESC LIMIT 1",
               (user_id,), fetch="one")


def support_thread_by_id(tid):
    return run(f"SELECT * FROM support_threads WHERE id = {PH}", (tid,), fetch="one")


def support_create_thread(token, user_id, name):
    ts = now()
    run(f"INSERT INTO support_threads (token, user_id, name, created_at, updated_at, last_from) "
        f"VALUES ({PH}, {PH}, {PH}, {PH}, {PH}, {PH})",
        (token, user_id, name or "", ts, ts, "visitor"))
    return support_thread_by_token(token)


def support_add_message(thread_id, role, body):
    ts = now()
    run(f"INSERT INTO support_messages (thread_id, from_role, body, created_at, "
        f"seen_owner, seen_visitor) VALUES ({PH}, {PH}, {PH}, {PH}, {PH}, {PH})",
        (thread_id, role, body, ts, 1 if role == "owner" else 0,
         1 if role == "visitor" else 0))
    run(f"UPDATE support_threads SET updated_at = {PH}, last_from = {PH} WHERE id = {PH}",
        (ts, role, thread_id))
    row = run(f"SELECT id FROM support_messages WHERE thread_id = {PH} ORDER BY id DESC LIMIT 1",
              (thread_id,), fetch="one")
    return int(row["id"]) if row else 0


def support_messages(thread_id, after=0, limit=300):
    return run(f"SELECT id, from_role, body, created_at FROM support_messages "
               f"WHERE thread_id = {PH} AND id > {PH} ORDER BY id ASC LIMIT {int(limit)}",
               (thread_id, after), fetch="all") or []


def support_set_name(thread_id, name):
    if name:
        run(f"UPDATE support_threads SET name = {PH} WHERE id = {PH}", (name, thread_id))


def support_mark_seen(thread_id, role):
    """role='visitor' marks owner messages seen; role='owner' marks visitor messages seen."""
    if role == "visitor":
        run(f"UPDATE support_messages SET seen_visitor = 1 WHERE thread_id = {PH} "
            f"AND from_role = 'owner' AND seen_visitor = 0", (thread_id,))
    else:
        run(f"UPDATE support_messages SET seen_owner = 1 WHERE thread_id = {PH} "
            f"AND from_role = 'visitor' AND seen_owner = 0", (thread_id,))


def support_threads(limit=100):
    return run(
        "SELECT t.id, t.name, t.user_id, t.created_at, t.updated_at, t.last_from, "
        "       u.username, "
        "       (SELECT body FROM support_messages m WHERE m.thread_id = t.id "
        "        ORDER BY m.id DESC LIMIT 1) AS last_body, "
        "       (SELECT COUNT(*) FROM support_messages m WHERE m.thread_id = t.id "
        "        AND m.from_role = 'visitor' AND m.seen_owner = 0) AS unread "
        "FROM support_threads t LEFT JOIN users u ON u.id = t.user_id "
        f"ORDER BY t.updated_at DESC LIMIT {int(limit)}", fetch="all") or []


def support_unread_total():
    row = run("SELECT COUNT(*) AS n FROM support_messages WHERE from_role = 'visitor' "
              "AND seen_owner = 0", fetch="one")
    return int(row["n"]) if row else 0


# --------------------------------------------------------------------------- #
# library: files, folders, sorting
# --------------------------------------------------------------------------- #
SORTS = {
    "date": "h.created_at DESC",
    "size": "COALESCE(h.size, 0) DESC",
    "name": "COALESCE(h.title, '') ASC",
    "type": "COALESCE(h.kind, '') ASC, h.created_at DESC",
}


def human_size(n):
    try:
        n = float(n)
    except (TypeError, ValueError):
        return "—"
    for unit in ("B", "KB", "MB", "GB"):
        if n < 1024 or unit == "GB":
            return ("%d %s" % (n, unit)) if unit == "B" else ("%.1f %s" % (n, unit))
        n /= 1024.0
    return "—"


def history_for(user_id, sort="date", folder=None, limit=300):
    order = SORTS.get(sort, SORTS["date"])
    where = f"h.user_id = {PH}"
    params = [user_id]
    if folder == "none":
        where += " AND h.folder_id IS NULL"
    elif folder not in (None, "", "all"):
        where += f" AND h.folder_id = {PH}"
        params.append(int(folder))
    rows = run(f"SELECT h.id, h.url, h.title, h.quality, h.size, h.created_at, "
               f"       h.kind, h.folder_id, f.name AS folder_name "
               f"FROM history h LEFT JOIN folders f ON f.id = h.folder_id "
               f"WHERE {where} ORDER BY {order} LIMIT {int(limit)}", tuple(params), fetch="all") or []
    for r in rows:
        stamp = str(r.get("created_at") or "")
        r["when"] = stamp[:16].replace("T", " ")
        r["size_txt"] = human_size(r.get("size") or 0)
        r["kind"] = (r.get("kind") or "").lower()
        if not r["kind"]:
            r["kind"] = "mp3" if "audio" in str(r.get("quality") or "") else "mp4"
    return rows


def folders_for(user_id):
    return run(f"SELECT f.id, f.name, f.created_at, "
               f"  (SELECT COUNT(*) FROM history h WHERE h.folder_id = f.id) AS n "
               f"FROM folders f WHERE f.user_id = {PH} ORDER BY f.name ASC",
               (user_id,), fetch="all") or []


def create_folder(user_id, name):
    name = (name or "").strip()[:40]
    if not name:
        return None
    row = run(f"SELECT id FROM folders WHERE user_id = {PH} AND name = {PH}",
              (user_id, name), fetch="one")
    if row:
        return row["id"]
    run(f"INSERT INTO folders (user_id, name, created_at) VALUES ({PH}, {PH}, {PH})",
        (user_id, name, now()))
    row = run(f"SELECT id FROM folders WHERE user_id = {PH} AND name = {PH}",
              (user_id, name), fetch="one")
    return row["id"] if row else None


def move_history(user_id, history_id, folder_id):
    if folder_id in (None, "", "0", 0):
        run(f"UPDATE history SET folder_id = NULL WHERE id = {PH} AND user_id = {PH}",
            (int(history_id), user_id))
        return True
    own = run(f"SELECT id FROM folders WHERE id = {PH} AND user_id = {PH}",
              (int(folder_id), user_id), fetch="one")
    if not own:
        return False
    run(f"UPDATE history SET folder_id = {PH} WHERE id = {PH} AND user_id = {PH}",
        (int(folder_id), int(history_id), user_id))
    return True


def delete_history(user_id, history_id):
    """Drop one download record the user owns. The file itself was always temporary."""
    row = run(f"SELECT id FROM history WHERE id = {PH} AND user_id = {PH}",
              (int(history_id), user_id), fetch="one")
    if not row:
        return False
    run(f"DELETE FROM history WHERE id = {PH} AND user_id = {PH}", (int(history_id), user_id))
    return True


def delete_folder(user_id, folder_id):
    run(f"UPDATE history SET folder_id = NULL WHERE folder_id = {PH} AND user_id = {PH}",
        (int(folder_id), user_id))
    run(f"DELETE FROM folders WHERE id = {PH} AND user_id = {PH}", (int(folder_id), user_id))


# --------------------------------------------------------------------------- #
# phone notifications (web push)
# --------------------------------------------------------------------------- #
def push_add(user_id, endpoint, p256dh, auth, ua=""):
    """One row per browser. Subscribing again on the same browser replaces it."""
    endpoint = (endpoint or "").strip()
    if not endpoint:
        return False
    run("DELETE FROM push_subs WHERE endpoint = %s", (endpoint,))
    run("INSERT INTO push_subs (user_id, endpoint, p256dh, auth, ua, created_at) "
        "VALUES (%s, %s, %s, %s, %s, %s)",
        (int(user_id), endpoint, p256dh or "", auth or "", (ua or "")[:200], now()))
    return True


def push_for(user_id):
    return run("SELECT endpoint, p256dh, auth FROM push_subs WHERE user_id = %s",
               (int(user_id),), fetch="all") or []


def push_drop(endpoint):
    run("DELETE FROM push_subs WHERE endpoint = %s", ((endpoint or "").strip(),))


def push_count():
    row = run("SELECT COUNT(*) AS n FROM push_subs", fetch="one") or {}
    return int(row.get("n") or 0)


# --------------------------------------------------------------------------- #
# monthly invite leaderboard
# --------------------------------------------------------------------------- #
def leaderboard(month_prefix, limit=10):
    """Who brought the most new accounts in one month (prefix like 2026-12)."""
    rows = run("SELECT u.invited_by AS uid, COUNT(*) AS n, "
               "MAX(COALESCE(p.badge,0)) AS badge FROM users u "
               "LEFT JOIN users p ON p.id = u.invited_by "
               "WHERE u.invited_by IS NOT NULL AND u.created_at LIKE %s "
               "GROUP BY u.invited_by ORDER BY n DESC, u.invited_by ASC LIMIT %s",
               (str(month_prefix) + "%", int(limit)), fetch="all") or []
    out = []
    for r in rows:
        uid = int(r.get("uid") or 0)
        if not uid:
            continue
        out.append({"user_id": uid, "name": _name_of(uid), "invites": int(r.get("n") or 0),
                    "badge": int(r.get("badge") or 0)})
    ids = [r["user_id"] for r in out]
    if ids:
        try:
            extra = profiles_map(ids)
        except Exception:  # noqa: BLE001
            extra = {}
        for r in out:
            info = extra.get(int(r["user_id"])) or {}
            r["handle"] = info.get("handle") or ""
            r["check_kind"] = info.get("check_kind") or ""
            r["has_avatar"] = bool(info.get("has_avatar"))
    return out


def profiles_map(ids):
    """handle / check / avatar presence for a list of accounts, in one query."""
    ids = [int(i) for i in ids if i]
    if not ids:
        return {}
    marks = ",".join(["%s"] * len(ids))
    rows = run("SELECT id, COALESCE(handle,'') AS handle, COALESCE(check_kind,'') AS check_kind, "
               "(avatar IS NOT NULL AND avatar <> '') AS has_avatar FROM users "
               f"WHERE id IN ({marks})", tuple(ids), fetch="all") or []
    return {int(r["id"]): r for r in rows}


def user_by_handle(handle):
    h = (handle or "").strip().lstrip("@")
    if not h:
        return None
    return run("SELECT id, username, COALESCE(handle,'') AS handle FROM users "
               "WHERE LOWER(handle) = LOWER(%s) LIMIT 1", (h,), fetch="one")


def handle_state(name, user_id=0):
    """Why a handle can or cannot be used: 'ok', 'taken', 'name_taken', 'reserved'."""
    h = (name or "").strip().lstrip("@").lower()
    if not h:
        return "reserved"
    if h in HANDLE_RESERVED:
        return "reserved"
    if run("SELECT id FROM users WHERE LOWER(handle) = %s LIMIT 1", (h,), fetch="one"):
        return "taken"
    other = run("SELECT id FROM users WHERE LOWER(username) = %s LIMIT 1", (h,), fetch="one")
    if other and int(other.get("id") or 0) != int(user_id or 0):
        return "name_taken"
    return "ok"


HANDLE_RESERVED = {
    "admin", "api", "login", "logout", "signup", "register", "account", "store", "posts",
    "post", "u", "wheel", "pro", "download", "downloads", "support", "leaderboard",
    "notifications", "updates", "privacy", "setup", "files", "withdraw", "qr", "reset",
    "forgot", "healthz", "static", "theme", "logo", "app", "media", "avatar", "cover",
}


def set_handle(user_id, handle):
    """Set once. Returns 'ok', 'once', 'taken', 'reserved', 'bad' or 'name_taken'."""
    h = (handle or "").strip().lstrip("@").lower()
    if not re.match(r"^[a-z0-9_]{3,20}$", h):
        return "bad"
    row = run("SELECT COALESCE(handle,'') AS handle FROM users WHERE id = %s",
              (int(user_id),), fetch="one") or {}
    if (row.get("handle") or "").strip():
        return "once"
    why = handle_state(h, user_id)
    if why != "ok":
        return why
    try:
        run("UPDATE users SET handle = %s, handle_set_at = %s WHERE id = %s AND "
            "(handle IS NULL OR handle = '')", (h, now(), int(user_id)))
    except Exception:  # noqa: BLE001 - a race with the unique index
        return "taken"
    return "ok"


def set_check(user_id, kind):
    """Blue or grey verification, granted by the owner, free."""
    kind = (kind or "").strip().lower()
    run("UPDATE users SET check_kind = %s WHERE id = %s",
        (kind if kind in ("blue", "grey") else "", int(user_id)))


def set_photo(user_id, which, data):
    col = "avatar" if which == "avatar" else "cover"
    run(f"UPDATE users SET {col} = %s WHERE id = %s", (data, int(user_id)))


def clear_photo(user_id, which):
    col = "avatar" if which == "avatar" else "cover"
    run(f"UPDATE users SET {col} = NULL WHERE id = %s", (int(user_id),))


def get_photo(user_id, which):
    col = "avatar" if which == "avatar" else "cover"
    row = run(f"SELECT {col} AS data FROM users WHERE id = %s", (int(user_id),),
              fetch="one") or {}
    return row.get("data") or ""


def invites_in_month(user_id, month_prefix):
    row = run("SELECT COUNT(*) AS n FROM users WHERE invited_by = %s "
              "AND created_at LIKE %s", (int(user_id), str(month_prefix) + "%"),
              fetch="one") or {}
    return int(row.get("n") or 0)


# --------------------------------------------------------------------------- #
# messages from the owner: the bell inside the app
# --------------------------------------------------------------------------- #
def notice_send(title, body, audience="all", target_user=None):
    run("INSERT INTO notices (title, body, audience, target_user, created_at) "
        "VALUES (%s, %s, %s, %s, %s)",
        ((title or "")[:120], (body or "")[:2000], audience,
         int(target_user) if target_user else None, now()))
    row = run("SELECT MAX(id) AS id FROM notices", fetch="one") or {}
    return int(row.get("id") or 0)


def notices_for(user_id, limit=40):
    return run("SELECT n.id, n.title, n.body, n.created_at, "
               "(SELECT COUNT(*) FROM notice_reads r WHERE r.notice_id = n.id AND r.user_id = %s) AS seen "
               "FROM notices n WHERE n.audience = 'all' OR n.target_user = %s "
               "ORDER BY n.id DESC LIMIT %s",
               (int(user_id), int(user_id), int(limit)), fetch="all") or []


def notice_unread(user_id):
    row = run("SELECT COUNT(*) AS n FROM notices n "
              "WHERE (n.audience = 'all' OR n.target_user = %s) "
              "AND NOT EXISTS (SELECT 1 FROM notice_reads r "
              "WHERE r.notice_id = n.id AND r.user_id = %s)",
              (int(user_id), int(user_id)), fetch="one") or {}
    return int(row.get("n") or 0)


def notice_mark(user_id, notice_id=None):
    if notice_id:
        run("INSERT INTO notice_reads (notice_id, user_id, read_at) VALUES (%s, %s, %s)",
            (int(notice_id), int(user_id), now()))
        return
    run("INSERT INTO notice_reads (notice_id, user_id, read_at) "
        "SELECT n.id, %s, %s FROM notices n "
        "WHERE (n.audience = 'all' OR n.target_user = %s) "
        "AND NOT EXISTS (SELECT 1 FROM notice_reads r "
        "WHERE r.notice_id = n.id AND r.user_id = %s)",
        (int(user_id), now(), int(user_id), int(user_id)))


def notices_admin(limit=40):
    rows = run("SELECT id, title, body, audience, target_user, created_at FROM notices "
               "ORDER BY id DESC LIMIT %s", (int(limit),), fetch="all") or []
    for r in rows:
        r["read_count"] = int((run("SELECT COUNT(*) AS n FROM notice_reads WHERE notice_id = %s",
                                   (r["id"],), fetch="one") or {}).get("n") or 0)
        if r.get("audience") == "all":
            r["people"] = int((run("SELECT COUNT(*) AS n FROM users", fetch="one") or {}).get("n") or 0)
            r["who"] = "كل المستخدمين"
        else:
            r["people"] = 1
            r["who"] = _name_of(r.get("target_user") or 0)
    return rows


def notice_audience_ids(notice_id):
    row = run("SELECT audience, target_user FROM notices WHERE id = %s", (int(notice_id),), fetch="one") or {}
    if row.get("audience") == "all":
        return [int(r["id"]) for r in (run("SELECT id FROM users", fetch="all") or [])]
    return [int(row.get("target_user") or 0)]


# --------------------------------------------------------------------------- #
# two downloads without an account, and what people download
# --------------------------------------------------------------------------- #
GUEST_LIMIT = 2


def guest_uses(guest_id):
    if not guest_id:
        return 0
    row = run("SELECT COUNT(*) AS n FROM guest_uses WHERE guest_id = %s",
              (guest_id,), fetch="one") or {}
    return int(row.get("n") or 0)


def guest_add(guest_id, ip=""):
    run("INSERT INTO guest_uses (guest_id, ip, created_at) VALUES (%s, %s, %s)",
        (guest_id, (ip or "")[:60], now()))


def guest_left(guest_id):
    return max(0, GUEST_LIMIT - guest_uses(guest_id))


def download_event(host, title, user_id=None, kind="video"):
    run("INSERT INTO download_events (host, title, user_id, kind, created_at) "
        "VALUES (%s, %s, %s, %s, %s)",
        ((host or "")[:120], (title or "")[:200],
         int(user_id) if user_id else None, (kind or "video")[:20], now()))


def top_hosts(limit=10):
    return run("SELECT host, COUNT(*) AS n FROM download_events "
               "WHERE host IS NOT NULL AND host <> '' "
               "GROUP BY host ORDER BY n DESC LIMIT %s", (int(limit),), fetch="all") or []


def top_titles(limit=10):
    return run("SELECT title, host, COUNT(*) AS n FROM download_events "
               "WHERE title IS NOT NULL AND title <> '' "
               "GROUP BY title, host ORDER BY n DESC LIMIT %s", (int(limit),), fetch="all") or []


def downloads_by_day(days=14):
    rows = run("SELECT SUBSTR(created_at, 1, 10) AS day, COUNT(*) AS n FROM download_events "
               "GROUP BY day ORDER BY day DESC LIMIT %s", (int(days),), fetch="all") or []
    return list(reversed(rows))


def downloads_total():
    row = run("SELECT COUNT(*) AS n FROM download_events", fetch="one") or {}
    return int(row.get("n") or 0)


# --------------------------------------------------------------------------- #
# opens of the Monabbeh app
#
# The app sends a random install id on every launch. We keep a one-way hash of it
# and nothing else: no account, no phone, no IP, no version. That is enough to
# count opens and distinct installs per day and per month, and useless for
# identifying anybody.
# --------------------------------------------------------------------------- #
def open_hash(raw):
    """A stable, non-reversible id for one install."""
    return hashlib.sha256(("monabbeh:" + str(raw or "")).encode("utf-8")).hexdigest()


def record_app_open(dev_hash, ts=None):
    """One row per open. A second ping from the same install inside the same
    minute is ignored, so a client that retries cannot inflate the numbers."""
    ts = str(ts or now())
    dev_hash = str(dev_hash or "")
    if not dev_hash:
        return False
    minute = ts[:16]
    dup = run("SELECT id FROM app_opens WHERE dev = %s AND created_at >= %s LIMIT 1",
              (dev_hash, minute), fetch="one")
    if dup:
        return False
    run("INSERT INTO app_opens (day, dev, created_at) VALUES (%s, %s, %s)",
        (ts[:10], dev_hash, ts))
    return True


def app_open_stats():
    """Counts only: today, this month, all time, and the last 14 days."""
    today = now()[:10]
    month = today[:7]

    def n(sql, params=()):
        row = run(sql, params, fetch="one") or {}
        return int(row.get("n") or 0)

    out = {
        "today": today,
        "month": month,
        "today_opens": n("SELECT COUNT(*) AS n FROM app_opens WHERE day = %s", (today,)),
        "today_devices": n("SELECT COUNT(DISTINCT dev) AS n FROM app_opens WHERE day = %s",
                           (today,)),
        "month_opens": n("SELECT COUNT(*) AS n FROM app_opens WHERE day LIKE %s",
                         (month + "%",)),
        "month_devices": n("SELECT COUNT(DISTINCT dev) AS n FROM app_opens WHERE day LIKE %s",
                           (month + "%",)),
        "total_opens": n("SELECT COUNT(*) AS n FROM app_opens"),
        "total_devices": n("SELECT COUNT(DISTINCT dev) AS n FROM app_opens"),
        "days": [],
    }
    rows = run("SELECT day, COUNT(*) AS n, COUNT(DISTINCT dev) AS d FROM app_opens "
               "GROUP BY day ORDER BY day DESC LIMIT 14", (), fetch="all") or []
    out["days"] = list(reversed(rows))
    return out


# --------------------------------------------------------------------------- #
# signing in with a phone number and a code
# --------------------------------------------------------------------------- #
def norm_phone(raw):
    """Egyptian numbers to one shape: 20XXXXXXXXXX, digits only."""
    digits = "".join(ch for ch in str(raw or "") if ch.isdigit())
    if digits.startswith("00"):
        digits = digits[2:]
    if digits.startswith("20"):
        pass
    elif digits.startswith("0"):
        digits = "20" + digits[1:]
    elif len(digits) == 10 and digits.startswith("1"):
        digits = "20" + digits
    if len(digits) < 11 or len(digits) > 15:
        return ""
    return digits


def phone_user(phone):
    return run("SELECT id, username, COALESCE(points,0) AS points FROM users WHERE phone = %s",
               (phone,), fetch="one")


def set_user_phone(user_id, phone):
    run("UPDATE users SET phone = %s WHERE id = %s", (phone, int(user_id)))


def otp_recent_count(phone, minutes=60):
    since = (datetime.datetime.now(datetime.timezone.utc)
             - datetime.timedelta(minutes=minutes)).isoformat(timespec="seconds")
    row = run("SELECT COUNT(*) AS n FROM otp_codes WHERE phone = %s AND created_at >= %s",
              (phone, since), fetch="one") or {}
    return int(row.get("n") or 0)


def otp_create(phone, code, ttl_minutes=10):
    expires = (datetime.datetime.now(datetime.timezone.utc)
               + datetime.timedelta(minutes=ttl_minutes)).isoformat(timespec="seconds")
    run("UPDATE otp_codes SET used = 1 WHERE phone = %s AND used = 0", (phone,))
    run("INSERT INTO otp_codes (phone, code_hash, expires_at, attempts, used, created_at) "
        "VALUES (%s, %s, %s, 0, 0, %s)",
        (phone, hash_password(code), expires, now()))


def otp_check(phone, code):
    """True when the code is right, still valid and not already used. One use only."""
    row = run("SELECT id, code_hash, expires_at, attempts, used FROM otp_codes "
              "WHERE phone = %s ORDER BY id DESC LIMIT 1", (phone,), fetch="one")
    if not row or int(row.get("used") or 0):
        return False
    if int(row.get("attempts") or 0) >= 5:
        return False
    expires = str(row.get("expires_at") or "")
    if expires < now():
        return False
    if not check_password(code, row.get("code_hash") or ""):
        run("UPDATE otp_codes SET attempts = COALESCE(attempts,0) + 1 WHERE id = %s",
            (row["id"],))
        return False
    run("UPDATE otp_codes SET used = 1 WHERE id = %s", (row["id"],))
    return True


# --------------------------------------------------------------------------- #
# Pro: a paid month that lifts the limits
# --------------------------------------------------------------------------- #
def plan_active(user):
    if not user:
        return False
    if (user.get("plan") or "") != "pro":
        return False
    until = str(user.get("plan_until") or "")
    return bool(until) and until >= now()[:10]


def set_plan(user_id, days=30):
    """Give (or with days=0 take away) Pro for this account."""
    if days and int(days) > 0:
        until = (datetime.datetime.now(datetime.timezone.utc)
                 + datetime.timedelta(days=int(days))).strftime("%Y-%m-%d")
        run("UPDATE users SET plan = 'pro', plan_until = %s WHERE id = %s", (until, int(user_id)))
        return until
    run("UPDATE users SET plan = '', plan_until = NULL WHERE id = %s", (int(user_id),))
    return ""


def pro_request(user_id, note=""):
    row = run("SELECT id FROM pro_requests WHERE user_id = %s AND status = 'pending'",
              (int(user_id),), fetch="one")
    if row:
        return int(row["id"])
    run("INSERT INTO pro_requests (user_id, note, status, created_at) VALUES (%s, %s, 'pending', %s)",
        (int(user_id), (note or "")[:200], now()))
    got = run("SELECT MAX(id) AS id FROM pro_requests", fetch="one") or {}
    return int(got.get("id") or 0)


def pro_requests(status="pending", limit=100):
    rows = run("SELECT p.id, p.user_id, p.note, p.status, p.created_at, p.decided_at, "
               "u.username, COALESCE(u.plan,'') AS plan, u.plan_until "
               "FROM pro_requests p LEFT JOIN users u ON u.id = p.user_id "
               "WHERE p.status = %s ORDER BY p.id DESC LIMIT %s",
               (status, int(limit)), fetch="all") or []
    for r in rows:
        r["who"] = r.get("username") or ("#%s" % r.get("user_id"))
    return rows


def decide_pro_request(rid, action, days=30):
    row = run("SELECT id, user_id FROM pro_requests WHERE id = %s", (int(rid),), fetch="one")
    if not row:
        return False
    if action == "activate":
        set_plan(row["user_id"], days)
        run("UPDATE pro_requests SET status = 'done', decided_at = %s WHERE id = %s",
            (now(), int(rid)))
    elif action == "stop":
        set_plan(row["user_id"], 0)
        run("UPDATE pro_requests SET status = 'done', decided_at = %s WHERE id = %s",
            (now(), int(rid)))
    elif action == "reject":
        run("UPDATE pro_requests SET status = 'rejected', decided_at = %s WHERE id = %s",
            (now(), int(rid)))
    else:
        return False
    return True


# --------------------------------------------------------------------------- #
# the owner can pause any part of the site
# --------------------------------------------------------------------------- #
def maintenance_on():
    return (get_setting("maintenance", "off") or "off") == "on"


def maintenance_set(on):
    set_setting("maintenance", "on" if on else "off")


def section_on(name):
    return (get_setting("section_" + name, "on") or "on") == "on"


def section_set(name, on):
    set_setting("section_" + name, "on" if on else "off")


# --------------------------------------------------------------------------- #
# forgotten passwords: the owner hands out the link, nothing is sent by us
# --------------------------------------------------------------------------- #
def digits_only(value):
    """An Egyptian mobile number reduced to its 10 digits: 201012345678,
    +20 101 234 5678 and 01012345678 all become 1012345678."""
    d = "".join(ch for ch in str(value or "") if ch.isdigit())
    if d.startswith("20") and len(d) >= 12:
        d = d[2:]
    if d.startswith("0") and len(d) >= 11:
        d = d[1:]
    return d


def user_by_phone(phone):
    """Match an account by its saved phone number, ignoring spaces and +."""
    want = digits_only(phone)
    if len(want) < 9:
        return None
    rows = run("SELECT id, username, phone FROM users "
               "WHERE phone IS NOT NULL AND phone <> ''", fetch="all") or []
    for row in rows:
        if digits_only(row.get("phone")) == want:
            return row
    return None


def create_reset_request(user_id, phone):
    """Open a request and return its id."""
    run("INSERT INTO password_resets (user_id, phone, created_at, status) "
        "VALUES (%s, %s, %s, 'pending')",
        (int(user_id), str(phone or "")[:40], now()))
    return last_reset_id(user_id)


def last_reset_id(user_id):
    row = run("SELECT id FROM password_resets WHERE user_id = %s "
              "ORDER BY id DESC LIMIT 1", (int(user_id),), fetch="one") or {}
    return int(row.get("id") or 0)


def reset_requests(limit=200):
    return run("SELECT r.id, r.user_id, r.phone, r.created_at, r.status, r.token, "
               "r.token_expires_at, r.used_at, u.username "
               "FROM password_resets r LEFT JOIN users u ON u.id = r.user_id "
               "ORDER BY r.id DESC LIMIT %s", (int(limit),), fetch="all") or []


def make_reset_token(request_id, minutes=60):
    """One single-use link, good for `minutes`."""
    token = secrets.token_urlsafe(24)
    exp = (datetime.datetime.now(datetime.timezone.utc)
           + datetime.timedelta(minutes=int(minutes))).isoformat(timespec="seconds")
    run("UPDATE password_resets SET token = %s, token_expires_at = %s, status = 'link', "
        "used_at = NULL WHERE id = %s", (token, exp, int(request_id)))
    return token, exp


def reset_by_token(token):
    tok = str(token or "").strip()
    if not tok:
        return None
    return run("SELECT id, user_id, phone, created_at, status, token, "
               "token_expires_at, used_at FROM password_resets WHERE token = %s",
               (tok,), fetch="one")


def reset_is_live(row):
    """True only for a link that was never used and has not expired."""
    if not row:
        return False
    if (row.get("status") or "") != "link" or row.get("used_at"):
        return False
    exp = str(row.get("token_expires_at") or "")
    if not exp:
        return False
    try:
        when = datetime.datetime.fromisoformat(exp)
    except ValueError:
        return False
    if when.tzinfo is None:
        when = when.replace(tzinfo=datetime.timezone.utc)
    return when > datetime.datetime.now(datetime.timezone.utc)


def finish_reset(request_id, user_id, password):
    """Set the new password, kill the link and log the account out everywhere."""
    run("UPDATE users SET pw = %s WHERE id = %s", (hash_password(password), int(user_id)))
    run("UPDATE password_resets SET status = 'used', used_at = %s, token = NULL "
        "WHERE id = %s", (now(), int(request_id)))
    run("DELETE FROM sessions WHERE user_id = %s", (int(user_id),))


def reset_ip_count(ip, minutes=60):
    """How many reset attempts this address made in the window."""
    addr = str(ip or "").strip()
    if not addr:
        return 0
    since = (datetime.datetime.now(datetime.timezone.utc)
             - datetime.timedelta(minutes=minutes)).isoformat(timespec="seconds")
    row = run("SELECT COUNT(*) AS n FROM reset_ips WHERE ip = %s AND created_at >= %s",
              (addr, since), fetch="one") or {}
    return int(row.get("n") or 0)


def reset_ip_note(ip):
    addr = str(ip or "").strip()
    if addr:
        run("INSERT INTO reset_ips (ip, created_at) VALUES (%s, %s)", (addr, now()))


# --------------------------------------------------------------------------- #
# following: who watches whom
# --------------------------------------------------------------------------- #
def follow(follower_id, following_id):
    a, b = int(follower_id), int(following_id)
    if not a or not b or a == b:
        return False
    try:
        run("INSERT INTO follows (follower_id, following_id, created_at) "
            "VALUES (%s, %s, %s)", (a, b, now()))
    except Exception:  # noqa: BLE001 - already following
        return False
    return True


def unfollow(follower_id, following_id):
    run("DELETE FROM follows WHERE follower_id = %s AND following_id = %s",
        (int(follower_id), int(following_id)))


def is_following(follower_id, following_id):
    if not follower_id or not following_id:
        return False
    row = run("SELECT id FROM follows WHERE follower_id = %s AND following_id = %s LIMIT 1",
              (int(follower_id), int(following_id)), fetch="one")
    return bool(row)


def follow_counts(user_id):
    row = run("SELECT "
              "(SELECT COUNT(*) FROM follows WHERE following_id = %s) AS followers, "
              "(SELECT COUNT(*) FROM follows WHERE follower_id = %s) AS following",
              (int(user_id), int(user_id)), fetch="one") or {}
    return int(row.get("followers") or 0), int(row.get("following") or 0)


def follow_counts_map(user_ids):
    """{user_id: (followers, following)} in one query, for lists."""
    ids = [int(u) for u in (user_ids or []) if u]
    if not ids:
        return {}
    marks = ",".join(["%s"] * len(ids))
    rows = run("SELECT u AS user_id, "
               "(SELECT COUNT(*) FROM follows WHERE following_id = u) AS followers, "
               "(SELECT COUNT(*) FROM follows WHERE follower_id = u) AS following "
               "FROM (VALUES " + ",".join(["(%s)"] * len(ids)) + ") AS t(u)",
               tuple(ids + ids), fetch="all") or []
    return {int(r["user_id"]): (int(r.get("followers") or 0), int(r.get("following") or 0))
            for r in rows}


def followers_of(user_id, limit=50):
    return run("SELECT u.id, u.username, COALESCE(u.badge,0) AS badge FROM follows f "
               "JOIN users u ON u.id = f.follower_id WHERE f.following_id = %s "
               "ORDER BY f.id DESC LIMIT %s", (int(user_id), int(limit)), fetch="all") or []


def following_of(user_id, limit=50):
    return run("SELECT u.id, u.username, COALESCE(u.badge,0) AS badge FROM follows f "
               "JOIN users u ON u.id = f.following_id WHERE f.follower_id = %s "
               "ORDER BY f.id DESC LIMIT %s", (int(user_id), int(limit)), fetch="all") or []


# --------------------------------------------------------------------------- #
# uploaded clips: kept in the database so a restart does not lose them
# --------------------------------------------------------------------------- #
def posts_total_bytes():
    row = run("SELECT COALESCE(SUM(bytes),0) AS total FROM media_posts", fetch="one") or {}
    return int(row.get("total") or 0)


def lock_upload(user_id):
    """One upload at a time per account. False when one is already running."""
    try:
        run("INSERT INTO upload_locks (user_id, started_at) VALUES (%s, %s)",
            (int(user_id), now()))
        return True
    except Exception:  # noqa: BLE001 - the lock row is already there
        return False


def unlock_upload(user_id):
    run("DELETE FROM upload_locks WHERE user_id = %s", (int(user_id),))


def create_post(user_id, mime, filename, size, caption, data):
    run("INSERT INTO media_posts (user_id, mime, filename, bytes, caption, data, created_at) "
        "VALUES (%s, %s, %s, %s, %s, %s, %s)",
        (int(user_id), str(mime or "video/mp4")[:80], str(filename or "clip")[:120],
         int(size), str(caption or "")[:300], data, now()))
    row = run("SELECT id FROM media_posts WHERE user_id = %s ORDER BY id DESC LIMIT 1",
              (int(user_id),), fetch="one") or {}
    return int(row.get("id") or 0)


def list_posts(limit=30, include_hidden=False):
    where = "" if include_hidden else "WHERE COALESCE(p.hidden,0) = 0 "
    rows = run("SELECT p.id, p.user_id, p.mime, p.bytes, p.caption, p.created_at, "
               "COALESCE(p.hidden,0) AS hidden, COALESCE(p.reported,0) AS reported, "
               "u.username, COALESCE(u.badge,0) AS badge, COALESCE(u.check_kind,'') AS check_kind, "
               "(u.avatar IS NOT NULL AND u.avatar <> '') AS has_avatar, "
               "(SELECT COUNT(*) FROM media_likes l WHERE l.post_id = p.id) AS likes, "
               "(SELECT COUNT(*) FROM media_comments c WHERE c.post_id = p.id) AS comments "
               "FROM media_posts p JOIN users u ON u.id = p.user_id " + where +
               "ORDER BY p.id DESC LIMIT %s", (int(limit),), fetch="all") or []
    return rows


def post_by_id(post_id):
    return run("SELECT p.id, p.user_id, p.mime, p.bytes, p.caption, p.created_at, "
               "COALESCE(p.hidden,0) AS hidden, u.username "
               "FROM media_posts p JOIN users u ON u.id = p.user_id WHERE p.id = %s",
               (int(post_id),), fetch="one")


def post_data(post_id):
    row = run("SELECT mime, data FROM media_posts WHERE id = %s AND COALESCE(hidden,0) = 0",
              (int(post_id),), fetch="one")
    return row


def toggle_like(post_id, user_id):
    row = run("SELECT id FROM media_likes WHERE post_id = %s AND user_id = %s LIMIT 1",
              (int(post_id), int(user_id)), fetch="one")
    if row:
        run("DELETE FROM media_likes WHERE id = %s", (row["id"],))
        liked = False
    else:
        run("INSERT INTO media_likes (post_id, user_id, created_at) VALUES (%s, %s, %s)",
            (int(post_id), int(user_id), now()))
        liked = True
    return liked, likes_count(post_id)


def likes_count(post_id):
    row = run("SELECT COUNT(*) AS n FROM media_likes WHERE post_id = %s",
              (int(post_id),), fetch="one") or {}
    return int(row.get("n") or 0)


def liked_by(post_id, user_id):
    if not user_id:
        return False
    row = run("SELECT id FROM media_likes WHERE post_id = %s AND user_id = %s LIMIT 1",
              (int(post_id), int(user_id)), fetch="one")
    return bool(row)


def add_comment(post_id, user_id, body):
    text = (body or "").strip()
    if not text:
        return False
    run("INSERT INTO media_comments (post_id, user_id, body, created_at) "
        "VALUES (%s, %s, %s, %s)", (int(post_id), int(user_id), text[:500], now()))
    return True


def comments_for(post_id, limit=30):
    return run("SELECT c.id, c.body, c.created_at, u.username, c.user_id, "
               "COALESCE(u.badge,0) AS badge, COALESCE(u.check_kind,'') AS check_kind, "
               "COALESCE(u.handle,'') AS handle, "
               "(u.avatar IS NOT NULL AND u.avatar <> '') AS has_avatar "
               "FROM media_comments c JOIN users u ON u.id = c.user_id "
               "WHERE c.post_id = %s ORDER BY c.id ASC LIMIT %s",
               (int(post_id), int(limit)), fetch="all") or []


def report_post(post_id):
    run("UPDATE media_posts SET reported = 1 WHERE id = %s", (int(post_id),))


def set_post_hidden(post_id, flag=1):
    run("UPDATE media_posts SET hidden = %s WHERE id = %s",
        (1 if flag else 0, int(post_id)))


def delete_post(post_id):
    run("DELETE FROM media_comments WHERE post_id = %s", (int(post_id),))
    run("DELETE FROM media_likes WHERE post_id = %s", (int(post_id),))
    run("DELETE FROM media_posts WHERE id = %s", (int(post_id),))


# --------------------------------------------------------------------------- #
# the daily wheel: one spin per account per day, decided on the server
# --------------------------------------------------------------------------- #
def last_wheel_spin(user_id):
    return run("SELECT id, prize_key, prize_label, points, created_at FROM wheel_spins "
               "WHERE user_id = %s ORDER BY id DESC LIMIT 1", (int(user_id),), fetch="one")


def wheel_spin_save(user_id, prize_key, prize_label, points=0):
    run("INSERT INTO wheel_spins (user_id, prize_key, prize_label, points, created_at) "
        "VALUES (%s, %s, %s, %s, %s)",
        (int(user_id), str(prize_key or "")[:40], str(prize_label or "")[:80],
         int(points or 0), now()))
    row = run("SELECT MAX(id) AS id FROM wheel_spins WHERE user_id = %s", (int(user_id),),
              fetch="one") or {}
    return int(row.get("id") or 0)


def wheel_recent(limit=40):
    return run("SELECT w.id, w.prize_label, w.points, w.created_at, u.username "
               "FROM wheel_spins w LEFT JOIN users u ON u.id = w.user_id "
               "ORDER BY w.id DESC LIMIT %s", (int(limit),), fetch="all") or []


# --------------------------------------------------------------------------- #
# monabbeh APK releases (uploaded from /admin/monabbeh)
# --------------------------------------------------------------------------- #
def monabbeh_save_release(version, notes, filename, sha256, data, user_id=None,
                          version_code=None):
    """Insert or replace the release for one version."""
    stamp = now()
    row = run("SELECT id FROM monabbeh_releases WHERE version = %s LIMIT 1",
              (str(version),), fetch="one")
    if row:
        run("UPDATE monabbeh_releases SET notes = %s, filename = %s, bytes = %s, "
            "sha256 = %s, data = %s, created_at = %s, uploaded_by = %s, "
            "version_code = %s WHERE id = %s",
            (str(notes or ""), str(filename), int(len(data)), str(sha256), data,
             stamp, user_id, version_code, int(row["id"])))
        return int(row["id"])
    run("INSERT INTO monabbeh_releases (version, notes, filename, bytes, sha256, data, "
        "created_at, uploaded_by, version_code) VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s)",
        (str(version), str(notes or ""), str(filename), int(len(data)), str(sha256),
         data, stamp, user_id, version_code))
    row = run("SELECT id FROM monabbeh_releases WHERE version = %s LIMIT 1",
              (str(version),), fetch="one") or {}
    return int(row.get("id") or 0)


def monabbeh_release(version):
    return run("SELECT id, version, notes, filename, bytes, sha256, data, created_at "
               "FROM monabbeh_releases WHERE version = %s LIMIT 1",
               (str(version),), fetch="one")


def monabbeh_latest():
    return run("SELECT id, version, notes, filename, bytes, sha256, created_at, "
               "version_code FROM monabbeh_releases "
               "ORDER BY COALESCE(version_code, 0) DESC, id DESC LIMIT 1", fetch="one")


def monabbeh_releases(limit=40):
    return run("SELECT id, version, notes, filename, bytes, sha256, created_at, "
               "uploaded_by, version_code FROM monabbeh_releases "
               "ORDER BY COALESCE(version_code, 0) DESC, id DESC LIMIT %s",
               (int(limit),), fetch="all") or []


def monabbeh_delete_release(version):
    run("DELETE FROM monabbeh_releases WHERE version = %s", (str(version),))
