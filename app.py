#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
نزّلها - simple self-hosted video / audio downloader.

Paste a link, pick a quality, get the file. Built on yt-dlp + ffmpeg.
"""

import base64
import datetime
import io
import hashlib
import hmac
import ipaddress
import json
import os
import re
import secrets
import shlex
import shutil
import socket
import subprocess
import sys
import tempfile
import threading
import time
import uuid
from functools import wraps
from pathlib import Path

from urllib.parse import quote, urlencode, urlsplit, urlunsplit

from flask import (Flask, abort, g, jsonify, make_response, redirect,
                   render_template, request, send_file, send_from_directory)

import apkcheck
import scanfeed
import store

APP_NAME = os.environ.get("SITE_NAME", "نزّلها")
BADGE_PRICE = int(os.environ.get("BADGE_PRICE_POINTS", "300") or 300)

VBADGE_SVG = (
    '<svg class="vbadge" viewBox="0 0 24 24" width="15" height="15" role="img" '
    'aria-label="حساب موثّق"><circle cx="12" cy="12" r="10" fill="var(--accent,#c9f24d)"/>'
    '<path d="M7.4 12.4l3.1 3.1 6.1-6.6" fill="none" stroke="#0a0a0a" stroke-width="2.3" '
    'stroke-linecap="round" stroke-linejoin="round"/></svg>'
)


def pro_ok(user_id):
    """Pro or the owner: the only accounts allowed above FREE_MAX_HEIGHT."""
    if not user_id:
        return False
    try:
        full = store.user_by_id(user_id) or {}
    except Exception:  # noqa: BLE001
        return False
    return bool(store.plan_active(full) or is_admin_user(full))


def is_admin_user(user):
    """The owner's bypass is decided here, from the database role, never the form."""
    return bool(user and int(user.get("is_admin") or 0))


CHECK_BLUE = (
    '<svg class="vbadge" viewBox="0 0 24 24" width="15" height="15" role="img" '
    'aria-label="حساب متحقق"><circle cx="12" cy="12" r="10" fill="#2f80ed"/>'
    '<path d="M7.4 12.4l3.1 3.1 6.1-6.6" fill="none" stroke="#fff" stroke-width="2.3" '
    'stroke-linecap="round" stroke-linejoin="round"/></svg>'
)
CHECK_GREY = (
    '<svg class="vbadge" viewBox="0 0 24 24" width="15" height="15" role="img" '
    'aria-label="توثيق مبدئي"><circle cx="12" cy="12" r="10" fill="#5c5c5c"/>'
    '<path d="M7.4 12.4l3.1 3.1 6.1-6.6" fill="none" stroke="#fff" stroke-width="2.3" '
    'stroke-linecap="round" stroke-linejoin="round"/></svg>'
)


def vbadge(flag):
    """The little verified seal, only when the account has it."""
    from markupsafe import Markup
    return Markup(VBADGE_SVG) if flag else Markup("")


def ubadge(row):
    """Every mark an account can carry: blue check, grey check, or the paid seal."""
    from markupsafe import Markup
    if not row:
        return Markup("")
    kind = str(row.get("check_kind") or "").strip().lower()
    if kind == "blue":
        return Markup(CHECK_BLUE)
    if kind == "grey":
        return Markup(CHECK_GREY)
    if int(row.get("badge") or 0):
        return Markup(VBADGE_SVG)
    return Markup("")


def at_name(row):
    """@handle when the account has one, the plain username otherwise."""
    if not row:
        return ""
    return "@" + (row.get("handle") or row.get("username") or "")


BASE_TMP = Path(os.environ.get("DOWNLOAD_DIR") or (Path(os.environ.get("TMPDIR") or "/tmp") / "saeed-net"))
BASE_TMP.mkdir(parents=True, exist_ok=True)

COOKIES_FILE = os.environ.get("COOKIES_FILE", "").strip()
PROXY = os.environ.get("PROXY", "").strip()
EXTRA_ARGS = os.environ.get("YTDLP_EXTRA_ARGS", "").strip()
# YouTube refuses datacenter IPs on the default web client. Asking yt-dlp for a list of
# clients makes it try them in order until one answers, with no cookies and no proxy.
YT_CLIENT = os.environ.get("YT_CLIENT", "").strip()

MAX_CONCURRENT = int(os.environ.get("MAX_CONCURRENT", "2"))
MAX_JOB_SECONDS = int(os.environ.get("MAX_JOB_SECONDS", "900"))       # 15 min per download
JOB_TTL_SECONDS = int(os.environ.get("JOB_TTL_SECONDS", "7200"))      # keep files 2 hours
INFO_TIMEOUT = int(os.environ.get("INFO_TIMEOUT", "60"))
PLAYLIST_MAX = int(os.environ.get("PLAYLIST_MAX", "20"))             # videos per playlist run

app = Flask(__name__)
app.jinja_env.globals["vbadge"] = vbadge
app.jinja_env.globals["ubadge"] = ubadge
app.jinja_env.globals["at_name"] = at_name
app.config["JSON_AS_ASCII"] = False
# keep the app's own info lines (alerts) in the server log
import logging  # noqa: E402
logging.basicConfig(level=logging.INFO)
app.logger.setLevel(logging.INFO)

SESSION_COOKIE = "sn_session"
OWNER_SETUP_TOKEN = (os.environ.get("OWNER_SETUP_TOKEN") or "").strip()
OWNER_SETUP_EXPIRES = (os.environ.get("OWNER_SETUP_EXPIRES") or "").strip()
CSRF_COOKIE = "sn_csrf"

DB_READY = {"ok": False}


# --------------------------------------------------------------------------- #
# signing in with a phone number and a code sent on WhatsApp
# --------------------------------------------------------------------------- #
WA_TOKEN = os.environ.get("WA_TOKEN", "").strip()
WA_PHONE_ID = os.environ.get("WA_PHONE_ID", "").strip()
WA_TEMPLATE = os.environ.get("WA_TEMPLATE", "otp_ar").strip()
WA_LANG = os.environ.get("WA_LANG", "ar").strip()
PHONE_COOKIE = "sn_phone"


def wa_ready():
    """True once the WhatsApp Cloud API credentials are on the server."""
    return bool(WA_TOKEN and WA_PHONE_ID)


def wa_send_code(phone, code):
    if not wa_ready():
        return False
    import urllib.request
    url = "https://graph.facebook.com/v21.0/%s/messages" % WA_PHONE_ID
    payload = {
        "messaging_product": "whatsapp",
        "to": phone,
        "type": "template",
        "template": {"name": WA_TEMPLATE, "language": {"code": WA_LANG},
                     "components": [{"type": "body",
                                     "parameters": [{"type": "text", "text": code}]}]},
    }
    req = urllib.request.Request(
        url, data=json.dumps(payload).encode("utf-8"),
        headers={"Authorization": "Bearer " + WA_TOKEN,
                 "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=20) as resp:
            ok = 200 <= resp.status < 300
        app.logger.info("otp whatsapp -> %s", ok)
        return ok
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("otp whatsapp failed: %s", str(exc)[:200])
        return False


def _phone_page(message="", phone="", step="phone", status=200):
    t = csrf_token()
    return csrf_page(render_template("auth_phone.html", app_name=APP_NAME, message=message,
                                     phone=phone, step=step, csrf=t,
                                     wa=wa_ready()), t, status)


@app.get("/login/phone")
def login_phone_page():
    return _phone_page(phone=(request.cookies.get(PHONE_COOKIE) or ""))


@app.post("/login/phone")
def login_phone_post():
    if not csrf_ok():
        return _phone_page("الصفحة قديمة، جرّب تاني.", status=400)
    phone = store.norm_phone(request.form.get("phone"))
    if not phone:
        return _phone_page("اكتب رقم موبايل مصري صح، مثال 01012345678.", status=400)
    if not wa_ready():
        return _phone_page("الدخول بالكود لسه مش متفعّل على السيرفر. استخدم الاسم والباسورد دلوقتي.",
                           phone=phone, status=503)
    if store.otp_recent_count(phone, 60) >= 3:
        return _phone_page("طلبت كود كتير. استنى ساعة وجرّب تاني.", phone=phone, status=429)
    code = "%06d" % secrets.randbelow(1000000)
    try:
        store.otp_create(phone, code, 10)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("otp store failed: %s", exc)
        return _phone_page("حصلت مشكلة، جرّب تاني.", phone=phone, status=500)
    if not wa_send_code(phone, code):
        return _phone_page("مش عارف أبعت الكود على واتساب دلوقتي. جرّب تاني بعد شوية.",
                           phone=phone, status=502)
    resp = _phone_page("بعتنالك كود على واتساب. اكتبه تحت.", phone=phone, step="code")
    resp.set_cookie(PHONE_COOKIE, phone, max_age=600, httponly=True, secure=True,
                    samesite="Lax", path="/")
    return resp


@app.post("/login/code")
def login_code_post():
    if not csrf_ok():
        return _phone_page("الصفحة قديمة، جرّب تاني.", status=400)
    phone = store.norm_phone(request.cookies.get(PHONE_COOKIE) or request.form.get("phone"))
    code = "".join(ch for ch in (request.form.get("code") or "") if ch.isdigit())
    if not phone or len(code) < 4:
        return _phone_page("الكود ناقص. جرّب تاني.", phone=phone, step="code", status=400)
    if not store.otp_check(phone, code):
        return _phone_page("الكود غلط أو خلص وقته. اطلب كود جديد.", phone=phone,
                           step="code", status=400)
    user = store.phone_user(phone)
    if not user:
        name = "u" + phone[-6:]
        for _ in range(6):
            try:
                user = store.create_user(name, secrets.token_urlsafe(18), client_ip())
                break
            except store.NameTaken:
                name = "u" + str(secrets.randbelow(10 ** 7))
            except Exception as exc:  # noqa: BLE001
                app.logger.warning("phone signup failed: %s", exc)
                user = None
                break
        if not user:
            return _phone_page("مش عارف أعمل حساب للرقم ده. جرّب تاني.", status=500)
        store.set_user_phone(user["id"], phone)
        store.ensure_invite_code(user["id"])
    token = store.create_session(user["id"])
    resp = set_session_cookie(make_response(redirect("/")), token)
    resp.delete_cookie(PHONE_COOKIE, path="/")
    return resp


# --------------------------------------------------------------------------- #
# the little strip at the top: date, clock and Cairo weather
# --------------------------------------------------------------------------- #
WEATHER_CACHE = {"at": 0, "data": {}}
WEATHER_TTL = 900  # 15 minutes


WEATHER_UA = "nazzelha/1.6 (+https://saeed-net.onrender.com)"
MET_SYMBOL_AR = [
    ("thunder", "\u0631\u0639\u062f \u0648\u0628\u0631\u0642"),
    ("snow", "\u062a\u0644\u062c"),
    ("sleet", "\u0645\u0637\u0631 \u0648\u062a\u0644\u062c"),
    ("heavyrain", "\u0645\u0637\u0631 \u063a\u0632\u064a\u0631"),
    ("lightrain", "\u0645\u0637\u0631 \u062e\u0641\u064a\u0641"),
    ("rain", "\u0645\u0637\u0631"),
    ("drizzle", "\u0631\u0634"),
    ("fog", "\u0634\u0628\u0648\u0631\u0629"),
    ("partlycloudy", "\u063a\u064a\u0648\u0645 \u062e\u0641\u064a\u0641\u0629"),
    ("fair", "\u063a\u064a\u0648\u0645 \u062e\u0641\u064a\u0641\u0629"),
    ("cloudy", "\u063a\u0627\u064a\u0645"),
    ("clear", "\u0635\u0627\u0641\u064a"),
]


def _get_json(url, timeout=8):
    import urllib.request
    req = urllib.request.Request(url, headers={"User-Agent": WEATHER_UA, "Accept": "application/json"})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return json.loads(resp.read().decode("utf-8", "replace") or "{}")


def _weather_open_meteo():
    url = ("https://api.open-meteo.com/v1/forecast?latitude=30.0444&longitude=31.2357"
           "&current=temperature_2m,weather_code&timezone=Africa%2FCairo")
    cur = (_get_json(url) or {}).get("current") or {}
    temp = cur.get("temperature_2m")
    if temp is None:
        return None
    return {"temp": temp, "code": cur.get("weather_code"), "label": None}


def _weather_met_no():
    url = "https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=30.0444&lon=31.2357"
    data = _get_json(url, timeout=9) or {}
    series = (((data.get("properties") or {}).get("timeseries")) or [])
    if not series:
        return None
    first = series[0] or {}
    temp = (((first.get("data") or {}).get("instant") or {}).get("details") or {}).get("air_temperature")
    if temp is None:
        return None
    blk = (first.get("data") or {})
    symbol = (((blk.get("next_1_hours") or blk.get("next_6_hours") or {}).get("summary") or {}).get("symbol_code")) or ""
    label = ""
    for key, ar in MET_SYMBOL_AR:
        if key in symbol:
            label = ar
            break
    return {"temp": temp, "code": None, "label": label or None}


def cairo_weather():
    """Two keyless sources, cached 15 minutes, so a bad moment upstream is not a broken strip."""
    now_ts = time.time()
    if WEATHER_CACHE["data"] and now_ts - WEATHER_CACHE["at"] < WEATHER_TTL:
        return WEATHER_CACHE["data"]
    for fetch in (_weather_open_meteo, _weather_met_no):
        try:
            out = fetch()
        except Exception as exc:  # noqa: BLE001
            app.logger.warning("weather %s failed: %s", fetch.__name__, str(exc)[:120])
            out = None
        if out and out.get("temp") is not None:
            WEATHER_CACHE["at"] = now_ts
            WEATHER_CACHE["data"] = out
            return out
    return WEATHER_CACHE["data"] or {}


@app.get("/api/strip")
def api_strip():
    w = cairo_weather()
    return jsonify({"ok": True, "city": "القاهرة", "temp": w.get("temp"),
                    "code": w.get("code"), "label": w.get("label")})


# --------------------------------------------------------------------------- #
# forgotten password: a request goes to the owner, who hands out the link
# --------------------------------------------------------------------------- #
RESET_MINUTES = int(os.environ.get("RESET_LINK_MINUTES", "60") or 60)
RESET_CODES_PER_HOUR = int(os.environ.get("RESET_CODES_PER_HOUR", "3") or 3)
RESET_IPS_PER_HOUR = int(os.environ.get("RESET_IPS_PER_HOUR", "10") or 10)
# one answer for both cases: whether a number has an account or not
RESET_SAID = ("لو الرقم ده متسجل عندنا، بعتنالك كود على واتساب. اكتبه في الصفحة اللي بعدها. "
              "ولو مش متسجل، مفيش حاجة هتحصل.")
RESET_SAID_OWNER = ("الطلب وصل للمالك وهيوصلك لينك على نفس الرقم. لو مش متسجل، مفيش حاجة هتحصل.")


def _forgot_page(said="", status=200, mode=""):
    t = csrf_token()
    return csrf_page(render_template("forgot.html", app_name=APP_NAME, csrf=t, said=said,
                                     mode=mode or ("code" if wa_ready() else "owner")), t, status)


def _code_page(message="", status=200):
    t = csrf_token()
    return csrf_page(render_template("forgot_code.html", app_name=APP_NAME, csrf=t,
                                     message=message, wa=wa_ready()), t, status)


@app.get("/forgot")
def forgot_page():
    return _forgot_page()


@app.post("/forgot")
def forgot_post():
    if not csrf_ok():
        return _forgot_page("الصفحة قديمة، جرّب تاني.", 400)
    raw = (request.form.get("phone") or "").strip()
    ip = client_ip()
    try:
        if store.reset_ip_count(ip, 60) >= RESET_IPS_PER_HOUR:
            return _forgot_page("طلبت كتير من نفس الجهاز. استنى ساعة وجرّب تاني.", 429)
        store.reset_ip_note(ip)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("reset throttle failed: %s", exc)
    phone = store.norm_phone(raw)
    found = None
    if len(phone) >= 9:
        try:
            found = store.user_by_phone(phone)
        except Exception as exc:  # noqa: BLE001
            app.logger.warning("reset lookup failed: %s", exc)

    if wa_ready():
        if found:
            try:
                if store.otp_recent_count(phone, 60) >= RESET_CODES_PER_HOUR:
                    return _forgot_page("طلبت كود كتير للرقم ده. استنى ساعة وجرّب تاني.", 429)
                code = "%06d" % secrets.randbelow(1000000)
                store.otp_create(phone, code, 10)
                sent = wa_send_code(phone, code)
            except Exception as exc:  # noqa: BLE001
                app.logger.warning("reset code failed: %s", exc)
                sent = False
            if not sent:
                # the sender is down: fall back to the owner, and say so honestly
                try:
                    alert_owner("reset", "", store.create_reset_request(found["id"], phone))
                except Exception as exc:  # noqa: BLE001
                    app.logger.warning("reset fallback failed: %s", exc)
                return _forgot_page("واتساب مش راضي يبعت الكود دلوقتي، فالطلب اتحوّل للمالك "
                                    "وهو هيبعتلك اللينك بنفسه.", 502)
        resp = _forgot_page(RESET_SAID)
        resp.set_cookie(PHONE_COOKIE, phone, max_age=900, httponly=True, secure=True,
                        samesite="Lax", path="/")
        return resp

    # no WhatsApp sender on this server yet: the owner hands out the link by hand
    if found:
        try:
            alert_owner("reset", "", store.create_reset_request(found["id"], raw or phone))
        except Exception as exc:  # noqa: BLE001
            app.logger.warning("reset request failed: %s", exc)
    return _forgot_page(RESET_SAID_OWNER)


@app.get("/forgot/code")
def forgot_code_page():
    if not wa_ready():
        return redirect("/forgot")
    return _code_page()


@app.post("/forgot/code")
def forgot_code_post():
    if not wa_ready():
        return redirect("/forgot")
    if not csrf_ok():
        return _code_page("الصفحة قديمة، جرّب تاني.", 400)
    phone = store.norm_phone(request.cookies.get(PHONE_COOKIE) or request.form.get("phone"))
    code = "".join(ch for ch in (request.form.get("code") or "") if ch.isdigit())
    if not phone or len(code) < 4:
        return _code_page("الكود ناقص. جرّب تاني.", 400)
    try:
        ok = store.otp_check(phone, code)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("reset code check failed: %s", exc)
        ok = False
    if not ok:
        return _code_page("الكود غلط أو خلص وقته. اطلب كود جديد.", 400)
    user = store.user_by_phone(phone)
    if not user:
        return _forgot_page(RESET_SAID)
    try:
        rid = store.create_reset_request(user["id"], phone)
        token, _exp = store.make_reset_token(store.last_reset_id(user["id"]), RESET_MINUTES)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("reset link after code failed: %s", exc)
        return _code_page("حصلت مشكلة، جرّب تاني.", 500)
    resp = redirect("/reset/" + token)
    resp.delete_cookie(PHONE_COOKIE, path="/")
    return resp


@app.get("/reset/<token>")
def reset_page(token):
    row = None
    try:
        row = store.reset_by_token(token)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("reset lookup failed: %s", exc)
    live = store.reset_is_live(row)
    t = csrf_token()
    return csrf_page(render_template("reset.html", app_name=APP_NAME, csrf=t,
                                     live=live, token=token, error=""), t)


@app.post("/reset/<token>")
def reset_post(token):
    row = None
    try:
        row = store.reset_by_token(token)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("reset lookup failed: %s", exc)
    t = csrf_token()
    if not store.reset_is_live(row):
        return csrf_page(render_template("reset.html", app_name=APP_NAME, csrf=t,
                                         live=False, token=token, error=""), t, 410)
    if not csrf_ok():
        return csrf_page(render_template("reset.html", app_name=APP_NAME, csrf=t,
                                         live=True, token=token,
                                         error="الصفحة قديمة، جرّب تاني."), t, 400)
    pw = request.form.get("password") or ""
    pw2 = request.form.get("password2") or ""
    if len(pw) < 8:
        return csrf_page(render_template("reset.html", app_name=APP_NAME, csrf=t,
                                         live=True, token=token,
                                         error="الباسورد قصير، لازم 8 حروف أو أرقام على الأقل."), t, 400)
    if pw != pw2:
        return csrf_page(render_template("reset.html", app_name=APP_NAME, csrf=t,
                                         live=True, token=token,
                                         error="كلمتين الباسورد مش زي بعض."), t, 400)
    try:
        store.finish_reset(row["id"], row["user_id"], pw)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("reset failed: %s", exc)
        return csrf_page(render_template("reset.html", app_name=APP_NAME, csrf=t,
                                         live=True, token=token,
                                         error="حصلت مشكلة، جرّب تاني."), t, 500)
    return redirect("/login?reset=1")


# --------------------------------------------------------------------------- #
# the looks shop: each look is an accent colour plus a logo mark
# --------------------------------------------------------------------------- #
PRO_PRICE = int(os.environ.get("PRO_PRICE_EGP", "50") or 50)

THEMES = [
    {"id": "lemon", "name": "لموني", "price": 0, "glyph": "arrow",
     "accent": "#c9f24d", "accent_d": "#b6dd42", "bg": "#000000",
     "card": "#0a0a0a", "card2": "#111111", "line": "#171717"},
    {"id": "mint", "name": "نعناعي", "price": 20, "glyph": "wave",
     "accent": "#5ef2c0", "accent_d": "#49d6a8", "bg": "#000000",
     "card": "#07100d", "card2": "#0c1714", "line": "#14231e"},
    {"id": "ice", "name": "أزرق تلج", "price": 20, "glyph": "bolt",
     "accent": "#7cd4ff", "accent_d": "#63bfe8", "bg": "#000000",
     "card": "#070d12", "card2": "#0b141b", "line": "#13202a"},
    {"id": "rose", "name": "وردي", "price": 30, "glyph": "heart",
     "accent": "#ff8fb1", "accent_d": "#e97a9b", "bg": "#000000",
     "card": "#0d0708", "card2": "#150c0f", "line": "#241318"},
    {"id": "sunset", "name": "غروب", "price": 40, "glyph": "star",
     "accent": "#ffb066", "accent_d": "#e89a52", "bg": "#000000",
     "card": "#0d0a06", "card2": "#15100a", "line": "#241a10"},
    {"id": "mono", "name": "أبيض وأسود", "price": 50, "glyph": "grid",
     "accent": "#f2f2f2", "accent_d": "#d8d8d8", "bg": "#000000",
     "card": "#0b0b0b", "card2": "#141414", "line": "#242424"},
]
THEME_BY_ID = {t["id"]: t for t in THEMES}
DEFAULT_THEME = THEMES[0]


def theme_for(user):
    """The look this user picked, if they own it; the free one otherwise."""
    if not user:
        return DEFAULT_THEME
    tid = (user.get("active_theme") or "").strip()
    return THEME_BY_ID.get(tid, DEFAULT_THEME)


def theme_for_request():
    user = getattr(g, "user", None)
    if not user:
        return DEFAULT_THEME
    tid = (user.get("active_theme") or "").strip()
    return THEME_BY_ID.get(tid, DEFAULT_THEME)


@app.context_processor
def inject_theme():
    """Templates get the current look's id so the stylesheet URL changes with it."""
    try:
        return {"theme_v": theme_for_request()["id"]}
    except Exception:  # noqa: BLE001
        return {"theme_v": DEFAULT_THEME["id"]}


GLYPH_PATHS = {
    "arrow": '<path d="M60 40v44m0 0L44 68m16 16l16-16M40 116h40" fill="none" '
             'stroke="#0a0a0a" stroke-width="10" stroke-linecap="round" stroke-linejoin="round"/>',
    "bolt": '<path d="M76 34L46 86h22l-4 40 30-52H72z" fill="#0a0a0a"/>',
    "wave": '<g fill="#0a0a0a"><rect x="44" y="72" width="10" height="28" rx="5"/>'
            '<rect x="61" y="56" width="10" height="60" rx="5"/>'
            '<rect x="78" y="44" width="10" height="84" rx="5"/>'
            '<rect x="95" y="64" width="10" height="44" rx="5"/></g>',
    "heart": '<path d="M78 112C58 96 44 86 44 70c0-11 9-20 20-20 7 0 12 4 14 8 2-4 7-8 14-8 11 0 20 9 20 20 0 16-14 26-34 42z" fill="#0a0a0a"/>',
    "star": '<path d="M78 36l12 26 28 4-20 20 5 28-25-13-25 13 5-28-20-20 28-4z" fill="#0a0a0a"/>',
    "grid": '<g fill="#0a0a0a"><rect x="44" y="44" width="28" height="28" rx="7"/>'
            '<rect x="84" y="44" width="28" height="28" rx="7"/>'
            '<rect x="44" y="84" width="28" height="28" rx="7"/>'
            '<rect x="84" y="84" width="28" height="28" rx="7"/></g>',
}


def ensure_db():
    """Create the tables on first use; a cold Postgres can be slow to answer."""
    if DB_READY["ok"]:
        return True
    try:
        store.init()
        try:
            store.backfill_invite_codes()
        except Exception as exc:  # noqa: BLE001 - codes are created lazily too
            app.logger.warning("invite code backfill failed: %s", exc)
        DB_READY["ok"] = True
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("database not ready: %s", exc)
    return DB_READY["ok"]


ensure_db()

JOBS = {}
JOBS_LOCK = threading.Lock()
SLOTS = threading.BoundedSemaphore(MAX_CONCURRENT)

PROGRESS_TPL = (
    "download:PROG:%(progress.downloaded_bytes)s/"
    "%(progress.total_bytes)s/%(progress.total_bytes_estimate)s"
)

BAD_SCHEMES = ("file:", "ftp:", "gopher:", "data:", "javascript:")


# --------------------------------------------------------------------------- #
# helpers
# --------------------------------------------------------------------------- #
YT_HOSTS = ("youtube.com", "youtu.be", "youtube-nocookie.com", "googlevideo.com")
YT_MESSAGE = "يوتيوب مش مدعوم دلوقتي. جرّب تيك توك أو إنستجرام أو فيسبوك أو أي موقع تاني."


def is_youtube(url):
    try:
        host = (urlsplit(url or "").netloc or "").lower()
    except Exception:  # noqa: BLE001
        return False
    host = host.split(":")[0]
    return any(host == h or host.endswith("." + h) for h in YT_HOSTS)


SHORT_HOSTS = ("vm.tiktok.com", "vt.tiktok.com", "vm.tiktokv.com", "vt.tiktokv.com")


def resolve_short(url):
    """Share links (vm.tiktok.com/ZM..., /t/...) are followed to the real video first."""
    try:
        parts = urlsplit(url)
    except Exception:  # noqa: BLE001
        return url
    host = (parts.netloc or "").lower().split(":")[0]
    short = any(host == h or host.endswith("." + h) for h in SHORT_HOSTS) or "/t/" in (parts.path or "")
    if not short:
        return url
    import urllib.request
    # 1) TikTok's own oEmbed knows the video id even when the redirect is blocked
    try:
        api = "https://www.tiktok.com/oembed?url=" + quote(url, safe="")
        req = urllib.request.Request(api, headers={
            "User-Agent": ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                           "(KHTML, like Gecko) Chrome/131.0 Safari/537.36"),
            "Accept-Language": "en-US,en;q=0.9",
            "Accept": "application/json",
        })
        with urllib.request.urlopen(req, timeout=8) as resp:
            data = json.loads(resp.read().decode("utf-8", "replace") or "{}")
        vid = str(data.get("embed_product_id") or "")
        if not vid:
            m = re.search(r'data-video-id="(\d+)"', data.get("html") or "")
            vid = m.group(1) if m else ""
        author = (data.get("author_url") or "").rstrip("/")
        if vid and author.startswith("http"):
            canon = "%s/video/%s" % (author, vid)
            app.logger.info("resolved share link by oembed -> %s", canon)
            return canon
        if vid:
            canon = "https://www.tiktok.com/@i/video/%s" % vid
            app.logger.info("resolved share link by oembed (no author) -> %s", canon)
            return canon
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("oembed resolve failed: %s", str(exc)[:120])

    # 2) plain redirect following, as a browser would
    req = urllib.request.Request(url, method="GET", headers={
        "User-Agent": ("Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) "
                       "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1"),
        "Accept": "text/html,application/xhtml+xml",
        "Accept-Language": "en-US,en;q=0.9",
    })
    try:
        # keep cookies: TikTok's shortener sometimes sets one and only then redirects
        import http.cookiejar
        jar = http.cookiejar.CookieJar()
        opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar))
        with opener.open(req, timeout=8) as resp:
            final = resp.geturl()
        if final and final.startswith("http") and final != url:
            app.logger.info("resolved share link %s -> %s", host, urlsplit(final).netloc)
            return final
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("share link resolve failed: %s", str(exc)[:120])
    return url


def tidy_link(url):
    """Drop the tracking junk TikTok adds to share links."""
    try:
        p = urlsplit(url)
    except Exception:  # noqa: BLE001
        return url
    host = (p.netloc or "").lower()
    if host.endswith("tiktok.com") and "/video/" in (p.path or ""):
        return urlunsplit((p.scheme, p.netloc, p.path, "", ""))
    return url


def clean_url(raw):
    """Return a normalised http(s) URL or raise ValueError with an Arabic text."""
    url = (raw or "").strip()
    if not url:
        raise ValueError("اكتب لينك الأول.")
    # people paste "youtube.com/watch?v=..." without a scheme
    if not re.match(r"^[a-zA-Z][a-zA-Z0-9+.-]*://", url):
        url = "https://" + url.lstrip("/")
    low = url.lower()
    if low.startswith(BAD_SCHEMES):
        raise ValueError("اللينك لازم يبدأ بـ http أو https.")
    if not re.match(r"^https?://", low):
        raise ValueError("اللينك مش صح. الصق لينك الفيديو كامل.")
    host = re.sub(r"^https?://", "", low).split("/")[0].split(":")[0]
    if not host or "." not in host:
        raise ValueError("اللينك مش صح. الصق لينك الفيديو كامل.")
    if blocked_host(host):
        raise ValueError("اللينك ده مش مسموح.")
    short_host = (urlsplit(url).netloc or "").lower().split(":")[0]
    was_short = any(short_host == h or short_host.endswith("." + h) for h in SHORT_HOSTS)
    resolved = resolve_short(url)
    if was_short:
        p2 = urlsplit(resolved)
        after = (p2.netloc or "").lower().split(":")[0]
        dead = any(after == h or after.endswith("." + h) for h in SHORT_HOSTS)
        if not dead and after.endswith("tiktok.com"):
            path = p2.path or ""
            dead = "/video/" not in path and "/photo/" not in path
        if dead:
            # it never turned into a real video address: the share link is dead
            raise ValueError("تيك توك مش بيرجّع الفيديو من لينك المشاركة المختصر ده من سيرفرنا. افتح اللينك في المتصفح، وبعدين انسخ اللينك الكامل اللي فيه /video/ والصقه هنا.")
    return tidy_link(resolved)


def blocked_host(host):
    """True for loopback / private / link-local / reserved addresses.

    Keeps a public instance from being used to poke at internal services
    (cloud metadata endpoints, the host's own network).
    """
    if host in ("localhost", "localhost.localdomain"):
        return True
    try:
        infos = socket.getaddrinfo(host, None)
    except (socket.gaierror, UnicodeError):
        return False  # let yt-dlp report the real problem
    for info in infos:
        try:
            ip = ipaddress.ip_address(info[4][0])
        except ValueError:
            continue
        if (ip.is_private or ip.is_loopback or ip.is_link_local
                or ip.is_reserved or ip.is_multicast or ip.is_unspecified):
            return True
    return False


def host_of(url):
    """The site a link points at, used for the owner's 'most used sites' list."""
    try:
        return (urlsplit(url or "").netloc or "").lower().lstrip("www.")[:120]
    except Exception:  # noqa: BLE001
        return ""


def safe_name(name, fallback="video"):
    name = (name or "").strip()
    name = re.sub(r'[\\/:*?"<>|\r\n\t]+', " ", name)
    name = re.sub(r"\s+", " ", name).strip(" .")
    if not name:
        name = fallback
    return name[:120]


def ytdlp_cmd():
    # works whether yt-dlp was installed with pip or as a standalone binary
    if shutil.which("yt-dlp"):
        return ["yt-dlp"]
    return [sys.executable, "-m", "yt_dlp"]


def base_args():
    args = [
        "--no-playlist",
        "--no-warnings",
        "--no-mtime",
        "--newline",
        "--retries", "3",
        "--fragment-retries", "5",
        "--socket-timeout", "20",
    ]
    if COOKIES_FILE and Path(COOKIES_FILE).is_file():
        args += ["--cookies", COOKIES_FILE]
    if PROXY:
        args += ["--proxy", PROXY]
    if YT_CLIENT:
        args += ["--extractor-args", "youtube:player_client=" + YT_CLIENT]
    if EXTRA_ARGS:
        args += shlex.split(EXTRA_ARGS)
    return args


AR_ERRORS = [
    (r"tiktok.*(unable to extract|unexpected response|status code 1020|status code 429)|"
     r"(unable to extract|unexpected response from webpage request).*tiktok",
     "تيك توك رافض التحميل دلوقتي، جرّب تاني بعد شوية."),
    (r"tiktok.*(video not found|status code 10204|no video formats)|"
     r"status code 10204",
     "اللينك ده مش شغال أو الفيديو اتحذف من تيك توك."),
    (r"sign in to confirm|not a bot|confirm you.{0,3}re not a bot",
     "يوتيوب رفض الطلب من سيرفر الموقع (حماية من البوتات). جرّب تاني بعد شوية، أو حط ملف الكوكيز (COOKIES_FILE) على السيرفر."),
    (r"private video|login required|account authentication|only works when logged-in|cookies",
     "المحتوى ده محتاج تسجيل دخول. الموقع مش بيسجّل دخول، فمش هيعرف يوصله."),
    (r"unsupported url|no video formats found|is not a valid url",
     "الموقع ده مش مدعوم أو اللينك مش لينك فيديو."),
    (r"video unavailable|this video is unavailable|has been removed|deleted",
     "الفيديو مش موجود أو اتحذف."),
    (r"not available in your country|geo.?restrict|blocked in your country",
     "الفيديو محجوب جغرافيًا عن سيرفر الموقع."),
    (r"http error 403|forbidden",
     "الموقع رفض التحميل (403). جرّب لينك تاني أو بعد شوية."),
    (r"http error 404|not found",
     "اللينك مش موجود (404). اتأكد إنك ناسخه صح."),
    (r"timed out|timeout|connection reset|temporary failure",
     "الاتصال بالموقع بطيء أو قطع. جرّب تاني."),
    (r"requested format is not available",
     "الجودة دي مش متاحة للفيديو ده. اختار جودة تانية."),
    (r"ffmpeg|ffprobe",
     "مشكلة في ffmpeg على السيرفر (محتاجينه لتجميع الفيديو أو تحويل الصوت)."),
]


def arabic_error(text):
    low = (text or "").lower()
    for pattern, msg in AR_ERRORS:
        if re.search(pattern, low):
            return msg
    return "اللينك ده مش شغال. اتأكد إنه بيفتح في المتصفح، أو جرّب تاني بعد شوية."


def human_size(num):
    """Bytes as a short label: 24.6 MB, 780 KB, or a dash when unknown."""
    try:
        num = float(num or 0)
    except (TypeError, ValueError):
        return "—"
    if num <= 0:
        return "—"
    mb = num / (1024 * 1024)
    if mb >= 100:
        return f"{mb:.0f} MB"
    if mb >= 1:
        return f"{mb:.1f} MB"
    return f"{num / 1024:.0f} KB"


def fmt_size(f):
    """Byte size of one format, falling back to bitrate x duration."""
    size = f.get("filesize") or f.get("filesize_approx") or 0
    if not size:
        tbr = f.get("tbr") or 0
        dur = f.get("duration") or 0
        try:
            if tbr and dur:
                size = int(float(tbr) * 1000 / 8 * float(dur))
        except (TypeError, ValueError):
            size = 0
    try:
        return int(size or 0)
    except (TypeError, ValueError):
        return 0


def size_text_for(formats, height, best_audio_size, duration):
    """Size label for the file a given video height will produce."""
    cands = [f for f in formats
             if f.get("height") and int(f["height"]) == int(height)
             and f.get("vcodec") not in (None, "none")]
    if not cands:
        return "—", False
    progressive = [f for f in cands if f.get("acodec") not in (None, "none")]
    if progressive:
        best = max(progressive, key=lambda f: f.get("tbr") or 0)
        return human_size(fmt_size(best)), not bool(best.get("filesize"))
    best = max(cands, key=lambda f: f.get("tbr") or 0)
    size = fmt_size(best)
    approx = not bool(best.get("filesize"))
    if size and best_audio_size:
        size += best_audio_size
    return human_size(size), approx


def human_time(seconds):
    try:
        seconds = int(seconds or 0)
    except (TypeError, ValueError):
        return ""
    if seconds <= 0:
        return ""
    h, rem = divmod(seconds, 3600)
    m, s = divmod(rem, 60)
    if h:
        return f"{h}:{m:02d}:{s:02d}"
    return f"{m}:{s:02d}"


def cleanup_old():
    now = time.time()
    with JOBS_LOCK:
        dead = [jid for jid, j in JOBS.items() if now - j["created"] > JOB_TTL_SECONDS]
        for jid in dead:
            j = JOBS.pop(jid)
            shutil.rmtree(j["dir"], ignore_errors=True)
    try:
        for p in BASE_TMP.iterdir():
            if now - p.stat().st_mtime > JOB_TTL_SECONDS:
                if p.is_dir():
                    shutil.rmtree(p, ignore_errors=True)
                else:
                    try:
                        p.unlink()
                    except OSError:
                        pass
    except OSError:
        pass


def janitor():
    while True:
        time.sleep(600)
        try:
            cleanup_old()
        except Exception:
            pass


# --------------------------------------------------------------------------- #
# download worker
# --------------------------------------------------------------------------- #
TIME_RE = re.compile(r"^\d{1,2}:\d{2}(:\d{2})?$")
STICKER_MAX_SECONDS = int(os.environ.get("STICKER_MAX_SECONDS", "30") or 30)
FREE_MAX_HEIGHT = int(os.environ.get("FREE_MAX_HEIGHT", "720") or 720)


def seconds_of(stamp):
    """'1:20' or '0:01:20' -> seconds. None when it is not a time."""
    txt = str(stamp or "").strip()
    if not TIME_RE.match(txt):
        return None
    parts = [int(x) for x in txt.split(":")]
    while len(parts) < 3:
        parts.insert(0, 0)
    return parts[0] * 3600 + parts[1] * 60 + parts[2]


def build_download_cmd(url, quality, outdir, playlist=False, subs=False, start="", end=""):
    cmd = ytdlp_cmd() + base_args()
    if playlist:
        # the whole list in one go: one folder per playlist, numbered files inside
        cmd += ["--yes-playlist", "--playlist-end", str(PLAYLIST_MAX),
                "--ignore-errors", "--max-filesize", "500M"]
        cmd += ["-o", str(Path(outdir) / "%(playlist_title,playlist_id).80B" /
                          "%(playlist_index)03d - %(title).100B.%(ext)s")]
    else:
        cmd += ["-o", str(Path(outdir) / "%(title).120B.%(ext)s")]
    cmd += ["--progress-template", PROGRESS_TPL]

    if quality == "sticker":
        # only the sound matters, so do not pull the video down at all
        cmd += ["-f", "ba/b"]
    elif quality == "audio":
        cmd += ["-f", "ba/b", "-x", "--audio-format", "mp3", "--audio-quality", "0"]
    else:
        try:
            height = int(quality)
        except (TypeError, ValueError):
            height = 0
        if height > 0:
            fmt = (
                f"bv*[height<={height}][ext=mp4]+ba[ext=m4a]"
                f"/bv*[height<={height}]+ba"
                f"/b[height<={height}]/b"
            )
        else:
            fmt = "bv*[ext=mp4]+ba[ext=m4a]/bv*+ba/b"
        cmd += ["-f", fmt, "--merge-output-format", "mp4"]

    if subs:
        cmd += ["--write-subs", "--write-auto-subs", "--sub-langs", "ar.*,en.*,ar,en",
                "--embed-subs", "--convert-subs", "srt"]
    if start and end and TIME_RE.match(start) and TIME_RE.match(end):
        cmd += ["--download-sections", "*%s-%s" % (start, end)]

    cmd.append(url)
    return cmd


def has_audio_stream(path):
    ff = shutil.which("ffprobe")
    if not ff:
        return True
    try:
        proc = subprocess.run([ff, "-v", "error", "-select_streams", "a",
                               "-show_entries", "stream=index", "-of", "csv=p=0", str(path)],
                              capture_output=True, text=True, timeout=60)
        return bool((proc.stdout or "").strip())
    except Exception:  # noqa: BLE001
        return True


def make_audio_sticker(src, start="", end="", title=""):
    """Cut a short piece and hand it back as an Ogg voice note.

    WhatsApp treats an Ogg/Opus file as a voice note, so the piece is encoded
    once here. Returns (path, reason): reason is "noaudio" when the video has no
    sound at all, "fail" for anything else.
    """
    ff = shutil.which("ffmpeg")
    if not ff:
        return "", "fail"
    if not has_audio_stream(src):
        return "", "noaudio"
    s0 = seconds_of(start) or 0
    s1 = seconds_of(end)
    if s1 is None or s1 <= s0:
        s1 = s0 + STICKER_MAX_SECONDS
    if s1 - s0 > STICKER_MAX_SECONDS:
        s1 = s0 + STICKER_MAX_SECONDS
    name = safe_name(title, "ستيكر") + ".ogg"
    out = Path(src).with_name(name)
    # libopus first; some ffmpeg builds ship only the experimental "opus" encoder
    for encoder in ("libopus", "opus", "libvorbis"):
        cmd = [ff, "-y", "-ss", str(s0), "-t", str(s1 - s0), "-i", str(src),
               "-vn", "-c:a", encoder]
        if encoder != "libvorbis":
            cmd += ["-b:a", "64k", "-ar", "48000", "-ac", "1"]
        cmd.append(str(out))
        try:
            proc = subprocess.run(cmd, capture_output=True, text=True, timeout=300)
            if proc.returncode == 0 and out.is_file() and out.stat().st_size > 0:
                return str(out), ""
            app.logger.warning("sticker %s failed: %s", encoder, (proc.stderr or "")[-200:])
        except Exception as exc:  # noqa: BLE001
            app.logger.warning("sticker %s failed: %s", encoder, exc)
    return "", "fail"


def shrink_video(src, height=720, crf=30):
    """Re-encode a finished file smaller. Returns the new path or "" when it fails."""
    ff = shutil.which("ffmpeg")
    if not ff:
        return ""
    out = src.with_name(src.stem + "-small" + src.suffix)
    cmd = [ff, "-y", "-i", str(src), "-vf", "scale=-2:%d" % height,
           "-c:v", "libx264", "-crf", str(crf), "-preset", "veryfast",
           "-c:a", "aac", "-b:a", "96k", str(out)]
    try:
        proc = subprocess.run(cmd, capture_output=True, text=True, timeout=600)
        if proc.returncode != 0 or not out.is_file() or out.stat().st_size == 0:
            app.logger.warning("shrink failed: %s", (proc.stderr or "")[-200:])
            return ""
        if out.stat().st_size >= src.stat().st_size:
            out.unlink(missing_ok=True)
            return ""
        return str(out)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("shrink error: %s", exc)
        return ""


def run_job(job_id):
    with JOBS_LOCK:
        job = JOBS.get(job_id)
    if not job:
        return

    with SLOTS:
        job["status"] = "running"
        cmd = build_download_cmd(job["url"], job["quality"], job["dir"],
                                 playlist=(job.get("kind") == "playlist"),
                                 subs=bool(job.get("subs")),
                                 start=job.get("start") or "",
                                 end=job.get("end") or "")
        cmd.insert(1, "--continue")
        tail = []
        try:
            proc = subprocess.Popen(
                cmd,
                stdout=subprocess.PIPE,
                stderr=subprocess.STDOUT,
                text=True,
                bufsize=1,
                errors="replace",
            )
            assert proc.stdout is not None
            with JOBS_LOCK:
                job["proc"] = proc

            timed_out = {"v": False}

            def _kill():
                timed_out["v"] = True
                try:
                    proc.kill()
                except Exception:
                    pass

            killer = threading.Timer(MAX_JOB_SECONDS, _kill)
            killer.daemon = True
            killer.start()

            for line in proc.stdout:
                line = line.rstrip("\n")
                if line.startswith("PROG:"):
                    try:
                        _, done, total, estimate = line.split(":")
                        total = int(float(total)) if total not in ("", "NA", "None") else 0
                        if total <= 0:
                            total = int(float(estimate)) if estimate not in ("", "NA", "None") else 0
                        done = int(float(done)) if done not in ("", "NA", "None") else 0
                        if total > 0:
                            local = max(0, min(99, int(done * 100 / total)))
                            job["bytes"] = done
                            job["total_bytes"] = total
                            items = int(job.get("items_total") or 0)
                            if items > 1:
                                idx = max(1, int(job.get("item") or 1))
                                job["percent"] = max(0, min(99, int(((idx - 1) + local / 100.0) * 100 / items)))
                            else:
                                job["percent"] = local
                    except (ValueError, TypeError):
                        pass
                elif line.startswith("[download] Downloading item "):
                    m = re.search(r"item (\d+) of (\d+)", line)
                    if m:
                        job["item"] = int(m.group(1))
                        job["items_total"] = int(m.group(2))
                elif line.strip():
                    tail.append(line)
                    tail = tail[-40:]
            proc.wait()
            killer.cancel()

            with JOBS_LOCK:
                job["proc"] = None
            if job.get("pause_requested"):
                job["status"] = "paused"
                job["pause_requested"] = False
                return

            if timed_out["v"]:
                job["status"] = "error"
                job["error"] = "التحميل خد وقت أطول من المسموح. جرّب فيديو أقصر أو جودة أقل."
                return

            if proc.returncode != 0:
                job["status"] = "error"
                job["error"] = arabic_error("\n".join(tail))
                job["detail"] = "\n".join(tail[-6:])
                return

            files = [
                p for p in Path(job["dir"]).rglob("*")
                if p.is_file() and p.suffix.lower() not in (".part", ".ytdl", ".temp", ".json")
            ]
            if not files:
                job["status"] = "error"
                job["error"] = "التحميل خلص من غير ملف. جرّب لينك تاني."
                return

            if job.get("kind") == "playlist":
                # one file for the user to grab: everything inside one zip
                archive_base = str(BASE_TMP / (job_id + "-playlist"))
                try:
                    shutil.make_archive(archive_base, "zip", root_dir=job["dir"])
                except Exception as exc:  # noqa: BLE001
                    job["status"] = "error"
                    job["error"] = "مش عارف أضغط ملفات القائمة في ملف واحد. جرّب تاني."
                    job["detail"] = str(exc)[:300]
                    return
                out = Path(archive_base + ".zip")
                job["files"] = len(files)
                job["filename"] = "%s.zip" % safe_name(job.get("title"), "playlist")
                job["path"] = str(out)
                job["size"] = out.stat().st_size
                job["percent"] = 100
                job["status"] = "done"
                if job.get("user_id"):
                    try:
                        store.add_history(job["user_id"], job["url"], job.get("title") or "",
                                          job.get("quality") or "0", job["size"], "zip")
                    except Exception as exc:  # noqa: BLE001
                        app.logger.warning("history not saved: %s", exc)
                if job.get("guest"):
                    try:
                        store.guest_add(job["guest"], "")
                    except Exception:  # noqa: BLE001
                        pass
                try:
                    store.download_event(job.get("host"), job.get("title"),
                                         job.get("user_id"), "playlist")
                except Exception as exc:  # noqa: BLE001
                    app.logger.warning("stats not saved: %s", exc)
                notify_done(job)
                return

            out = max(files, key=lambda p: p.stat().st_size)
            if job.get("quality") == "sticker":
                ogg, why = make_audio_sticker(out, job.get("start") or "",
                                              job.get("end") or "", job.get("title") or "")
                if not ogg:
                    job["status"] = "error"
                    job["error"] = ("الفيديو ده مفيهوش صوت أصلاً، فمفيش ستيكر يطلع منه."
                                    if why == "noaudio"
                                    else "مش عارف أحوّل المقطع لستيكر صوتي. جرّب فيديو تاني.")
                    return
                out = Path(ogg)
            if job.get("compress") and out.suffix.lower() in (".mp4", ".mkv", ".webm", ".mov"):
                small = shrink_video(out)
                if small:
                    try:
                        out.unlink()
                    except OSError:
                        pass
                    out = Path(small)
                    job["shrunk"] = 1
            ext = out.suffix.lstrip(".") or "mp4"
            job["filename"] = f"{safe_name(job.get('title'))}.{ext}"
            job["path"] = str(out)
            job["size"] = out.stat().st_size
            job["percent"] = 100
            job["status"] = "done"
            if job.get("user_id"):
                try:
                    store.add_history(job["user_id"], job["url"], job.get("title") or "",
                                      job.get("quality") or "0", job["size"], ext)
                except Exception as exc:  # noqa: BLE001
                    app.logger.warning("history not saved: %s", exc)
            if job.get("guest"):
                try:
                    store.guest_add(job["guest"], "")
                except Exception:  # noqa: BLE001
                    pass
            try:
                store.download_event(job.get("host"), job.get("title"),
                                     job.get("user_id"), job.get("kind") or "video")
            except Exception as exc:  # noqa: BLE001
                app.logger.warning("stats not saved: %s", exc)
            notify_done(job)
        except FileNotFoundError:
            job["status"] = "error"
            job["error"] = "مش لاقي yt-dlp على السيرفر. راجع التثبيت."
        except Exception as exc:  # noqa: BLE001
            job["status"] = "error"
            job["error"] = "حصل خطأ غير متوقع أثناء التحميل. جرّب تاني."
            job["detail"] = str(exc)[:300]


# --------------------------------------------------------------------------- #
# phone notification when a download finishes (web push)
# --------------------------------------------------------------------------- #
VAPID_SUB = os.environ.get("VAPID_SUB", "https://saeed-net.onrender.com").strip()


def vapid_keys():
    """The push keys for this site. Made once, then kept in the settings table."""
    pub = store.get_setting("vapid_public", "")
    priv = store.get_setting("vapid_private", "")
    if pub and priv and not priv.startswith("-----"):
        return priv, pub
    try:
        from cryptography.hazmat.primitives import serialization
        from cryptography.hazmat.primitives.asymmetric import ec
        key = ec.generate_private_key(ec.SECP256R1())
        # what the push libraries expect: the raw private key and public point,
        # both as base64url without padding
        scalar = key.private_numbers().private_value.to_bytes(32, "big")
        priv = base64.urlsafe_b64encode(scalar).rstrip(b"=").decode()
        raw = key.public_key().public_bytes(serialization.Encoding.X962,
                                            serialization.PublicFormat.UncompressedPoint)
        pub = base64.urlsafe_b64encode(raw).rstrip(b"=").decode()
        store.set_setting("vapid_private", priv)
        store.set_setting("vapid_public", pub)
        return priv, pub
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("vapid keys failed: %s", exc)
        return "", ""


def push_to_user(uid, title, body, url="/", tag="sn-notify"):
    """Send one notification to every browser this account turned notifications on for."""
    if not uid:
        return 0
    try:
        subs = store.push_for(uid)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("push subs failed: %s", exc)
        return 0
    if not subs:
        return 0
    priv, _pub = vapid_keys()
    if not priv:
        return 0
    try:
        from pywebpush import webpush
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("pywebpush missing: %s", exc)
        return 0
    payload = json.dumps({"title": title, "body": body, "url": url, "job_id": tag},
                         ensure_ascii=False)
    sent = 0
    for sub in subs:
        try:
            webpush(subscription_info={"endpoint": sub["endpoint"],
                                       "keys": {"p256dh": sub["p256dh"],
                                                "auth": sub["auth"]}},
                    data=payload, vapid_private_key=priv,
                    vapid_claims={"sub": VAPID_SUB}, timeout=15)
            sent += 1
        except Exception as exc:  # noqa: BLE001
            txt = str(exc)
            if any(k in txt for k in ("410", "404", "Gone", "Unauthorized")):
                try:
                    store.push_drop(sub["endpoint"])
                except Exception:  # noqa: BLE001
                    pass
            app.logger.warning("push failed: %s", txt[:160])
    return sent


def notify_done(job):
    """Tell the phone of whoever started this download that the file is ready."""
    uid = job.get("user_id")
    if not uid:
        return
    push_to_user(uid, "التحميل خلص ✓",
                 job.get("filename") or job.get("title") or "الملف جاهز",
                 "/?job=" + job["id"], "job-" + job["id"])


# --------------------------------------------------------------------------- #
# telling the owner the moment someone asks for a withdrawal
# --------------------------------------------------------------------------- #
OWNER_ALERT_EMAIL = os.environ.get("OWNER_ALERT_EMAIL", "egyttelcome@gmail.com").strip()


def owner_ids():
    try:
        rows = store.run("SELECT id FROM users WHERE COALESCE(is_admin, 0) = 1", fetch="all") or []
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("owner list failed: %s", exc)
        return []
    return [int(r["id"]) for r in rows]


ALERTS = {
    "withdrawal": ("طلب سحب جديد", "فيه طلب سحب مستني موافقتك في اللوحة.", "/admin/withdrawals"),
    "pro": ("طلب Pro جديد", "فيه طلب اشتراك Pro مستني تفعيلك في اللوحة.", "/admin/pro"),
    "reset": ("طلب استعادة باسورد", "فيه طلب استعادة باسورد مستني ردك في اللوحة.", "/admin/resets"),
    "report": ("إبلاغ عن فيديو", "فيه إبلاغ عن فيديو مرفوع مستني مراجعتك.", "/admin/posts"),
}


def alert_owner(kind, anchor="", tag_id=""):
    """Tell the owner that something needs his approval: one push per device, one bell row.

    The payload stays neutral on purpose: no names, no wallet numbers, no amounts.
    The tap opens the admin page where the details live behind his login.
    """
    title, body, path = ALERTS.get(kind, ("حاجة محتاجة موافقتك", "افتح اللوحة وشوف.", "/admin"))
    url = request.host_url.rstrip("/") + path + (anchor or "")
    pushed = 0
    for uid in owner_ids():
        try:
            pushed += push_to_user(uid, title, body, url, "%s-%s" % (kind, tag_id))
        except Exception as exc:  # noqa: BLE001
            app.logger.warning("%s push failed: %s", kind, exc)
        try:
            store.notice_send(title, body, "owner", uid)
        except Exception as exc:  # noqa: BLE001
            app.logger.warning("%s bell failed: %s", kind, exc)
    app.logger.info("owner alert %s #%s: %d owner(s), %d push device(s)",
                    kind, tag_id, len(owner_ids()), pushed)
    return pushed


def alert_new_withdrawal(wd, username):
    """Withdrawal requests go through the same neutral owner alert as the rest."""
    return alert_owner("withdrawal", "#w%s" % wd.get("id", ""), wd.get("id", ""))


# --------------------------------------------------------------------------- #
# monthly invite leaderboard
# --------------------------------------------------------------------------- #
LB_BONUS = [100, 80, 60, 50, 40, 30, 25, 20, 15, 10]
CAIRO_TZ = datetime.timezone(datetime.timedelta(hours=2))


def month_key(day=None):
    d = day or datetime.datetime.now(CAIRO_TZ)
    return d.strftime("%Y-%m")


def prev_month_key(day=None):
    d = day or datetime.datetime.now(CAIRO_TZ)
    back = d.replace(day=1) - datetime.timedelta(days=1)
    return back.strftime("%Y-%m")


def leaderboard_award():
    """Once a new month starts, pay the top ten inviters of the month that ended."""
    cur = month_key()
    last = store.get_setting("lb_last_award", "")
    if not last:
        store.set_setting("lb_last_award", cur)
        return None
    if last >= cur:
        return None
    month = prev_month_key()
    board = store.leaderboard(month)
    winners = []
    for i, row in enumerate(board):
        pts = LB_BONUS[i] if i < len(LB_BONUS) else 0
        if pts:
            try:
                store.add_points(row["user_id"], pts,
                                 "مكافأة متصدري %s — المركز %d" % (month, i + 1),
                                 "leaderboard")
            except Exception as exc:  # noqa: BLE001
                app.logger.warning("leaderboard pay failed: %s", exc)
        winners.append({"rank": i + 1, "user_id": row["user_id"],
                        "name": row["name"], "invites": row["invites"],
                        "bonus": pts})
    try:
        store.set_setting("lb_winners_" + month, json.dumps(winners, ensure_ascii=False))
    except Exception:  # noqa: BLE001
        pass
    store.set_setting("lb_last_award", cur)
    return winners


def leaderboard_loop():
    while True:
        try:
            leaderboard_award()
        except Exception as exc:  # noqa: BLE001
            app.logger.warning("leaderboard loop: %s", exc)
        time.sleep(1800)


# --------------------------------------------------------------------------- #
# routes
# --------------------------------------------------------------------------- #
@app.get("/")
def index():
    user = current_user()
    token = csrf_token()
    gid = guest_id() or secrets.token_urlsafe(18)
    left = store.guest_left(gid) if not user else 0
    html = render_template("index.html", app_name=APP_NAME,
                           username=(user or {}).get("username", ""),
                           guest=not user, guest_left=left, csrf=token,
                           SUPPORT_EMAIL=SUPPORT_EMAIL)
    resp = make_response(html)
    resp.set_cookie(CSRF_COOKIE, token, max_age=60 * 60 * 6,
                    httponly=True, secure=True, samesite="Lax", path="/")
    if not user:
        set_guest_cookie(resp, gid)
    return resp


# --------------------------------------------------------------------------- #
# share target (Android share sheet)
# --------------------------------------------------------------------------- #
LINK_RE = re.compile(r"https?://[^\s<>\"']+", re.IGNORECASE)


def first_link(*values):
    """First http(s) link inside anything the share sheet hands us."""
    for value in values:
        if not value:
            continue
        match = LINK_RE.search(str(value))
        if match:
            return match.group(0).rstrip(".,;:!?)]}\u00bb\u060c\u061f")
    return ""


@app.get("/share")
def share_target():
    link = first_link(request.args.get("url"), request.args.get("text"),
                      request.args.get("title"))
    if not current_user():
        back = "/share?" + urlencode({"url": request.args.get("url", ""),
                                      "text": request.args.get("text", ""),
                                      "title": request.args.get("title", "")})
        return redirect("/login?next=" + quote(back, safe=""))
    if link:
        return redirect("/?u=" + quote(link, safe=""))
    return redirect("/?shareerr=1")


# --------------------------------------------------------------------------- #
# accounts
# --------------------------------------------------------------------------- #
def current_user():
    ensure_db()
    token = request.cookies.get(SESSION_COOKIE)
    user = store.user_for_token(token) if token else None
    if user:
        full = store.user_by_id(user["id"]) or {}
        user = {"id": user["id"], "username": user["username"],
                "is_admin": int(full.get("is_admin") or 0),
                "disabled": int(full.get("disabled") or 0),
                "points": int(full.get("points") or 0),
                "invite_code": full.get("invite_code") or "",
                "active_theme": full.get("active_theme") or "",
                "plan": full.get("plan") or "",
                "plan_until": full.get("plan_until") or "",
                "badge": int(full.get("badge") or 0)}
        if user["disabled"]:
            try:
                store.delete_session(token)
            except Exception:  # noqa: BLE001
                pass
            user = None
    g.user = user
    g.session_token = token if user else None
    return user


def admin_required(fn):
    @wraps(fn)
    def wrapper(*args, **kwargs):
        user = current_user()
        if not user:
            return redirect("/login")
        if not user.get("is_admin"):
            return "الصفحة دي للمالك بس.", 403
        return fn(*args, **kwargs)
    return wrapper


def csrf_token():
    token = request.cookies.get(CSRF_COOKIE)
    if not token:
        token = secrets.token_urlsafe(24)
    return token


def csrf_page(html, token, status=200):
    resp = make_response(html, status)
    resp.set_cookie(CSRF_COOKIE, token, max_age=60 * 60 * 6,
                    httponly=True, secure=True, samesite="Lax", path="/")
    return resp


def csrf_ok():
    sent = (request.form.get("csrf") or "").strip()
    cookie = (request.cookies.get(CSRF_COOKIE) or "").strip()
    return bool(sent and cookie and hmac.compare_digest(sent, cookie))


def set_session_cookie(resp, token):
    resp.set_cookie(SESSION_COOKIE, token, max_age=60 * 60 * 24 * 30,
                    httponly=True, secure=True, samesite="Lax", path="/")
    return resp


USERNAME_RE = re.compile(r"^[A-Za-z0-9_\u0600-\u06FF]{3,20}$")


def valid_username(name):
    return bool(USERNAME_RE.match((name or "").strip()))


def safe_next(value):
    value = (value or "").strip()
    if value.startswith("/") and not value.startswith("//") and "\\" not in value:
        return value
    return ""


def auth_page(mode, error="", username="", status=200, next_url="", ref="", notice=""):
    token = csrf_token()
    inviter = None
    ref = (ref or "").strip().upper()
    if ref and mode == "signup":
        try:
            inviter = store.user_by_invite_code(ref)
        except Exception:  # noqa: BLE001
            inviter = None
        if not inviter:
            ref = ""
    html = render_template("auth.html", app_name=APP_NAME, mode=mode,
                           error=error, username=username, csrf=token,
                           next=next_url or "", ref=ref, inviter=inviter, notice=notice,
                           invite_points=store.invite_points(), wa=wa_ready())
    resp = make_response(html, status)
    resp.set_cookie(CSRF_COOKIE, token, max_age=60 * 60 * 6,
                    httponly=True, secure=True, samesite="Lax", path="/")
    return resp


@app.get("/login")
def login_page():
    nxt = safe_next(request.args.get("next"))
    if current_user():
        return redirect(nxt or "/")
    notice = ""
    if (request.args.get("reset") or "") == "1":
        notice = "الباسورد اتغيّر. ادخل بالباسورد الجديد."
    return auth_page("login", next_url=nxt, notice=notice)


@app.post("/login")
def login_post():
    if not csrf_ok():
        return auth_page("login", "الصفحة قديمة، جرّب تاني.", status=400)
    username = (request.form.get("username") or "").strip()
    password = request.form.get("password") or ""
    user = store.find_user(username) if ensure_db() else None
    if not user or not store.check_password(password, user["pw"]):
        return auth_page("login", "الاسم أو الباسورد غلط.", username, status=401)
    if int(user.get("disabled") or 0):
        return auth_page("login", "الحساب ده متوقف. كلّم صاحب الموقع.", username, status=403)
    token = store.create_session(user["id"])
    dest = safe_next(request.form.get("next")) or "/"
    return set_session_cookie(make_response(redirect(dest)), token)


def client_ip():
    """The visitor's IP as the proxy reports it, for signup review only."""
    fwd = (request.headers.get("X-Forwarded-For") or "").split(",")[0].strip()
    return fwd or (request.remote_addr or "")


@app.get("/signup")
def signup_page():
    if current_user():
        return redirect("/")
    ref = (request.args.get("ref") or request.args.get("code") or "").strip().upper()
    return auth_page("signup", ref=ref)


@app.post("/signup")
def signup_post():
    ref = (request.form.get("ref") or "").strip().upper()
    if not csrf_ok():
        return auth_page("signup", "الصفحة قديمة، جرّب تاني.", status=400, ref=ref)
    username = (request.form.get("username") or "").strip()
    password = request.form.get("password") or ""
    password2 = request.form.get("password2") or ""
    if not valid_username(username):
        return auth_page("signup", "الاسم لازم من 3 لـ 20 حرف، حروف أو أرقام أو _ بس.", username, status=400)
    if len(password) < 8:
        return auth_page("signup", "الباسورد قصير، لازم 8 حروف أو أرقام على الأقل.", username, status=400)
    if password != password2:
        return auth_page("signup", "كلمتين الباسورد مش زي بعض.", username, status=400)
    if not ensure_db():
        return auth_page("signup", "الموقع مش قادر يوصل لقاعدة البيانات دلوقتي. جرّب بعد شوية.", username, status=503)
    if store.get_setting("signups", "on") != "on":
        return auth_page("signup", "التسجيل متوقف دلوقتي. جرّب بعدين.", username, status=403)
    try:
        ip = client_ip()
        user = store.create_user(username, password, ip)
    except store.NameTaken:
        return auth_page("signup", "الاسم ده مستخدم بالفعل، جرّب اسم تاني.", username, status=409, ref=ref)
    try:
        store.ensure_invite_code(user["id"])
        inviter = store.user_by_invite_code(ref) if ref else None
        # more than two accounts from one IP: the signup still works, but it waits
        # for the owner to look at it before the inviter gets the points
        flagged = store.signups_from_ip(ip, exclude_user_id=user["id"]) >= 2
        if inviter:
            store.attribute_invite(user["id"], inviter["id"], pay=not flagged)
            try:
                pts = store.invite_points()
                if flagged:
                    push_to_user(inviter["id"], "حد سجل بكودك",
                                 "%s سجل بكودك، والنقاط بتستنى مراجعة المالك." % username,
                                 "/account", "invite-%s" % user["id"])
                else:
                    push_to_user(inviter["id"], "حد سجل بكودك — +%d نقطة" % pts,
                                 "%s سجل بكودك وخدت %d نقطة. شوف ترتيبك في المتصدرين." % (username, pts),
                                 "/leaderboard", "invite-%s" % user["id"])
            except Exception as exc:  # noqa: BLE001 - a failed push must not block signup
                app.logger.warning("invite push failed: %s", exc)
        if flagged:
            store.set_flag(user["id"], 1, "أكتر من حسابين من نفس الـIP")
    except Exception as exc:  # noqa: BLE001 - a failed invite must not block signup
        app.logger.warning("invite attribution failed: %s", exc)
    token = store.create_session(user["id"])
    return set_session_cookie(make_response(redirect("/")), token)


@app.post("/logout")
def logout():
    if not csrf_ok():
        return redirect("/")
    token = request.cookies.get(SESSION_COOKIE)
    if token:
        try:
            store.delete_session(token)
        except Exception:  # noqa: BLE001
            pass
    resp = make_response(redirect("/login"))
    resp.delete_cookie(SESSION_COOKIE, path="/")
    return resp


@app.get("/account")
def account():
    user = current_user()
    if not user:
        return redirect("/login")
    rows = []
    try:
        rows = store.history_for(user["id"])
    except Exception:  # noqa: BLE001
        rows = []
    for row in rows:
        size = int(row.get("size") or 0)
        row["size_h"] = human_size(size) if size else "—"
        stamp = str(row.get("created_at") or "")
        row["when"] = stamp[:10]
    invite = {"code": "", "points": 0, "invited": 0, "active_theme": ""}
    try:
        invite = store.invite_summary(user["id"])
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("invite summary failed: %s", exc)
    invite["link"] = "%s/signup?ref=%s" % (request.host_url.rstrip("/"), invite["code"])
    invite["per"] = store.invite_points()
    invite["look"] = theme_for(user)["name"]
    try:
        invite["ledger"] = store.ledger_for(user["id"], 20)
    except Exception:  # noqa: BLE001
        invite["ledger"] = []
    for row in invite["ledger"]:
        row["delta"] = int(row.get("delta") or 0)
        row["when"] = str(row.get("created_at") or "")[:16].replace("T", " ")
    try:
        pending = store.pending_withdrawal(user["id"])
    except Exception:  # noqa: BLE001
        pending = None
    invite["pending"] = pending
    invite["pending_egp"] = ("%g" % float(pending.get("egp") or 0)) if pending else ""
    invite["egp"] = "%g" % store.points_to_egp(invite["points"])
    token = csrf_token()
    profile = {}
    try:
        profile = store.user_by_id(user["id"]) or {}
    except Exception:  # noqa: BLE001
        profile = {}
    hmsg = (request.args.get("handle") or "").strip()
    pmsg = (request.args.get("photo") or "").strip()
    handle_text = {
        "ok": "تمام، اليوزرنيم بقى بتاعك.",
        "once": "اليوزرنيم بيتحدد مرة واحدة بس، ومش بيتغير.",
        "taken": "اليوزرنيم ده محجوز لحساب تاني، جرّب غيره.",
        "name_taken": "اليوزرنيم ده اسم حساب موجود بالفعل، جرّب غيره.",
        "reserved": "اليوزرنيم ده محجوز للموقع، جرّب غيره.",
        "bad": "اليوزرنيم لازم حروف إنجليزي صغيرة أو أرقام أو _ من 3 لـ 20 حرف.",
        "csrf": "الصفحة قدّمت، جرّب تاني.",
    }.get(hmsg, "")
    photo_text = {
        "saved": "الصورة اتحدثت.",
        "removed": "الصورة اتشالت.",
        "big": "الصورة كبيرة، خليها تحت 2 ميجا.",
        "type": "الملف لازم يكون صورة PNG أو JPG أو WEBP.",
        "empty": "اختار صورة الأول.",
        "error": "حصلت مشكلة، جرّب تاني.",
    }.get(pmsg, "")
    html = render_template("account.html", app_name=APP_NAME, username=user["username"],
                           history=rows, csrf=token, invite=invite, profile=profile,
                           msg_handle=hmsg, msg_handle_text=handle_text,
                           msg_photo=pmsg, msg_photo_text=photo_text)
    resp = make_response(html)
    resp.set_cookie(CSRF_COOKIE, token, max_age=60 * 60 * 6,
                    httponly=True, secure=True, samesite="Lax", path="/")
    return resp


# --------------------------------------------------------------------------- #
# looks shop: unlock with invite points, then apply
# --------------------------------------------------------------------------- #
@app.get("/theme.css")
def theme_css():
    t = theme_for(current_user())
    body = (":root{--accent:%s;--accent-d:%s;--bg:%s;--card:%s;--card2:%s;--line:%s}"
            % (t["accent"], t["accent_d"], t["bg"], t["card"], t["card2"], t["line"]))
    resp = make_response(body, 200)
    resp.headers["Content-Type"] = "text/css; charset=utf-8"
    resp.headers["Cache-Control"] = "no-store"
    return resp


@app.get("/logo.svg")
def logo_svg():
    return _logo_response(theme_for(current_user()))


@app.get("/logo/<tid>.svg")
def logo_svg_for(tid):
    return _logo_response(THEME_BY_ID.get(tid) or theme_for(current_user()))


def _logo_response(t):
    glyph = GLYPH_PATHS.get(t["glyph"], GLYPH_PATHS["arrow"])
    svg = ('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 156 156" width="156" '
           'height="156"><rect width="156" height="156" rx="34" fill="%s"/>%s</svg>'
           % (t["accent"], glyph))
    resp = make_response(svg, 200)
    resp.headers["Content-Type"] = "image/svg+xml; charset=utf-8"
    resp.headers["Cache-Control"] = "no-store"
    return resp


@app.get("/store")
def store_page():
    user = current_user()
    if not user:
        return redirect("/login")
    owned = set()
    try:
        store.ensure_invite_code(user["id"])
        owned = store.owned_themes(user["id"])
        user = current_user()
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("store data failed: %s", exc)
    active = (user.get("active_theme") or "").strip() or DEFAULT_THEME["id"]
    looks = []
    for t in THEMES:
        looks.append({"id": t["id"], "name": t["name"], "price": t["price"],
                      "accent": t["accent"], "glyph": t["glyph"],
                      "free": t["price"] == 0,
                      "owned": t["price"] == 0 or t["id"] in owned,
                      "active": t["id"] == active})
    msg = (request.args.get("msg") or "").strip()
    has_badge = False
    try:
        has_badge = store.has_badge(user["id"])
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("badge state failed: %s", exc)
    token = csrf_token()
    return csrf_page(render_template("store.html", app_name=APP_NAME, looks=looks,
                                     has_badge=has_badge, badge_price=BADGE_PRICE,
                                     owner=is_admin_user(user),
                                     points=int(user.get("points") or 0),
                                     invite_code=user.get("invite_code") or "",
                                     per=store.invite_points(), msg=msg, csrf=token), token)


@app.post("/store/buy")
def store_buy():
    user = current_user()
    if not user:
        return redirect("/login")
    if not csrf_ok():
        return redirect("/store?msg=csrf")
    tid = (request.form.get("theme_id") or "").strip()
    t = THEME_BY_ID.get(tid)
    if not t or t["price"] <= 0:
        return redirect("/store?msg=unknown")
    full = store.user_by_id(user["id"]) or {}
    if store.plan_active(full):
        # Pro opens every look for free while the month is running
        try:
            store.run("INSERT INTO unlocks (user_id, theme_id, created_at) VALUES (%s, %s, %s)",
                      (user["id"], tid, store.now()))
        except Exception:  # noqa: BLE001
            pass
        store.set_active_theme(user["id"], tid)
        return redirect("/store?msg=bought")
    try:
        ok, why, _left = store.unlock_theme(user["id"], tid, t["price"],
                                            free=is_admin_user(full))
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("unlock failed: %s", exc)
        return redirect("/store?msg=error")
    if not ok:
        return redirect("/store?msg=" + ("poor" if why == "poor" else why))
    try:
        store.set_active_theme(user["id"], tid)
    except Exception:  # noqa: BLE001
        pass
    return redirect("/store?msg=bought")


@app.post("/store/badge")
def store_badge_buy():
    user = current_user()
    if not user:
        return redirect("/login")
    if not csrf_ok():
        return redirect("/store?msg=csrf")
    try:
        ok, why, _left = store.buy_badge(user["id"], BADGE_PRICE, free=is_admin_user(user))
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("badge buy failed: %s", exc)
        return redirect("/store?msg=error")
    if not ok:
        return redirect("/store?msg=" + ("poor" if why == "poor" else why))
    return redirect("/store?msg=badge_bought")


@app.post("/store/apply")
def store_apply():
    user = current_user()
    if not user:
        return redirect("/login")
    if not csrf_ok():
        return redirect("/store?msg=csrf")
    tid = (request.form.get("theme_id") or "").strip()
    t = THEME_BY_ID.get(tid)
    if not t:
        return redirect("/store?msg=unknown")
    try:
        owned = store.owned_themes(user["id"])
        if t["price"] > 0 and tid not in owned:
            return redirect("/store?msg=locked")
        store.set_active_theme(user["id"], tid)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("apply theme failed: %s", exc)
        return redirect("/store?msg=error")
    return redirect("/store?msg=applied")


# --------------------------------------------------------------------------- #
# cash withdrawals: points turn into money the owner pays by hand
# --------------------------------------------------------------------------- #
WITHDRAW_METHODS = [
    ("vodafone", "فودافون كاش"),
    ("instapay", "إنستاباي"),
    ("orange", "أورنج كاش"),
    ("we", "وي كاش"),
    ("etisalat", "اتصالات كاش"),
]
WITHDRAW_METHOD_NAMES = dict(WITHDRAW_METHODS)
WALLET_RE = re.compile(r"^[0-9A-Za-z@._+-]{6,40}$")


def withdraw_state(user):
    try:
        pending = store.pending_withdrawal(user["id"])
        history = store.withdrawals_for(user["id"])
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("withdraw data failed: %s", exc)
        pending, history = None, []
    for row in history:
        row["method_name"] = WITHDRAW_METHOD_NAMES.get(row.get("method"), row.get("method"))
        row["when"] = str(row.get("created_at") or "")[:16].replace("T", " ")
        row["egp_h"] = ("%g" % float(row.get("egp") or 0))
    points = int(user.get("points") or 0)
    return {
        "points": points,
        "egp": ("%g" % store.points_to_egp(points)),
        "per": store.points_per_10egp(),
        "min": store.min_withdraw_points(),
        "min_egp": ("%g" % store.points_to_egp(store.min_withdraw_points())),
        "pending": pending,
        "history": history,
        "pending_egp": ("%g" % float(pending.get("egp") or 0)) if pending else "",
        "pending_method": (WITHDRAW_METHOD_NAMES.get(pending.get("method"), "") if pending else ""),
    }


@app.get("/withdraw")
def withdraw_page():
    user = current_user()
    if not user:
        return redirect("/login")
    state = withdraw_state(user)
    msg = (request.args.get("msg") or "").strip()
    token = csrf_token()
    return csrf_page(render_template("withdraw.html", app_name=APP_NAME, st=state,
                                     methods=WITHDRAW_METHODS, msg=msg, csrf=token,
                                     username=user["username"]), token)


@app.post("/withdraw")
def withdraw_post():
    user = current_user()
    if not user:
        return redirect("/login")
    if not csrf_ok():
        return redirect("/withdraw?msg=csrf")
    method = (request.form.get("method") or "").strip()
    wallet = (request.form.get("wallet") or "").strip().replace(" ", "")
    raw_points = (request.form.get("points") or "").strip()
    if method not in WITHDRAW_METHOD_NAMES:
        return redirect("/withdraw?msg=method")
    if not WALLET_RE.match(wallet):
        return redirect("/withdraw?msg=wallet")
    try:
        points = int(raw_points)
    except ValueError:
        return redirect("/withdraw?msg=amount")
    try:
        ok, why, _left = store.request_withdrawal(user["id"], points, method, wallet)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("withdraw request failed: %s", exc)
        return redirect("/withdraw?msg=error")
    if not ok:
        return redirect("/withdraw?msg=" + why)
    try:
        wd = store.pending_withdrawal(user["id"]) or {}
        if wd:
            wd["egp_h"] = store.points_to_egp(wd.get("points") or 0)
            alert_new_withdrawal(wd, user.get("username") or ("#%s" % user["id"]))
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("withdraw alert failed: %s", exc)
    return redirect("/withdraw?msg=sent")


@app.post("/admin/points")
@admin_required
def admin_points():
    if not csrf_ok():
        return redirect("/admin")
    try:
        uid = int(request.form.get("user_id") or 0)
        delta = int(request.form.get("delta") or 0)
    except ValueError:
        return redirect("/admin")
    reason = (request.form.get("reason") or "").strip() or "تعديل من المالك"
    target = store.user_by_id(uid)
    if not target or not delta:
        return redirect("/admin")
    try:
        store.add_points(uid, delta, reason, "owner")
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("points adjust failed: %s", exc)
    return redirect("/admin/account/%d" % uid)


@app.get("/admin/account/<int:uid>")
@admin_required
def admin_account(uid):
    target = store.user_by_id(uid)
    if not target:
        return redirect("/admin")
    rows = []
    try:
        rows = store.ledger_for(uid, 60)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("ledger failed: %s", exc)
    for r in rows:
        r["when"] = str(r.get("created_at") or "")[:16].replace("T", " ")
        r["delta"] = int(r.get("delta") or 0)
    t = csrf_token()
    return csrf_page(render_template("admin_account.html", app_name=APP_NAME, u=target,
                                     rows=rows, csrf=t, me=g.user, badge_price=BADGE_PRICE,
                                     egp=("%g" % store.points_to_egp(int(target.get("points") or 0)))), t)


@app.post("/admin/badge")
@admin_required
def admin_badge_action():
    if not csrf_ok():
        return redirect("/admin")
    try:
        uid = int(request.form.get("user_id") or 0)
    except ValueError:
        return redirect("/admin")
    target = store.user_by_id(uid)
    if not target:
        return redirect("/admin")
    action = (request.form.get("action") or "").strip()
    kind = (request.form.get("kind") or "").strip().lower()
    try:
        if kind in ("blue", "grey"):
            store.set_check(uid, kind if action == "grant" else "")
        else:
            store.set_badge(uid, 1 if action == "grant" else 0)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("badge set failed: %s", exc)
    back = (request.form.get("back") or "").strip()
    if back == "account":
        return redirect("/admin/account/%d" % uid)
    return redirect("/admin")


@app.get("/admin/resets")
@admin_required
def admin_resets():
    rows = []
    try:
        rows = store.reset_requests()
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("resets list failed: %s", exc)
    base = (request.host_url or "https://saeed-net.onrender.com/").rstrip("/")
    for r in rows:
        r["when"] = str(r.get("created_at") or "")[:16].replace("T", " ")
        r["expires"] = str(r.get("token_expires_at") or "")[:16].replace("T", " ")
        r["used"] = str(r.get("used_at") or "")[:16].replace("T", " ")
        r["link"] = (base + "/reset/" + r["token"]) if r.get("token") else ""
        r["live"] = store.reset_is_live(r)
    t = csrf_token()
    return csrf_page(render_template("admin_resets.html", app_name=APP_NAME, rows=rows,
                                     csrf=t, me=g.user, minutes=RESET_MINUTES), t)


@app.post("/admin/reset-link")
@admin_required
def admin_reset_link():
    if not csrf_ok():
        return redirect("/admin/resets")
    try:
        rid = int(request.form.get("request_id") or 0)
    except ValueError:
        return redirect("/admin/resets")
    try:
        store.make_reset_token(rid, RESET_MINUTES)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("reset link failed: %s", exc)
    return redirect("/admin/resets")


@app.get("/admin/review")
@admin_required
def admin_review():
    rows = []
    try:
        rows = store.flagged_users()
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("review queue failed: %s", exc)
    for r in rows:
        r["when"] = str(r.get("created_at") or "")[:16].replace("T", " ")
    t = csrf_token()
    return csrf_page(render_template("admin_review.html", app_name=APP_NAME, rows=rows,
                                     csrf=t, me=g.user,
                                     per=store.invite_points()), t)


@app.post("/admin/review")
@admin_required
def admin_review_action():
    if not csrf_ok():
        return redirect("/admin/review")
    try:
        uid = int(request.form.get("user_id") or 0)
    except ValueError:
        return redirect("/admin/review")
    action = (request.form.get("action") or "").strip()
    target = store.user_by_id(uid)
    if not target:
        return redirect("/admin/review")
    try:
        if action == "release":
            store.set_flag(uid, 0, "اتقبل من المالك")
            store.pay_pending_invite(uid)
        elif action == "reject":
            store.set_flag(uid, 2, "مرفوض من المالك")
            store.set_disabled(uid, 1)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("review decision failed: %s", exc)
    return redirect("/admin/review")


@app.get("/admin/withdrawals")
@admin_required
def admin_withdrawals():
    status = (request.args.get("status") or "pending").strip()
    if status not in ("pending", "paid", "rejected", "all"):
        status = "pending"
    q = (request.args.get("q") or "").strip()
    rows = []
    counts = {"pending": 0, "paid": 0, "rejected": 0, "pending_egp": 0.0, "paid_egp": 0.0}
    try:
        rows = store.list_withdrawals(status, 500, q)
        counts = store.withdrawal_counts()
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("withdraw queue failed: %s", exc)
    for r in rows:
        r["method_name"] = WITHDRAW_METHOD_NAMES.get(r.get("method"), r.get("method"))
        r["when"] = str(r.get("created_at") or "")[:16].replace("T", " ")
        r["paid_when"] = str(r.get("decided_at") or "")[:16].replace("T", " ")
        r["egp_h"] = ("%g" % float(r.get("egp") or 0))
    pending = [r for r in rows if r.get("status") == "pending"]
    t = csrf_token()
    return csrf_page(render_template("admin_withdrawals.html", app_name=APP_NAME, rows=rows,
                                     pending=pending, status=status, q=q, counts=counts,
                                     csrf=t, me=g.user,
                                     min_points=store.min_withdraw_points(),
                                     per=store.points_per_10egp()), t)


@app.get("/admin/withdrawals.csv")
@admin_required
def admin_withdrawals_csv():
    status = (request.args.get("status") or "all").strip()
    if status not in ("pending", "paid", "rejected", "all"):
        status = "all"
    q = (request.args.get("q") or "").strip()
    rows = []
    try:
        rows = store.list_withdrawals(status, 5000, q)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("withdraw csv failed: %s", exc)
    import csv as _csv
    import io as _io
    buf = _io.StringIO()
    w = _csv.writer(buf)
    w.writerow(["id", "الحساب", "النقاط", "المبلغ بالجنيه", "الطريقة", "رقم المحفظة",
                "الحالة", "تاريخ الطلب", "تاريخ القرار", "مرجع التحويل", "ملاحظة"])
    for r in rows:
        w.writerow([r.get("id"), r.get("username") or ("#%s" % r.get("user_id")),
                    r.get("points"), ("%g" % float(r.get("egp") or 0)),
                    WITHDRAW_METHOD_NAMES.get(r.get("method"), r.get("method")),
                    r.get("wallet"), r.get("status"),
                    str(r.get("created_at") or "")[:16].replace("T", " "),
                    str(r.get("decided_at") or "")[:16].replace("T", " "),
                    r.get("ref") or "", r.get("note") or ""])
    body = "\ufeff" + buf.getvalue()
    resp = make_response(body)
    resp.headers["Content-Type"] = "text/csv; charset=utf-8"
    resp.headers["Content-Disposition"] = 'attachment; filename="withdrawals.csv"'
    return resp


@app.post("/admin/withdrawal")
@admin_required
def admin_withdrawal_action():
    if not csrf_ok():
        return redirect("/admin/withdrawals")
    try:
        wid = int(request.form.get("withdrawal_id") or 0)
    except ValueError:
        return redirect("/admin/withdrawals")
    action = (request.form.get("action") or "").strip()
    note = (request.form.get("note") or "").strip()
    ref = (request.form.get("ref") or "").strip()
    if action not in ("pay", "reject"):
        return redirect("/admin/withdrawals")
    try:
        store.decide_withdrawal(wid, action, note, ref)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("withdraw decision failed: %s", exc)
    return redirect("/admin/withdrawals?status=" + ("paid" if action == "pay" else "rejected"))


# --------------------------------------------------------------------------- #
# android package + store pages
# --------------------------------------------------------------------------- #
WIN_VERSION = os.environ.get("WIN_VERSION", "1.0.0").strip()
WIN_SIZE = os.environ.get("WIN_SIZE", "51.4 MB").strip()
WIN_REPO = "saeednet-eg/saeed-net"
WIN_RELEASE = "https://github.com/%s/releases/tag/v%s" % (WIN_REPO, WIN_VERSION)
WIN_URL = os.environ.get("WIN_URL",
                         "https://github.com/%s/releases/latest/download/Nzilha.exe" % WIN_REPO)

APK_NAME = "nzilha-1.0.0.apk"

# Every APK link points at the GitHub Pages mirror: it never sleeps and it does
# not spend the site host's bandwidth (each APK is ~20 MB). The /download/...
# routes stay as they are, so old links keep working.
APK_MIRROR_BASE = ((os.environ.get("APK_MIRROR_BASE")
                    or "https://saeednet-eg.github.io/saeed-net/download/").strip()).rstrip("/") + "/"


def mirror_apk(name):
    """The permanent download link for an APK that ships in static/app."""
    return APK_MIRROR_BASE + str(name)


def apk_shipped(name):
    """True when static/app holds this file, so the mirror publishes it."""
    try:
        return (Path(app.static_folder) / "app" / str(name)).is_file()
    except Exception:  # noqa: BLE001 - a bad name is just "not shipped"
        return False
APK_VERSION = "1.0.0"
APK_CODE = "1"
APK_PACKAGE = "com.nzilha.app"
APK_SHA256 = "28:59:5C:E6:EC:F7:04:AE:B4:C2:85:94:DB:D6:F5:DC:EC:BC:1E:56:EC:E3:00:A4:8A:5E:96:C8:E1:2A:B3:AB"
APK_BYTES = 1148690
APK_SHA_FILE = "21a438a025cb983ec0dce3d35ccdf11ae761ac08061ef6f2faf0ffb956c5c431"


@app.get("/.well-known/assetlinks.json")
def assetlinks():
    body = [{
        "relation": ["delegate_permission/common.handle_all_urls"],
        "target": {
            "namespace": "android_app",
            "package_name": APK_PACKAGE,
            "sha256_cert_fingerprints": [APK_SHA256],
        },
    }]
    resp = jsonify(body)
    resp.headers["Content-Type"] = "application/json"
    return resp


@app.get("/app")
def apk_page():
    return render_template("download.html", app_name=APP_NAME, version=APK_VERSION,
                           code=APK_CODE, package=APK_PACKAGE, fingerprint=APK_SHA256,
                           size="1.1 MB", bytes_=APK_BYTES, sha=APK_SHA_FILE,
                           apk=APK_NAME, apk_url=mirror_apk(APK_NAME),
                           win_version=WIN_VERSION, win_size=WIN_SIZE,
                           win_url=WIN_URL, win_release=WIN_RELEASE)


APP_VERSION_DEFAULTS = {
    "app_version_code": APK_CODE,
    "app_version_name": APK_VERSION,
    "app_changelog": "تحسينات في السرعة وإصلاحات صغيرة.",
    # Never force an update by default: a forced update pushes people to a
    # download, and if that download is unreachable the app is stuck. The
    # owner can still switch it on from /admin/version.
    "app_forced": "0",
}


def app_version_info():
    """What the app should compare itself against. Settings win, defaults stand in."""
    out = {}
    for key, default in APP_VERSION_DEFAULTS.items():
        try:
            out[key] = store.get_setting(key, default) or default
        except Exception:  # noqa: BLE001
            out[key] = default
    try:
        code = int(str(out["app_version_code"]).strip() or APK_CODE)
    except ValueError:
        code = int(APK_CODE)
    return {
        "code": code,
        "name": str(out["app_version_name"]),
        "changelog": str(out["app_changelog"]),
        "forced": str(out["app_forced"]).strip() != "0",
        "apk_url": mirror_apk(APK_NAME),
    }


@app.get("/api/version")
def api_version():
    """Read-only, no login: the app's update check must never need an account."""
    info = app_version_info()
    resp = jsonify(info)
    resp.headers["Cache-Control"] = "no-store"
    return resp


@app.get("/admin/version")
@admin_required
def admin_version():
    info = app_version_info()
    native = native_version_info()
    t = csrf_token()
    return csrf_page(render_template("admin_version.html", app_name=APP_NAME, info=info,
                                     native=native, me=g.user, csrf=t), t)


@app.post("/admin/version")
@admin_required
def admin_version_save():
    if not csrf_ok():
        return redirect("/admin/version")
    if (request.form.get("app") or "").strip() == "native":
        pairs = (
            ("native_version_code", (request.form.get("code") or "").strip()),
            ("native_version_name", (request.form.get("name") or "").strip()),
            ("native_changelog", (request.form.get("changelog") or "").strip()[:300]),
            ("native_apk_sha256", (request.form.get("sha256") or "").strip().lower()),
            ("native_forced", "1" if request.form.get("forced") == "1" else "0"),
        )
        for key, value in pairs:
            if key == "native_forced" or value:
                try:
                    store.set_setting(key, value)
                except Exception as exc:  # noqa: BLE001
                    app.logger.warning("native version save failed: %s", exc)
        return redirect("/admin/version?app=native&saved=1")
    pairs = (
        ("app_version_code", (request.form.get("code") or "").strip()),
        ("app_version_name", (request.form.get("name") or "").strip()),
        ("app_changelog", (request.form.get("changelog") or "").strip()[:300]),
        ("app_forced", "1" if request.form.get("forced") == "1" else "0"),
    )
    for key, value in pairs:
        if not value:
            continue
        try:
            store.set_setting(key, value)
        except Exception as exc:  # noqa: BLE001
            app.logger.warning("version save failed: %s", exc)
    return redirect("/admin/version?saved=1")


@app.get("/download/" + APK_NAME)
def apk_download():
    return send_from_directory(str(Path(app.static_folder) / "app"), APK_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=APK_NAME)


PDFEXE_NAME = "NzilhaPDF-1.0.0.exe"
PDFZIP_NAME = "NzilhaPDF-1.0.0-win64.zip"


@app.get("/download/" + PDFEXE_NAME)
def pdfexe_download():
    return send_from_directory(str(Path(app.static_folder) / "app"), PDFEXE_NAME,
                               mimetype="application/octet-stream",
                               as_attachment=True, download_name=PDFEXE_NAME)


@app.get("/download/" + PDFZIP_NAME)
def pdfzip_download():
    return send_from_directory(str(Path(app.static_folder) / "app"), PDFZIP_NAME,
                               mimetype="application/zip",
                               as_attachment=True, download_name=PDFZIP_NAME)


SUPPORT_EMAIL = os.environ.get("SUPPORT_EMAIL", "egypttelcome@gmail.com").strip()
# Fill this in (digits only, country code, e.g. "201287083997") when WhatsApp support goes live.
SUPPORT_WHATSAPP = os.environ.get("SUPPORT_WHATSAPP", "201287083997").strip()


@app.get("/qr")
def qr_page():
    t = csrf_token()
    return csrf_page(render_template("qr.html", app_name=APP_NAME,
                                     site_url=request.host_url.rstrip("/"), csrf=t), t)


# --------------------------------------------------------------------------- #
# clips people upload: small files kept in the database, likes and comments
# --------------------------------------------------------------------------- #
POST_MAX_MB = int(os.environ.get("POST_MAX_MB", "5") or 5)
POST_TOTAL_MB = int(os.environ.get("POST_TOTAL_MB", "200") or 200)
POST_MIMES = ("video/mp4", "video/webm", "video/quicktime", "video/x-m4v")


def posts_gate():
    """(ok, message) for the upload path: size limits and the storage ceiling."""
    try:
        used = store.posts_total_bytes()
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("posts size failed: %s", exc)
        used = 0
    if used >= POST_TOTAL_MB * 1024 * 1024:
        return False, ("مساحة الفيديوهات على الموقع خلصت (%d ميجا). المالك لازم يفضّي مكان "
                       "قبل ما حد يرفع تاني." % POST_TOTAL_MB)
    return True, ""


@app.get("/posts")
def posts_page():
    user = current_user()
    rows = []
    try:
        rows = store.list_posts(30)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("posts list failed: %s", exc)
    for r in rows:
        r["when"] = str(r.get("created_at") or "")[:16].replace("T", " ")
        r["mb"] = round(int(r.get("bytes") or 0) / (1024.0 * 1024.0), 1)
        r["liked"] = False
        r["comments_list"] = []
        try:
            r["liked"] = store.liked_by(r["id"], user["id"]) if user else False
            r["comments_list"] = store.comments_for(r["id"], 20)
        except Exception as exc:  # noqa: BLE001
            app.logger.warning("post extras failed: %s", exc)
    msg = (request.args.get("msg") or "").strip()
    t = csrf_token()
    return csrf_page(render_template("posts.html", app_name=APP_NAME, posts=rows, me=user,
                                     msg=msg, csrf=t, max_mb=POST_MAX_MB), t)


@app.get("/posts/new")
def post_new_page():
    user = current_user()
    if not user:
        return redirect("/login?next=/posts/new")
    ok, why = posts_gate()
    t = csrf_token()
    return csrf_page(render_template("post_new.html", app_name=APP_NAME, me=user, csrf=t,
                                     max_mb=POST_MAX_MB, total_mb=POST_TOTAL_MB,
                                     blocked="" if ok else why), t)


@app.post("/posts")
def post_create():
    user = current_user()
    if not user:
        return redirect("/login")
    if not csrf_ok():
        return redirect("/posts?msg=csrf")
    ok, why = posts_gate()
    if not ok:
        return redirect("/posts?msg=full")
    if not store.lock_upload(user["id"]):
        return redirect("/posts?msg=busy")
    try:
        f = request.files.get("clip")
        if not f or not f.filename:
            return redirect("/posts?msg=nofile")
        data = f.read(POST_MAX_MB * 1024 * 1024 + 1)
        if len(data) > POST_MAX_MB * 1024 * 1024:
            return redirect("/posts?msg=big")
        mime = (f.mimetype or "").lower()
        if mime not in POST_MIMES:
            return redirect("/posts?msg=type")
        caption = (request.form.get("caption") or "").strip()
        pid = store.create_post(user["id"], mime, f.filename, len(data), caption, data)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("post create failed: %s", exc)
        return redirect("/posts?msg=error")
    finally:
        try:
            store.unlock_upload(user["id"])
        except Exception:  # noqa: BLE001
            pass
    return redirect("/posts?msg=posted#p%d" % pid)


@app.get("/posts/<int:pid>/video")
def post_video(pid):
    row = None
    try:
        row = store.post_data(pid)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("post video failed: %s", exc)
    if not row or not row.get("data"):
        return "not found", 404
    data = row["data"]
    if isinstance(data, memoryview):
        data = data.tobytes()
    resp = make_response(bytes(data))
    resp.headers["Content-Type"] = row.get("mime") or "video/mp4"
    resp.headers["Cache-Control"] = "private, max-age=600"
    return resp


@app.post("/posts/<int:pid>/like")
def post_like(pid):
    user = current_user()
    if not user:
        return redirect("/login")
    if not csrf_ok():
        return redirect("/posts?msg=csrf")
    try:
        store.toggle_like(pid, user["id"])
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("like failed: %s", exc)
    return redirect("/posts#p%d" % pid)


@app.post("/posts/<int:pid>/comment")
def post_comment(pid):
    user = current_user()
    if not user:
        return redirect("/login")
    if not csrf_ok():
        return redirect("/posts?msg=csrf")
    try:
        store.add_comment(pid, user["id"], request.form.get("body") or "")
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("comment failed: %s", exc)
    return redirect("/posts#p%d" % pid)


@app.post("/posts/<int:pid>/report")
def post_report(pid):
    user = current_user()
    if not user:
        return redirect("/login")
    if not csrf_ok():
        return redirect("/posts?msg=csrf")
    try:
        store.report_post(pid)
        alert_owner("report", "#p%d" % pid, pid)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("report failed: %s", exc)
    return redirect("/posts?msg=reported#p%d" % pid)


@app.get("/admin/posts")
@admin_required
def admin_posts():
    rows = []
    try:
        rows = store.list_posts(200, include_hidden=True)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("admin posts failed: %s", exc)
    for r in rows:
        r["when"] = str(r.get("created_at") or "")[:16].replace("T", " ")
        r["mb"] = round(int(r.get("bytes") or 0) / (1024.0 * 1024.0), 1)
    used = 0
    try:
        used = store.posts_total_bytes()
    except Exception:  # noqa: BLE001
        used = 0
    t = csrf_token()
    return csrf_page(render_template("admin_posts.html", app_name=APP_NAME, rows=rows,
                                     me=g.user, csrf=t, used_mb=round(used / 1048576.0, 1),
                                     total_mb=POST_TOTAL_MB), t)


@app.post("/admin/post")
@admin_required
def admin_post_action():
    if not csrf_ok():
        return redirect("/admin/posts")
    try:
        pid = int(request.form.get("post_id") or 0)
    except ValueError:
        return redirect("/admin/posts")
    action = request.form.get("action") or ""
    try:
        if action == "hide":
            store.set_post_hidden(pid, 1)
        elif action == "show":
            store.set_post_hidden(pid, 0)
        elif action == "delete":
            store.delete_post(pid)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("admin post action failed: %s", exc)
    return redirect("/admin/posts")


# --------------------------------------------------------------------------- #
# the daily luck wheel: one spin a day, the prize is decided here, not in the page
# --------------------------------------------------------------------------- #
WHEEL_DEFAULT = [
    {"key": "none", "label": "حظ أوفر", "kind": "none", "points": 0, "weight": 35},
    {"key": "p5", "label": "5 نقاط", "kind": "points", "points": 5, "weight": 31},
    {"key": "p10", "label": "10 نقاط", "kind": "points", "points": 10, "weight": 20},
    {"key": "p25", "label": "25 نقطة", "kind": "points", "points": 25, "weight": 10},
    {"key": "p50", "label": "50 نقطة", "kind": "points", "points": 50, "weight": 3},
    {"key": "p100", "label": "100 نقطة", "kind": "points", "points": 100, "weight": 0.5},
    {"key": "p1000", "label": "1000 نقطة", "kind": "points", "points": 1000, "weight": 0.05},
    {"key": "blue", "label": "توثيق أزرق", "kind": "check", "points": 0, "weight": 0.4},
]
WHEEL_COOLDOWN_HOURS = 24


def wheel_prizes():
    """The owner can change the weights from the admin; the shape stays ours."""
    raw = ""
    try:
        raw = store.get_setting("wheel_prizes", "") or ""
    except Exception:  # noqa: BLE001
        raw = ""
    if raw:
        try:
            data = json.loads(raw)
            out = []
            for item in data:
                base = next((d for d in WHEEL_DEFAULT if d["key"] == item.get("key")), None)
                if not base:
                    continue
                out.append({**base, "weight": max(0.0, float(item.get("weight") or 0))})
            if out and sum(x["weight"] for x in out) > 0:
                return out
        except (ValueError, TypeError):
            pass
    return [dict(x) for x in WHEEL_DEFAULT]


def wheel_next_at(last):
    """When the next spin is allowed, or None when it is ready now."""
    if not last:
        return None
    stamp = str(last.get("created_at") or "")
    try:
        when = datetime.datetime.fromisoformat(stamp)
    except ValueError:
        return None
    if when.tzinfo is None:
        when = when.replace(tzinfo=datetime.timezone.utc)
    ready = when + datetime.timedelta(hours=WHEEL_COOLDOWN_HOURS)
    now_utc = datetime.datetime.now(datetime.timezone.utc)
    return ready if ready > now_utc else None


def wheel_pick():
    """Server-side draw over the owner's weights, to the thousandth of a percent."""
    prizes = wheel_prizes()
    total = sum(p["weight"] for p in prizes)
    if total <= 0:
        return prizes[0]
    roll = secrets.randbelow(1000000) / 1000000.0 * total
    upto = 0.0
    for p in prizes:
        upto += p["weight"]
        if roll < upto:
            return p
    return prizes[-1]


def wheel_slices(prizes):
    """The drawing is done here so the page only prints paths and labels."""
    import math
    n = len(prizes) or 1
    seg = 360.0 / n
    tones = ["#161616", "#1e1e1e"]
    out = []
    for i, p in enumerate(prizes):
        a0 = math.radians(i * seg)
        a1 = math.radians((i + 1) * seg)
        d = ("M100,100 L%.2f,%.2f A95,95 0 0,1 %.2f,%.2f Z"
             % (100 + 95 * math.cos(a0), 100 + 95 * math.sin(a0),
                100 + 95 * math.cos(a1), 100 + 95 * math.sin(a1)))
        mid = i * seg + seg / 2.0
        short = (p.get("label") or "").replace("نقاط", "").replace("نقطة", "").strip() or "؟"
        if p["key"] == "none":
            short = "حظ أوفر"
            fill = "#202020"
        elif p["key"] == "blue":
            short = "توثيق"
            fill = "#1c2b3a"
        elif p["key"] == "p1000":
            short = "1000"
            fill = "#2b2a12"
        else:
            fill = tones[i % 2]
        # Two placements per slice (near edge and far edge); take the one whose
        # rotation keeps the word upright, so no label ever reads upside down.
        def norm(deg):
            deg = ((deg + 180.0) % 360.0) - 180.0
            return deg

        top_rot = norm(mid + 90.0)
        bot_rot = norm(mid - 90.0)
        if abs(top_rot) <= 90.0:
            ty, rot = 26.0, top_rot
        else:
            ty, rot = 174.0, bot_rot
        out.append({"d": d, "fill": fill, "label": p["label"], "short": short,
                    "rot": rot, "ty": ty, "idx": i})
    return out


@app.get("/wheel")
def wheel_page():
    user = current_user()
    if not user:
        return redirect("/login?next=/wheel")
    last = None
    try:
        last = store.last_wheel_spin(user["id"])
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("wheel state failed: %s", exc)
    ready_at = wheel_next_at(last)
    t = csrf_token()
    return csrf_page(render_template("wheel.html", app_name=APP_NAME, me=user,
                                     prizes=wheel_prizes(), slices=wheel_slices(wheel_prizes()), last=last,
                                     ready_at=(ready_at.strftime("%H:%M") if ready_at else ""),
                                     ready_day=(ready_at.strftime("%d/%m") if ready_at else ""),
                                     can_spin=(ready_at is None), csrf=t), t)


@app.post("/api/wheel/spin")
def api_wheel_spin():
    user = current_user()
    if not user:
        return jsonify({"ok": False, "error": "لازم تدخل الأول عشان تلف العجلة."}), 401
    last = None
    try:
        last = store.last_wheel_spin(user["id"])
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("wheel state failed: %s", exc)
    ready_at = wheel_next_at(last)
    if ready_at is not None:
        return jsonify({"ok": False, "cooldown": True,
                        "error": "لفّيت العجلة النهاردة. جرّب تاني بكرة %s."
                                 % ready_at.strftime("%H:%M"),
                        "ready_at": ready_at.isoformat()}), 429
    prize = wheel_pick()
    extra = ""
    try:
        if prize["kind"] == "points" and prize["points"]:
            left = store.add_points(user["id"], prize["points"], "عجلة الحظ", "wheel")
            extra = "رصيدك بقى %d نقطة" % left
        elif prize["kind"] == "theme":
            owned = store.owned_themes(user["id"])
            pick = next((t for t in THEMES if t["price"] > 0 and t["id"] not in owned), None)
            if pick:
                store.run("INSERT INTO unlocks (user_id, theme_id, created_at) VALUES (%s, %s, %s)",
                          (user["id"], pick["id"], store.now()))
                prize = {**prize, "label": "شكل %s" % pick["name"]}
                extra = "الشكل بقى في المتجر بتاعك"
            else:
                left = store.add_points(user["id"], 25, "عجلة الحظ (بدل شكل)", "wheel")
                prize = {**prize, "label": "25 نقطة بدل الشكل"}
                extra = "عندك كل الأشكال خلاص"
        elif prize["kind"] == "check":
            store.set_check(user["id"], "blue")
            extra = "بقى عندك توثيق أزرق على حسابك"
        store.wheel_spin_save(user["id"], prize["key"], prize["label"], prize.get("points") or 0)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("wheel save failed: %s", exc)
        return jsonify({"ok": False, "error": "حصلت مشكلة، جرّب تاني."}), 500
    app.logger.info("wheel spin: user %s won %s", user["id"], prize["key"])
    return jsonify({"ok": True, "key": prize["key"], "label": prize["label"],
                    "kind": prize["kind"], "points": prize.get("points") or 0,
                    "note": extra})


@app.get("/admin/wheel")
@admin_required
def admin_wheel():
    rows = []
    try:
        rows = store.wheel_recent(40)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("wheel log failed: %s", exc)
    for r in rows:
        r["when"] = str(r.get("created_at") or "")[:16].replace("T", " ")
    prizes = wheel_prizes()
    total = sum(p["weight"] for p in prizes) or 1
    for p in prizes:
        p["pct"] = round(p["weight"] * 100.0 / total, 1)
    t = csrf_token()
    return csrf_page(render_template("admin_wheel.html", app_name=APP_NAME, prizes=prizes,
                                     rows=rows, me=g.user, csrf=t), t)


@app.post("/admin/wheel")
@admin_required
def admin_wheel_save():
    if not csrf_ok():
        return redirect("/admin/wheel")
    out = []
    for p in WHEEL_DEFAULT:
        try:
            w = round(float(request.form.get("w_" + p["key"]) or 0), 2)
        except ValueError:
            w = p["weight"]
        out.append({"key": p["key"], "weight": max(0.0, min(1000.0, w))})
    try:
        store.set_setting("wheel_prizes", json.dumps(out))
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("wheel save failed: %s", exc)
    return redirect("/admin/wheel")


# --------------------------------------------------------------------------- #
# the account's public face: one handle, a picture and a cover
# --------------------------------------------------------------------------- #
PHOTO_MAX_BYTES = 2 * 1024 * 1024
PHOTO_TYPES = {"image/png": "png", "image/jpeg": "jpg", "image/webp": "webp"}


@app.post("/account/handle")
def account_set_handle():
    user = current_user()
    if not user:
        return redirect("/login")
    if not csrf_ok():
        return redirect("/account?handle=csrf")
    why = store.set_handle(user["id"], request.form.get("handle") or "")
    return redirect("/account?handle=" + quote(why) + "#me")


@app.post("/account/photo")
def account_photo():
    user = current_user()
    if not user:
        return redirect("/login")
    if not csrf_ok():
        return redirect("/account?photo=csrf")
    which = "cover" if (request.form.get("which") or "") == "cover" else "avatar"
    action = (request.form.get("action") or "save").strip()
    if action == "remove":
        try:
            store.clear_photo(user["id"], which)
        except Exception as exc:  # noqa: BLE001
            app.logger.warning("photo clear failed: %s", exc)
            return redirect("/account?photo=error#me")
        return redirect("/account?photo=removed#me")
    up = request.files.get("file")
    if not up or not up.filename:
        return redirect("/account?photo=empty#me")
    raw = up.read(PHOTO_MAX_BYTES + 1)
    if len(raw) > PHOTO_MAX_BYTES:
        return redirect("/account?photo=big#me")
    mime = (up.mimetype or "").lower()
    if mime not in PHOTO_TYPES:
        # trust the bytes, not the header the browser sent
        if raw[:8] == b"\x89PNG\r\n\x1a\n":
            mime = "image/png"
        elif raw[:3] == b"\xff\xd8\xff":
            mime = "image/jpeg"
        elif raw[:4] == b"RIFF" and raw[8:12] == b"WEBP":
            mime = "image/webp"
    if mime not in PHOTO_TYPES or len(raw) < 64:
        return redirect("/account?photo=type#me")
    data = "data:%s;base64,%s" % (mime, base64.b64encode(raw).decode("ascii"))
    try:
        store.set_photo(user["id"], which, data)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("photo save failed: %s", exc)
        return redirect("/account?photo=error#me")
    return redirect("/account?photo=saved#me")


def _photo_response(uid, which):
    try:
        data = store.get_photo(uid, which)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("photo read failed: %s", exc)
        data = ""
    if not data or "," not in data:
        return _blank_pixel()
    head, b64 = data.split(",", 1)
    mime = head[5:].split(";")[0] if head.startswith("data:") else "image/png"
    try:
        blob = base64.b64decode(b64)
    except (ValueError, TypeError):
        return _blank_pixel()
    resp = make_response(blob)
    resp.headers["Content-Type"] = mime
    resp.headers["Cache-Control"] = "public, max-age=60"
    return resp


def _blank_pixel():
    resp = make_response(base64.b64decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="))
    resp.headers["Content-Type"] = "image/png"
    resp.headers["Cache-Control"] = "public, max-age=300"
    return resp


@app.get("/avatar/<int:uid>.png")
def avatar_img(uid):
    return _photo_response(uid, "avatar")


@app.get("/cover/<int:uid>.png")
def cover_img(uid):
    return _photo_response(uid, "cover")


# --------------------------------------------------------------------------- #
# public profiles and following
# --------------------------------------------------------------------------- #
@app.get("/@<name>")
def profile_handle(name):
    return redirect("/u/" + quote(name))


@app.get("/u/<name>")
def profile_page(name):
    me = current_user()
    target = None
    try:
        target = store.user_by_username(name)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("profile lookup failed: %s", exc)
    if not target:
        return render_template("profile_missing.html", app_name=APP_NAME), 404
    followers, following = (0, 0)
    try:
        followers, following = store.follow_counts(target["id"])
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("follow counts failed: %s", exc)
    following_them = False
    if me:
        try:
            following_them = store.is_following(me["id"], target["id"])
        except Exception:  # noqa: BLE001
            following_them = False
    t = csrf_token()
    return csrf_page(render_template("profile.html", app_name=APP_NAME, u=target,
                                     followers=followers, following=following,
                                     following_them=following_them, me=me,
                                     is_me=bool(me and me["id"] == target["id"]),
                                     csrf=t), t)


@app.post("/u/<name>/follow")
def profile_follow(name):
    me = current_user()
    if not me:
        return redirect("/login")
    if not csrf_ok():
        return redirect("/u/" + quote(name))
    target = store.user_by_username(name)
    if target and target["id"] != me["id"]:
        store.follow(me["id"], target["id"])
    return redirect("/u/" + quote(name))


@app.post("/u/<name>/unfollow")
def profile_unfollow(name):
    me = current_user()
    if not me:
        return redirect("/login")
    if not csrf_ok():
        return redirect("/u/" + quote(name))
    target = store.user_by_username(name)
    if target and target["id"] != me["id"]:
        store.unfollow(me["id"], target["id"])
    return redirect("/u/" + quote(name))


@app.get("/leaderboard")
def leaderboard_page():
    user = current_user()
    if not user:
        return redirect("/login")
    cur = month_key()
    board = []
    try:
        board = store.leaderboard(cur)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("leaderboard failed: %s", exc)
    counts = {}
    try:
        counts = store.follow_counts_map([r["user_id"] for r in board])
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("follow counts failed: %s", exc)
    for i, row in enumerate(board):
        row["rank"] = i + 1
        row["followers"], row["following"] = counts.get(row["user_id"], (0, 0))
        row["bonus"] = LB_BONUS[i] if i < len(LB_BONUS) else 0
        row["me"] = bool(user and row["user_id"] == user["id"])
    prev = prev_month_key()
    winners = []
    try:
        winners = json.loads(store.get_setting("lb_winners_" + prev, "[]") or "[]")
    except ValueError:
        winners = []
    mine = 0
    try:
        mine = store.invites_in_month(user["id"], cur)
    except Exception:  # noqa: BLE001
        mine = 0
    t = csrf_token()
    return csrf_page(render_template("leaderboard.html", app_name=APP_NAME, board=board,
                                     bonus=LB_BONUS, month=cur, prev=prev,
                                     winners=winners, mine=mine, me=user, csrf=t), t)


@app.get("/updates")
def updates_page():
    return render_template("updates.html", app_name=APP_NAME, price=PRO_PRICE)


@app.get("/support")
def support_page():
    return render_template("support.html", app_name=APP_NAME,
                           email=SUPPORT_EMAIL, whatsapp=SUPPORT_WHATSAPP or None)


# --------------------------------------------------------------------------- #
# support chat
# --------------------------------------------------------------------------- #
SUPPORT_COOKIE = "sn_support"
SUPPORT_MAX_LEN = 2000
_SUPPORT_HITS = {}


def _support_ip():
    fwd = (request.headers.get("X-Forwarded-For") or "").split(",")[0].strip()
    return fwd or (request.remote_addr or "?")


def support_rate_ok(key, limit, window):
    import time as _time
    ts = _time.time()
    hits = [t for t in _SUPPORT_HITS.get(key, []) if ts - t < window]
    if len(hits) >= limit:
        _SUPPORT_HITS[key] = hits
        return False
    hits.append(ts)
    _SUPPORT_HITS[key] = hits
    if len(_SUPPORT_HITS) > 5000:  # keep the dict from growing forever
        _SUPPORT_HITS.clear()
        _SUPPORT_HITS[key] = hits
    return True


def support_thread_for_visitor(create=False, name=""):
    """Return (thread, cookie_token_to_set). Owner-visible thread per account,
    cookie-token thread for guests."""
    user = current_user()
    if user:
        th = store.support_thread_for_user(user["id"])
        if th:
            return th, None
        if not create:
            return None, None
        token = secrets.token_urlsafe(24)
        return store.support_create_thread(token, user["id"], name or user["username"]), None
    token = (request.cookies.get(SUPPORT_COOKIE) or "").strip()
    if token:
        th = store.support_thread_by_token(token)
        if th:
            return th, None
    if not create:
        return None, None
    token = secrets.token_urlsafe(24)
    return store.support_create_thread(token, None, name or "زائر"), token


def support_payload(thread, after=0):
    msgs = store.support_messages(thread["id"], after=after) if thread else []
    out = [{"id": int(m["id"]), "from": m["from_role"], "body": m["body"],
            "at": str(m["created_at"])[:16].replace("T", " ")} for m in msgs]
    return {"ok": True,
            "messages": out,
            "name": (thread or {}).get("name") or "",
            "logged_in": bool(g.get("user"))}


def _support_json(payload, status=200, cookie=None):
    resp = jsonify(payload)
    resp.status_code = status
    if cookie:
        resp.set_cookie(SUPPORT_COOKIE, cookie, max_age=60 * 60 * 24 * 180,
                        httponly=True, secure=True, samesite="Lax", path="/")
    return resp


@app.get("/api/support/thread")
def api_support_thread():
    try:
        after = int(request.args.get("after") or 0)
    except ValueError:
        after = 0
    thread, _ = support_thread_for_visitor()
    payload = support_payload(thread, after=after)
    if thread:
        store.support_mark_seen(thread["id"], "visitor")
    return _support_json(payload)


@app.post("/api/support/send")
def api_support_send():
    data = request.get_json(silent=True) or {}
    body = (data.get("body") or "").strip()
    name = (data.get("name") or "").strip()[:40]
    if not body:
        return _support_json({"ok": False, "error": "اكتب رسالتك الأول."}, 400)
    body = body[:SUPPORT_MAX_LEN]
    ip = _support_ip()
    if not support_rate_ok("m:" + ip, 5, 60) or not support_rate_ok("h:" + ip, 40, 3600):
        return _support_json({"ok": False,
                              "error": "استنى شوية قبل ما تبعت رسايل تانية."}, 429)
    try:
        thread, cookie = support_thread_for_visitor(create=True, name=name)
        if not thread:
            return _support_json({"ok": False, "error": "حصلت مشكلة، جرّب تاني."}, 500)
        if name:
            store.support_set_name(thread["id"], name)
        store.support_add_message(thread["id"], "visitor", body)
        payload = support_payload(thread)
        payload["sent"] = True
        return _support_json(payload, cookie=cookie)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("support send failed: %s", exc)
        return _support_json({"ok": False, "error": "حصلت مشكلة، جرّب تاني."}, 500)


@app.get("/admin/support")
@admin_required
def admin_support():
    threads = []
    try:
        threads = store.support_threads()
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("support list failed: %s", exc)
    for t in threads:
        t["when"] = str(t.get("updated_at") or "")[:16].replace("T", " ")
        t["who"] = t.get("username") or t.get("name") or "زائر"
        t["unread"] = int(t.get("unread") or 0)
        t["last_body"] = (t.get("last_body") or "")[:90]
        t["last_from"] = t.get("last_from") or ""
    t = csrf_token()
    return csrf_page(render_template("admin_support.html", app_name=APP_NAME, mode="list",
                                     threads=threads, csrf=t, me=g.user), t)


@app.get("/admin/support/<int:tid>")
@admin_required
def admin_support_thread(tid):
    thread = store.support_thread_by_id(tid)
    if not thread:
        return redirect("/admin/support")
    msgs = store.support_messages(tid)
    store.support_mark_seen(tid, "owner")
    t = csrf_token()
    return csrf_page(render_template("admin_support.html", app_name=APP_NAME, mode="thread",
                                     thread=thread, messages=msgs, csrf=t, me=g.user), t)


@app.post("/admin/support/<int:tid>/reply")
@admin_required
def admin_support_reply(tid):
    if not csrf_ok():
        return redirect("/admin/support")
    body = (request.form.get("body") or "").strip()
    thread = store.support_thread_by_id(tid)
    if thread and body:
        store.support_add_message(tid, "owner", body[:SUPPORT_MAX_LEN])
    return redirect("/admin/support/%d" % tid)


@app.get("/files")
def files_page():
    user = current_user()
    if not user:
        return redirect("/login")
    sort = (request.args.get("sort") or "date").strip()
    if sort not in ("date", "size", "name", "type"):
        sort = "date"
    folder = (request.args.get("folder") or "all").strip()
    items, folders = [], []
    try:
        items = store.history_for(user["id"], sort=sort, folder=folder)
        folders = store.folders_for(user["id"])
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("library failed: %s", exc)
    t = csrf_token()
    return csrf_page(render_template("files.html", app_name=APP_NAME, items=items, folders=folders,
                                     sort=sort, folder=folder, csrf=t, me=user), t)


@app.post("/files/folder")
def files_new_folder():
    user = current_user()
    if not user:
        return redirect("/login")
    if not csrf_ok():
        return redirect("/files")
    store.create_folder(user["id"], request.form.get("name") or "")
    return redirect("/files")


@app.post("/files/move")
def files_move():
    user = current_user()
    if not user:
        return redirect("/login")
    if not csrf_ok():
        return redirect("/files")
    try:
        hid = int(request.form.get("history_id") or 0)
    except ValueError:
        return redirect("/files")
    store.move_history(user["id"], hid, request.form.get("folder_id") or "")
    return redirect("/files?sort=" + (request.args.get("sort") or "date"))


@app.post("/files/folder/delete")
def files_delete_folder():
    user = current_user()
    if not user:
        return redirect("/login")
    if not csrf_ok():
        return redirect("/files")
    try:
        store.delete_folder(user["id"], int(request.form.get("folder_id") or 0))
    except ValueError:
        pass
    return redirect("/files")


@app.get("/privacy")
def privacy_page():
    return render_template("privacy.html", app_name=APP_NAME)


# --------------------------------------------------------------------------- #
# owner setup (single-use invitation link)
# --------------------------------------------------------------------------- #
def _owner_candidates():
    """Every configured owner-setup token: (source, token, expiry)."""
    out = []
    if OWNER_SETUP_TOKEN:
        out.append(("env", OWNER_SETUP_TOKEN, OWNER_SETUP_EXPIRES))
    try:
        db_token = store.get_setting("owner_token", "")
        if db_token:
            out.append(("db", db_token, store.get_setting("owner_token_exp", "")))
    except Exception:  # noqa: BLE001
        pass
    return out


def _expired(stamp):
    if not stamp:
        return False
    try:
        exp = datetime.datetime.fromisoformat(str(stamp).replace("Z", "+00:00"))
    except ValueError:
        return False
    if exp.tzinfo is None:
        exp = exp.replace(tzinfo=datetime.timezone.utc)
    return datetime.datetime.now(datetime.timezone.utc) > exp


def _owner_setup_state(token):
    """Return (ok, message). Checks the token, its expiry and single use."""
    if not token:
        return False, "مفيش رابط إعداد متفعّل على الموقع."
    candidates = _owner_candidates()
    if not candidates:
        return False, "مفيش رابط إعداد متفعّل على الموقع."
    match = None
    for src, value, exp in candidates:
        if value and hmac.compare_digest(token, value):
            match = (src, value, exp)
            break
    if match is None:
        return False, "الرابط غلط."
    if _expired(match[2]):
        return False, "الرابط ده انتهت صلاحيته."
    try:
        if store.get_setting("owner_setup_done", "") == "1":
            return False, "إعداد المالك خلص خلاص، الرابط ده مستعمل."
    except Exception:  # noqa: BLE001
        return False, "الموقع مش قادر يوصل لقاعدة البيانات دلوقتي."
    return True, ""


@app.get("/setup/<token>")
def owner_setup_page(token):
    ok, msg = _owner_setup_state(token)
    t = csrf_token()
    if not ok:
        return csrf_page(render_template("setup.html", app_name=APP_NAME, token="",
                                         message=msg, csrf=""), t, 404)
    return csrf_page(render_template("setup.html", app_name=APP_NAME, token=token,
                                     message="", csrf=t), t)


@app.post("/setup/<token>")
def owner_setup_post(token):
    ok, msg = _owner_setup_state(token)
    t = csrf_token()
    if not ok:
        return csrf_page(render_template("setup.html", app_name=APP_NAME, token="",
                                         message=msg, csrf=""), t, 404)
    if not csrf_ok():
        return csrf_page(render_template("setup.html", app_name=APP_NAME, token=token,
                                         message="الصفحة قديمة، جرّب تاني.", csrf=t), t, 400)
    username = (request.form.get("username") or "").strip()
    password = request.form.get("password") or ""
    password2 = request.form.get("password2") or ""
    if not valid_username(username):
        return csrf_page(render_template("setup.html", app_name=APP_NAME, token=token,
                                         csrf=t, message="الاسم لازم من 3 لـ 20 حرف، حروف أو أرقام أو _ بس."), t, 400)
    if len(password) < 8:
        return csrf_page(render_template("setup.html", app_name=APP_NAME, token=token,
                                         csrf=t, message="الباسورد قصير، لازم 8 حروف أو أرقام على الأقل."), t, 400)
    if password != password2:
        return csrf_page(render_template("setup.html", app_name=APP_NAME, token=token,
                                         csrf=t, message="كلمتين الباسورد مش زي بعض."), t, 400)
    try:
        user = store.create_user(username, password)
    except store.NameTaken:
        return csrf_page(render_template("setup.html", app_name=APP_NAME, token=token,
                                         csrf=t, message="الاسم ده مستخدم بالفعل، جرّب اسم تاني."), t, 409)
    store.set_admin(user["id"], 1)
    try:
        store.set_setting("owner_setup_done", "1")
        store.set_setting("owner_token", "")
    except Exception:  # noqa: BLE001
        app.logger.warning("could not mark owner setup done")
    token_ = store.create_session(user["id"])
    return set_session_cookie(make_response(redirect("/admin")), token_)


# --------------------------------------------------------------------------- #
# admin
# --------------------------------------------------------------------------- #
@app.get("/pro")
def pro_page():
    user = current_user()
    if not user:
        return redirect("/login")
    full = store.user_by_id(user["id"]) or {}
    owner = is_admin_user(full)
    active = store.plan_active(full) or owner
    pending = False
    try:
        pending = bool(store.run("SELECT id FROM pro_requests WHERE user_id = %s AND status = 'pending'",
                                 (user["id"],), fetch="one"))
    except Exception:  # noqa: BLE001
        pending = False
    t = csrf_token()
    return csrf_page(render_template("pro.html", app_name=APP_NAME, me=full, active=active,
                                     owner=owner, pending=pending,
                                     until=(full.get("plan_until") or ""),
                                     price=PRO_PRICE, csrf=t), t)


@app.post("/pro/request")
def pro_request_post():
    user = current_user()
    if not user:
        return redirect("/login")
    if not csrf_ok():
        return redirect("/pro")
    try:
        rid = store.pro_request(user["id"], request.form.get("note") or "")
        alert_owner("pro", "", rid or user["id"])
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("pro request failed: %s", exc)
    return redirect("/pro?sent=1")


@app.get("/admin/pro")
@admin_required
def admin_pro():
    rows, done = [], []
    try:
        rows = store.pro_requests("pending")
        done = store.pro_requests("done", 30)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("pro list failed: %s", exc)
    for r in rows + done:
        r["when"] = str(r.get("created_at") or "")[:16].replace("T", " ")
    t = csrf_token()
    return csrf_page(render_template("admin_pro.html", app_name=APP_NAME, rows=rows,
                                     done=done, me=g.user, price=PRO_PRICE, csrf=t), t)


@app.post("/admin/pro")
@admin_required
def admin_pro_action():
    if not csrf_ok():
        return redirect("/admin/pro")
    try:
        rid = int(request.form.get("request_id") or 0)
    except ValueError:
        rid = 0
    action = request.form.get("action") or ""
    days = 30
    try:
        days = int(request.form.get("days") or 30)
    except ValueError:
        days = 30
    if rid and action:
        store.decide_pro_request(rid, action, days)
    return redirect("/admin/pro")


@app.get("/admin/opens")
@admin_required
def admin_opens():
    stats = {"today": "", "month": "", "today_opens": 0, "today_devices": 0,
             "month_opens": 0, "month_devices": 0, "total_opens": 0,
             "total_devices": 0, "days": []}
    try:
        stats = store.app_open_stats()
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("app opens failed: %s", exc)
    peak = max([int(d.get("n") or 0) for d in stats["days"]] or [1])
    for d in stats["days"]:
        d["pct"] = int(int(d.get("n") or 0) * 100 / peak) if peak else 0
    t = csrf_token()
    return csrf_page(render_template("admin_opens.html", app_name=APP_NAME, data=stats,
                                     me=g.user, csrf=t), t)


@app.get("/admin/analytics")
@admin_required
def admin_analytics():
    data = {"total": 0, "hosts": [], "titles": [], "days": []}
    try:
        data["total"] = store.downloads_total()
        data["hosts"] = store.top_hosts(10)
        data["titles"] = store.top_titles(10)
        data["days"] = store.downloads_by_day(14)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("analytics failed: %s", exc)
    peak = max([int(d.get("n") or 0) for d in data["days"]] or [1])
    for d in data["days"]:
        d["pct"] = int(int(d.get("n") or 0) * 100 / peak) if peak else 0
    t = csrf_token()
    return csrf_page(render_template("admin_analytics.html", app_name=APP_NAME,
                                     data=data, me=g.user, csrf=t), t)


@app.get("/admin/notices")
@admin_required
def admin_notices():
    rows = []
    try:
        rows = store.notices_admin()
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("admin notices failed: %s", exc)
    for r in rows:
        r["when"] = str(r.get("created_at") or "")[:16].replace("T", " ")
    users = []
    try:
        users = store.list_users("")
    except Exception:  # noqa: BLE001
        users = []
    t = csrf_token()
    return csrf_page(render_template("admin_notices.html", app_name=APP_NAME, rows=rows,
                                     users=users, me=g.user, csrf=t,
                                     message=request.args.get("sent", "")), t)


@app.post("/admin/notices")
@admin_required
def admin_notices_send():
    if not csrf_ok():
        return redirect("/admin/notices")
    title = (request.form.get("title") or "").strip()
    body = (request.form.get("body") or "").strip()
    audience = request.form.get("audience") or "all"
    target = None
    if audience == "one":
        try:
            target = int(request.form.get("user_id") or 0)
        except ValueError:
            target = 0
        if not target:
            return redirect("/admin/notices?sent=اختار حساب الأول")
        audience = "one"
    else:
        audience = "all"
    if not title or not body:
        return redirect("/admin/notices?sent=لازم عنوان ورسالة")
    try:
        nid = store.notice_send(title, body, audience, target)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("notice send failed: %s", exc)
        return redirect("/admin/notices?sent=مش عارف أحفظ الرسالة")
    sent = 0
    try:
        for uid in store.notice_audience_ids(nid):
            sent += push_to_user(uid, title, body, "/notifications", "notice-%d" % nid)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("notice push failed: %s", exc)
    who = "كل المستخدمين"
    if audience == "one":
        who = (store.user_by_id(target) or {}).get("username", "")
    return redirect("/admin/notices?sent=وصلت لـ%s واتبعتها كإشعار على %s جهاز" % (who, sent))


@app.get("/admin")
@admin_required
def admin_home():
    search = (request.args.get("q") or "").strip()
    users = []
    data = {"users": 0, "downloads_total": 0, "downloads_today": 0,
            "downloads_week": 0, "top": [], "invites": 0, "points": 0,
            "pending": 0, "pending_egp": 0.0, "paid_egp": 0.0, "review": 0}
    try:
        users = store.list_users(search)
        data = store.stats()
        data["invites"] = store.invites_total()
        data["points"] = store.points_total()
        data["review"] = store.flagged_count()
        data.update(store.withdrawal_counts())
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("admin data failed: %s", exc)
    for u in users:
        stamp = str(u.get("created_at") or "")
        u["when"] = stamp[:10]
        u["last"] = str(u.get("last_download") or "")[:10] or "—"
        u["downloads"] = int(u.get("downloads") or 0)
        u["is_admin"] = int(u.get("is_admin") or 0)
        u["disabled"] = int(u.get("disabled") or 0)
        u["points"] = int(u.get("points") or 0)
        u["invited"] = int(u.get("invited") or 0)
        u["code"] = u.get("invite_code") or ""
        u["look"] = THEME_BY_ID.get((u.get("active_theme") or ""), DEFAULT_THEME)["name"]
        u["flagged"] = int(u.get("flagged") or 0)
        u["badge"] = int(u.get("badge") or 0)
    signups = store.get_setting("signups", "on")
    maxq = store.get_setting("max_quality", "1080")
    per = store.invite_points()
    t = csrf_token()
    maint = False
    try:
        maint = store.maintenance_on()
    except Exception:  # noqa: BLE001
        maint = False
    return csrf_page(render_template("admin.html", app_name=APP_NAME, users=users, stats=data,
                                     maint=maint, maint_msg=(request.args.get("maint") or ""),
                                     search=search, signups=signups, max_quality=maxq,
                                     invite_points=per, csrf=t, me=g.user,
                                     min_withdraw=store.min_withdraw_points(),
                                     points_per_10egp=store.points_per_10egp()), t)


@app.post("/admin/user")
@admin_required
def admin_user_action():
    if not csrf_ok():
        return redirect("/admin")
    action = request.form.get("action") or ""
    try:
        uid = int(request.form.get("user_id") or 0)
    except ValueError:
        return redirect("/admin")
    target = store.user_by_id(uid)
    if not target or target["id"] == g.user["id"]:
        return redirect("/admin")
    if action == "disable":
        store.set_disabled(uid, 1)
    elif action == "enable":
        store.set_disabled(uid, 0)
    elif action == "delete":
        store.delete_user(uid)
    elif action == "make_admin":
        store.set_admin(uid, 1)
    return redirect("/admin")


@app.post("/admin/settings")
@admin_required
def admin_settings():
    if not csrf_ok():
        return redirect("/admin")
    store.set_setting("signups", "on" if request.form.get("signups") == "on" else "off")
    maxq = request.form.get("max_quality") or "1080"
    if maxq not in ("1080", "720", "480", "360"):
        maxq = "1080"
    store.set_setting("max_quality", maxq)
    try:
        per = int(request.form.get("invite_points") or 10)
    except ValueError:
        per = 10
    store.set_setting("invite_points", max(0, min(1000, per)))
    try:
        minw = int(request.form.get("min_withdraw_points") or 500)
    except ValueError:
        minw = 500
    store.set_setting("min_withdraw_points", max(0, min(1000000, minw)))
    try:
        rate = int(request.form.get("points_per_10egp") or 100)
    except ValueError:
        rate = 100
    store.set_setting("points_per_10egp", max(1, min(100000, rate)))
    return redirect("/admin")


# --------------------------------------------------------------------------- #
# pausing a whole section from the owner panel
# --------------------------------------------------------------------------- #
SECTIONS = [
    ("downloader", "التحميل (الرئيسية والتحميلات)",
     ("/", "/api/info", "/api/download", "/api/job", "/api/jobs", "/api/file")),
    ("files", "ملفاتي", ("/files",)),
    ("store", "المتجر", ("/store",)),
    ("withdraw", "السحب", ("/withdraw",)),
    ("leaderboard", "المتصدرين", ("/leaderboard",)),
    ("pro", "خطة Pro", ("/pro",)),
    ("qr", "كود الموقع", ("/qr",)),
    ("support", "الدعم الفني", ("/support", "/api/support/")),
    ("notifications", "الإشعارات", ("/notifications", "/api/notices/")),
    ("posts", "المحتوى (رفع الفيديوهات والتعليقات)", ("/posts",)),
    ("sticker", "الستيكر الصوتي", ("/api/sticker",)),
    ("wheel", "عجلة الحظ اليومية", ("/wheel", "/api/wheel")),
]
SECTION_BY_NAME = {s[0]: s for s in SECTIONS}


def section_for_path(path):
    """Which section a request belongs to, longest prefix first."""
    best = None
    for name, _label, prefixes in SECTIONS:
        for pre in prefixes:
            if path == pre or (pre != "/" and path.startswith(pre)) or (pre == "/" and path == "/"):
                if best is None or len(pre) > len(best[1]):
                    best = (name, pre)
    return best[0] if best else None


MAINTENANCE_OPEN = ("/login", "/login/phone", "/login/code", "/logout", "/setup",
                    "/healthz", "/sw.js", "/manifest.webmanifest", "/theme.css",
                    "/static/", "/logo.svg", "/admin")


@app.before_request
def maintenance_guard():
    """One switch puts the whole site behind a calm page, the owner excepted."""
    path = request.path
    if path.startswith("/admin") or any(path == p or path.startswith(p)
                                        for p in MAINTENANCE_OPEN):
        return None
    try:
        if not store.maintenance_on():
            return None
    except Exception:  # noqa: BLE001 - a settings hiccup must not take the site down
        return None
    user = current_user()
    if user and user.get("is_admin"):
        return None          # the owner keeps the whole site while it is paused
    if path.startswith("/api/"):
        return jsonify({"ok": False, "maintenance": True,
                        "error": "الموقع تحت الصيانة دلوقتي. بنرجع حالاً — جرّب بعد شوية."}), 503
    t = csrf_token()
    return csrf_page(render_template("maintenance.html", app_name=APP_NAME, csrf=t), t, 503)


@app.before_request
def section_guard():
    if request.path.startswith("/admin") or request.path.startswith("/static/"):
        return None
    if request.path in ("/login", "/signup", "/logout", "/theme.css", "/logo.svg",
                        "/healthz", "/sw.js", "/manifest.webmanifest", "/updates"):
        return None
    name = section_for_path(request.path)
    if not name:
        return None
    user = current_user()
    if user and user.get("is_admin"):
        return None          # the owner can always get back in to switch it on
    try:
        if store.section_on(name):
            return None
    except Exception:  # noqa: BLE001 - a settings hiccup must not take the site down
        return None
    label = SECTION_BY_NAME.get(name, ("", "القسم"))[1]
    if request.path.startswith("/api/"):
        return jsonify({"ok": False, "section_off": True,
                        "error": "القسم متوقف مؤقتاً. جرّب تاني بعد شوية."}), 503
    t = csrf_token()
    return csrf_page(render_template("section_off.html", app_name=APP_NAME, label=label,
                                     csrf=t), t, 503)


@app.get("/admin/sections")
@admin_required
def admin_sections():
    rows = []
    for name, label, prefixes in SECTIONS:
        try:
            on = store.section_on(name)
        except Exception:  # noqa: BLE001
            on = True
        rows.append({"name": name, "label": label, "on": on, "paths": prefixes})
    t = csrf_token()
    return csrf_page(render_template("admin_sections.html", app_name=APP_NAME, rows=rows,
                                     me=g.user, csrf=t), t)


@app.post("/admin/maintenance")
@admin_required
def admin_maintenance():
    if not csrf_ok():
        return redirect("/admin")
    on = request.form.get("on") == "1"
    try:
        store.maintenance_set(on)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("maintenance switch failed: %s", exc)
    return redirect("/admin?maint=" + ("on" if on else "off"))


@app.post("/admin/sections")
@admin_required
def admin_sections_save():
    if not csrf_ok():
        return redirect("/admin/sections")
    name = request.form.get("name") or ""
    if name in SECTION_BY_NAME:
        store.section_set(name, request.form.get("on") == "1")
    return redirect("/admin/sections")


GUEST_COOKIE = "sn_guest"
GUEST_PATHS = ("/api/info", "/api/download", "/api/job/", "/api/jobs", "/api/file/",
               "/api/strip", "/api/sticker", "/api/version", "/api/app/version",
               "/api/open")


def guest_id():
    """A quiet id for a visitor without an account, so the two free downloads are counted."""
    gid = (request.cookies.get(GUEST_COOKIE) or "").strip()
    return gid if len(gid) >= 12 else ""


def set_guest_cookie(resp, gid):
    resp.set_cookie(GUEST_COOKIE, gid, max_age=60 * 60 * 24 * 365,
                    httponly=True, secure=True, samesite="Lax", path="/")
    return resp


@app.before_request
def guard_api():
    if not request.path.startswith("/api/"):
        return None
    if request.path.startswith("/api/support/"):
        return None  # support chat is open to guests too
    if request.path in API_OPEN_PATHS:
        return None  # signing in, signing out, and the CSRF handshake need no session
    if current_user():
        return None
    if any(request.path.startswith(p) for p in GUEST_PATHS):
        return None  # two downloads are open to visitors without an account
    return jsonify({"ok": False, "error": "لازم تعمل حساب أو تدخل الأول عشان تحمّل."}), 401


@app.get("/manifest.webmanifest")
def manifest():
    resp = send_from_directory(app.static_folder, "manifest.webmanifest",
                               mimetype="application/manifest+json")
    resp.headers["Cache-Control"] = "public, max-age=3600"
    return resp


@app.get("/sw.js")
def service_worker():
    resp = send_from_directory(app.static_folder, "sw.js", mimetype="application/javascript")
    resp.headers["Service-Worker-Allowed"] = "/"
    resp.headers["Cache-Control"] = "no-cache"
    return resp


@app.get("/healthz")
def healthz():
    return jsonify({"ok": True, "ytdlp": bool(shutil.which("yt-dlp") or True), "ffmpeg": bool(shutil.which("ffmpeg"))})


def looks_playlist(url):
    """A link that points at a whole list rather than one video."""
    u = (url or "").lower()
    if "v=" in u and "watch" in u:
        return False
    if "/playlist" in u or "list=" in u or "/sets/" in u or "/album/" in u:
        return True
    return "/videos" in u and "/@" in u


PLAYLIST_QUALITIES = [("0", "أفضل جودة"), ("1080", "1080p"), ("720", "720p"),
                      ("480", "480p"), ("360", "360p"), ("audio", "صوت MP3")]


def _entry_title(entry):
    """Some sites give no title in a flat list; the link's last part is a good stand-in."""
    t = (entry.get("title") or "").strip()
    if t:
        return t[:120]
    link = (entry.get("url") or entry.get("webpage_url") or "").strip()
    seg = link.rstrip("/").split("/")[-1].split("?")[0]
    seg = seg.replace("-", " ").replace("_", " ").strip()
    return seg[:120] or "بدون اسم"


def playlist_payload(url, info):
    entries = [e for e in (info.get("entries") or []) if e]
    if not entries:
        return {"ok": False, "error": "اللينك ده قائمة تشغيل فاضية."}
    title = info.get("title") or info.get("album") or "قائمة تشغيل"
    shown = entries[:max(1, PLAYLIST_MAX)]
    items = [{"title": _entry_title(e),
              "duration": human_time(e.get("duration")) if e.get("duration") else ""}
             for e in shown]
    qualities = [{"key": k, "label": lab, "size": "—", "approx": False}
                 for k, lab in PLAYLIST_QUALITIES]
    return {"ok": True, "is_playlist": True, "url": url, "title": title,
            "count": len(entries), "items": items, "limit": PLAYLIST_MAX,
            "truncated": len(entries) > len(items), "qualities": qualities}


@app.post("/api/info")
def api_info():
    data = request.get_json(silent=True) or {}
    try:
        url = clean_url(data.get("url"))
    except ValueError as exc:
        return jsonify({"ok": False, "error": str(exc)}), 400

    if is_youtube(url):
        return jsonify({"ok": False, "unsupported": True, "error": YT_MESSAGE}), 200

    flat = looks_playlist(url)
    cmd = ytdlp_cmd() + base_args()
    if flat:
        cmd += ["--flat-playlist", "--yes-playlist"]
    cmd += ["-J", url]
    try:
        proc = subprocess.run(
            cmd, capture_output=True, text=True, timeout=INFO_TIMEOUT, errors="replace"
        )
    except subprocess.TimeoutExpired:
        return jsonify({"ok": False, "error": "الموقع خد وقت طويل في الرد. جرّب تاني."}), 504

    if proc.returncode != 0 or not proc.stdout.strip():
        return jsonify({"ok": False, "error": arabic_error(proc.stderr or proc.stdout)}), 200

    try:
        info = json.loads(proc.stdout)
    except ValueError:
        return jsonify({"ok": False, "error": "مش عارف أقرا بيانات اللينك ده. جرّب لينك تاني."}), 200

    if info.get("_type") == "playlist":
        return jsonify(playlist_payload(url, info)), 200

    formats = info.get("formats") or []
    duration = info.get("duration") or 0

    heights = set()
    has_audio = False
    for f in formats:
        if f.get("vcodec") not in (None, "none") and f.get("height"):
            heights.add(int(f["height"]))
        if f.get("acodec") not in (None, "none"):
            has_audio = True

    # best audio-only stream, used when a video has to be merged with sound
    audio_only = [f for f in formats if f.get("vcodec") in (None, "none")
                  and f.get("acodec") not in (None, "none")]
    best_audio_size = max([fmt_size(f) for f in audio_only] or [0])

    qualities = []
    if heights:
        top = max(heights)
        top_txt, top_approx = size_text_for(formats, top, best_audio_size, duration)
        _u0 = getattr(g, "user", None) or {}
        _p0 = pro_ok(_u0.get("id"))
        best_label = f"أفضل جودة ({top}p)" if (_p0 or top <= FREE_MAX_HEIGHT) \
            else f"أفضل جودة ({FREE_MAX_HEIGHT}p)"
        qualities.append({"key": "0", "label": best_label,
                          "size": top_txt, "approx": top_approx})
        try:
            cap = int(store.get_setting("max_quality", "1080") or "1080")
        except Exception:  # noqa: BLE001
            cap = 1080
        _info_user = getattr(g, "user", None) or {}
        _info_pro = pro_ok(_info_user.get("id"))
        for h in (1080, 720, 480, 360):
            if top >= h and h <= cap:
                txt, approx = size_text_for(formats, h, best_audio_size, duration)
                item = {"key": str(h), "label": f"{h}p", "size": txt, "approx": approx}
                if h > FREE_MAX_HEIGHT and not _info_pro:
                    item["pro"] = True
                qualities.append(item)
    if has_audio:
        mp3 = 0
        try:
            mp3 = int(float(duration) * 192000 / 8) if duration else 0
        except (TypeError, ValueError):
            mp3 = 0
        qualities.append({"key": "audio", "label": "صوت MP3",
                          "size": human_size(mp3) if mp3 else "—",
                          "approx": bool(mp3)})
    if not qualities:
        best = max(formats, key=lambda f: fmt_size(f)) if formats else None
        qualities = [{"key": "0", "label": "أفضل جودة",
                      "size": human_size(fmt_size(best)) if best else "—",
                      "approx": bool(best and not best.get("filesize"))}]

    return jsonify({
        "ok": True,
        "title": info.get("title") or "",
        "thumbnail": info.get("thumbnail") or "",
        "duration": human_time(info.get("duration")),
        "uploader": info.get("uploader") or info.get("channel") or "",
        "extractor": (info.get("extractor_key") or info.get("extractor") or ""),
        "is_live": bool(info.get("is_live")),
        "max_height": max(heights) if heights else 0,
        "qualities": qualities,
        "url": url,
    })


def pause_job(job_id):
    with JOBS_LOCK:
        job = JOBS.get(job_id)
        if not job or job["status"] not in ("queued", "running"):
            return False
        job["pause_requested"] = True
        proc = job.get("proc")
        if job["status"] == "queued" and not proc:
            job["status"] = "paused"
            job["pause_requested"] = False
    if proc:
        try:
            proc.terminate()
        except Exception:  # noqa: BLE001
            pass
    return True


def resume_job(job_id):
    with JOBS_LOCK:
        job = JOBS.get(job_id)
        if not job or job["status"] != "paused":
            return False
        job["status"] = "queued"
        job["pause_requested"] = False
        job["error"] = ""
    threading.Thread(target=run_job, args=(job_id,), daemon=True).start()
    return True


def job_payload(job):
    return {"job_id": job["id"], "status": job["status"], "percent": job["percent"],
            "bytes": job.get("bytes", 0), "total_bytes": job.get("total_bytes", 0),
            "filename": job["filename"], "size": job.get("size", 0),
            "error": job["error"], "title": job.get("title") or "",
            "quality": job.get("quality") or "0",
            "kind": job.get("kind") or "video",
            "item": int(job.get("item") or 0),
            "items_total": int(job.get("items_total") or 0),
            "files": int(job.get("files") or 0)}


@app.get("/notifications")
def notifications_page():
    user = current_user()
    if not user:
        return redirect("/login")
    rows = []
    try:
        rows = store.notices_for(user["id"])
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("notices failed: %s", exc)
    for r in rows:
        r["when"] = str(r.get("created_at") or "")[:16].replace("T", " ")
        r["seen"] = bool(int(r.get("seen") or 0))
    unread = sum(1 for r in rows if not r["seen"])
    t = csrf_token()
    return csrf_page(render_template("notifications.html", app_name=APP_NAME, rows=rows,
                                     unread=unread, csrf=t), t)


@app.get("/api/notices/unread")
def api_notices_unread():
    user = getattr(g, "user", None) or {}
    try:
        n = store.notice_unread(user.get("id"))
    except Exception:  # noqa: BLE001
        n = 0
    return jsonify({"ok": True, "count": n})


@app.post("/api/notices/read")
def api_notices_read():
    data = request.get_json(silent=True) or {}
    user = getattr(g, "user", None) or {}
    try:
        if data.get("all"):
            store.notice_mark(user.get("id"))
        else:
            nid = int(data.get("id") or 0)
            if nid:
                store.notice_mark(user.get("id"), nid)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("notice mark failed: %s", exc)
        return jsonify({"ok": False}), 500
    return jsonify({"ok": True, "count": store.notice_unread(user.get("id"))})


@app.get("/api/push/key")
def api_push_key():
    _priv, pub = vapid_keys()
    return jsonify({"ok": bool(pub), "key": pub})


@app.post("/api/push/subscribe")
def api_push_subscribe():
    data = request.get_json(silent=True) or {}
    sub = data.get("subscription") or {}
    endpoint = (sub.get("endpoint") or "").strip()
    keys = sub.get("keys") or {}
    if not endpoint or not keys.get("p256dh") or not keys.get("auth"):
        return jsonify({"ok": False, "error": "الاشتراك مش كامل. جرّب تفعّل الإشعارات تاني."}), 400
    user = getattr(g, "user", None) or {}
    try:
        store.push_add(user.get("id"), endpoint, keys.get("p256dh"), keys.get("auth"),
                       request.headers.get("User-Agent", ""))
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("push subscribe failed: %s", exc)
        return jsonify({"ok": False, "error": "مش عارف أحفظ الاشتراك. جرّب تاني."}), 500
    return jsonify({"ok": True})


@app.post("/api/push/unsubscribe")
def api_push_unsubscribe():
    data = request.get_json(silent=True) or {}
    endpoint = (data.get("endpoint") or "").strip()
    if endpoint:
        store.push_drop(endpoint)
    return jsonify({"ok": True})


@app.post("/api/push/test")
def api_push_test():
    user = getattr(g, "user", None) or {}
    notify_done({"id": "test", "user_id": user.get("id"),
                 "filename": "دي تجربة — كده هتلاقي إشعار لما أي تحميل يخلص."})
    return jsonify({"ok": True})


@app.get("/api/jobs")
def api_jobs():
    user = getattr(g, "user", None) or {}
    uid = user.get("id")
    out = []
    with JOBS_LOCK:
        for job in JOBS.values():
            if job.get("user_id") and job.get("user_id") == uid:
                out.append(job_payload(job))
    out.sort(key=lambda j: j["job_id"], reverse=True)
    return jsonify({"ok": True, "jobs": out[:30]})


@app.post("/api/job/<job_id>/pause")
def api_job_pause(job_id):
    ok = pause_job(job_id)
    return jsonify({"ok": ok})


@app.post("/api/job/<job_id>/resume")
def api_job_resume(job_id):
    ok = resume_job(job_id)
    return jsonify({"ok": ok})


@app.post("/api/download")
def api_download():
    data = request.get_json(silent=True) or {}
    try:
        url = clean_url(data.get("url"))
    except ValueError as exc:
        return jsonify({"ok": False, "error": str(exc)}), 400

    if is_youtube(url):
        return jsonify({"ok": False, "unsupported": True, "error": YT_MESSAGE}), 200

    quality = str(data.get("quality") or "0")
    if quality not in ("0", "audio", "1080", "720", "480", "360", "240"):
        quality = "0"
    # the high qualities are part of Pro, and this is decided here, not in the page
    _me = getattr(g, "user", None) or {}
    _pro = pro_ok(_me.get("id"))
    if quality.isdigit() and int(quality) > FREE_MAX_HEIGHT and not _pro:
        return jsonify({"ok": False, "pro": True,
                        "error": "جودة %sp للمشتركين في Pro. جرّب %sp، أو اشترك من صفحة Pro."
                                 % (quality, FREE_MAX_HEIGHT)}), 403
    if quality == "0" and not _pro:
        quality = str(FREE_MAX_HEIGHT)

    kind = "playlist" if data.get("playlist") else "video"
    subs = bool(data.get("subs"))
    compress = bool(data.get("compress"))
    start = str(data.get("start") or "").strip()
    end = str(data.get("end") or "").strip()
    if not (TIME_RE.match(start) and TIME_RE.match(end)) or start >= end:
        start, end = "", ""

    user = getattr(g, "user", None) or {}
    gid = ""
    if not user:
        gid = guest_id() or secrets.token_urlsafe(18)
        if store.guest_left(gid) <= 0:
            return jsonify({"ok": False, "need_account": True,
                            "error": "خلصت التحميلتين المجانيين. اعمل حساب ببلاش (ثانيتين) وكمّل من غير حدود."}), 403
        with JOBS_LOCK:
            busy = any(j.get("guest") == gid and j["status"] in ("queued", "running", "paused")
                       for j in JOBS.values())
        if busy:
            return jsonify({"ok": False,
                            "error": "استنى التحميل اللي شغال يخلص الأول، وبعدها كمّل."}), 429

    cleanup_old()
    job_id = uuid.uuid4().hex[:12]
    job_dir = BASE_TMP / job_id
    job_dir.mkdir(parents=True, exist_ok=True)

    job = {
        "id": job_id,
        "url": url,
        "quality": quality,
        "kind": kind,
        "title": safe_name(data.get("title")),
        "user_id": (getattr(g, "user", None) or {}).get("id"),
        "host": host_of(url),
        "guest": gid,
        "subs": subs,
        "compress": compress,
        "start": start,
        "end": end,
        "dir": str(job_dir),
        "status": "queued",
        "percent": 0,
        "created": time.time(),
        "error": "",
        "filename": "",
        "path": "",
        "size": 0,
    }
    with JOBS_LOCK:
        JOBS[job_id] = job

    threading.Thread(target=run_job, args=(job_id,), daemon=True).start()
    resp = jsonify({"ok": True, "job_id": job_id,
                    "guest_left": store.guest_left(gid) if gid else 0})
    if gid:
        set_guest_cookie(resp, gid)
    return resp


@app.post("/api/sticker")
def api_sticker():
    """The audio sticker: same download pipeline, then one short Ogg/Opus cut."""
    data = request.get_json(silent=True) or {}
    try:
        url = clean_url(data.get("url"))
    except ValueError as exc:
        return jsonify({"ok": False, "error": str(exc)}), 400
    if is_youtube(url):
        return jsonify({"ok": False, "unsupported": True, "error": YT_MESSAGE}), 200

    start = str(data.get("start") or "").strip()
    end = str(data.get("end") or "").strip()
    s0, s1 = seconds_of(start), seconds_of(end)
    if start and s0 is None:
        return jsonify({"ok": False, "error": "وقت البداية مش مفهوم. اكتبه زي 0:15."}), 400
    if end and s1 is None:
        return jsonify({"ok": False, "error": "وقت النهاية مش مفهوم. اكتبه زي 0:40."}), 400
    if s1 is not None and s0 is not None and s1 <= s0:
        return jsonify({"ok": False, "error": "النهاية لازم تكون بعد البداية."}), 400
    length = (s1 - s0) if (s0 is not None and s1 is not None) else STICKER_MAX_SECONDS
    if length > STICKER_MAX_SECONDS:
        return jsonify({"ok": False, "too_long": True,
                        "error": "الستيكر الصوتي أقصاه %d ثانية. اختار مقطع أقصر من كده."
                                 % STICKER_MAX_SECONDS}), 400

    user = getattr(g, "user", None) or {}
    gid = ""
    if not user:
        gid = guest_id() or secrets.token_urlsafe(18)
        if store.guest_left(gid) <= 0:
            return jsonify({"ok": False, "need_account": True,
                            "error": "خلصت التحميلتين المجانيين. اعمل حساب ببلاش (ثانيتين) وكمّل من غير حدود."}), 403
        with JOBS_LOCK:
            busy = any(j.get("guest") == gid and j["status"] in ("queued", "running", "paused")
                       for j in JOBS.values())
        if busy:
            return jsonify({"ok": False,
                            "error": "استنى اللي شغال يخلص الأول، وبعدها كمّل."}), 429

    cleanup_old()
    job_id = uuid.uuid4().hex[:12]
    job_dir = BASE_TMP / job_id
    job_dir.mkdir(parents=True, exist_ok=True)
    job = {
        "id": job_id, "url": url, "quality": "sticker", "kind": "sticker",
        "title": safe_name(data.get("title")),
        "user_id": (getattr(g, "user", None) or {}).get("id"),
        "host": host_of(url), "guest": gid, "subs": False, "compress": False,
        "start": start, "end": end, "dir": str(job_dir),
        "status": "queued", "percent": 0, "created": time.time(),
        "error": "", "filename": "", "path": "", "size": 0,
    }
    with JOBS_LOCK:
        JOBS[job_id] = job
    threading.Thread(target=run_job, args=(job_id,), daemon=True).start()
    resp = jsonify({"ok": True, "job_id": job_id, "max_seconds": STICKER_MAX_SECONDS,
                    "guest_left": store.guest_left(gid) if gid else 0})
    if gid:
        set_guest_cookie(resp, gid)
    return resp


@app.get("/api/job/<job_id>")
def api_job(job_id):
    with JOBS_LOCK:
        job = JOBS.get(job_id)
        if not job:
            return jsonify({"ok": False, "error": "الطلب ده انتهى أو مش موجود. جرّب تحمّل تاني."}), 404
        payload = {
            "ok": True,
            "status": job["status"],
            "percent": job["percent"],
            "bytes": job.get("bytes", 0),
            "total_bytes": job.get("total_bytes", 0),
            "filename": job["filename"],
            "size": job.get("size", 0),
            "error": job["error"],
            "title": job.get("title") or "",
            "kind": job.get("kind") or "video",
            "item": int(job.get("item") or 0),
            "items_total": int(job.get("items_total") or 0),
            "files": int(job.get("files") or 0),
            "can_pause": job["status"] in ("queued", "running"),
            "can_resume": job["status"] == "paused",
        }
    return jsonify(payload)


@app.get("/api/file/<job_id>")
def api_file(job_id):
    with JOBS_LOCK:
        job = JOBS.get(job_id)
    if not job or job["status"] != "done" or not job.get("path"):
        return jsonify({"ok": False, "error": "الملف مش جاهز."}), 404
    path = Path(job["path"])
    if not path.is_file():
        return jsonify({"ok": False, "error": "الملف اتحذف. جرّب تحمّل تاني."}), 404
    return send_file(path, as_attachment=True, download_name=job["filename"], max_age=0)



# --------------------------------------------------------------------------- #
# JSON API for the native app (نزّلها)
#
# The HTML pages keep working exactly as they did; these routes hand the same
# data to the Android app. They reuse the site's own session cookie
# (sn_session) and its double-submit CSRF pair (the sn_csrf cookie plus the
# token), so no door here is weaker than a form: every POST needs both halves
# of the pair, and a password is only accepted on /api/login after that check.
# --------------------------------------------------------------------------- #
API_OPEN_PATHS = ("/api/csrf", "/api/login", "/api/logout", "/api/monabbeh/latest",
                   "/api/monabbeh/releases", "/api/scan/latest", "/api/zolma/latest",
                   "/updates/musiqa.json", "/download/privacy.json")


def api_body():
    """The request body as a plain dict: JSON when it parses, else form fields."""
    data = request.get_json(silent=True)
    if isinstance(data, dict):
        return data
    return request.form.to_dict() if request.form else {}


def api_csrf_ok(data=None):
    """The same rule as csrf_ok(), for a token carried in a header or JSON body."""
    if not isinstance(data, dict):
        data = api_body()
    sent = (request.headers.get("X-CSRF-Token") or "").strip()
    if not sent:
        sent = str(data.get("csrf") or "").strip()
    cookie = (request.cookies.get(CSRF_COOKIE) or "").strip()
    return bool(sent and cookie and hmac.compare_digest(sent, cookie))


def api_csrf_fail():
    return jsonify({"ok": False, "code": "csrf",
                    "error": "الصفحة قديمة، جرّب تاني."}), 400


def api_login_required():
    return jsonify({"ok": False, "code": "login",
                    "error": "لازم تعمل حساب أو تدخل الأول."}), 401


def api_csrf_response(payload, status=200):
    """A JSON reply that hands back (and refreshes) the sn_csrf cookie."""
    token = csrf_token()
    if isinstance(payload, dict):
        payload.setdefault("csrf", token)
    resp = make_response(jsonify(payload), status)
    resp.set_cookie(CSRF_COOKIE, token, max_age=60 * 60 * 6,
                    httponly=True, secure=True, samesite="Lax", path="/")
    return resp


def api_user(user):
    """The account fields the app shows; takes a current_user() dict or a users row."""
    return {
        "id": int(user.get("id") or 0),
        "username": user.get("username") or "",
        "is_admin": bool(int(user.get("is_admin") or 0)),
        "points": int(user.get("points") or 0),
        "invite_code": user.get("invite_code") or "",
        "theme": user.get("active_theme") or "",
        "plan": user.get("plan") or "",
        "plan_until": str(user.get("plan_until") or ""),
        "badge": int(user.get("badge") or 0),
    }


def api_file_row(row):
    folder_id = row.get("folder_id")
    return {
        "id": int(row.get("id") or 0),
        "title": row.get("title") or "",
        "url": row.get("url") or "",
        "quality": row.get("quality") or "",
        "kind": row.get("kind") or "mp4",
        "size": int(row.get("size") or 0),
        "size_txt": row.get("size_txt") or "—",
        "when": row.get("when") or "",
        "folder_id": int(folder_id) if folder_id not in (None, "") else None,
        "folder_name": row.get("folder_name") or "",
    }


def api_folder_row(row):
    return {"id": int(row.get("id") or 0), "name": row.get("name") or "",
            "count": int(row.get("n") or 0),
            "created_at": str(row.get("created_at") or "")}


def api_int(value, default=0):
    try:
        return int(str(value).strip())
    except (TypeError, ValueError):
        return default


@app.get("/api/csrf")
def api_csrf():
    """The CSRF half of the pair, for a client that has no page to read it from."""
    return api_csrf_response({"ok": True})


@app.post("/api/login")
def api_login():
    data = api_body()
    if not api_csrf_ok(data):
        return api_csrf_fail()
    username = str(data.get("username") or "").strip()
    password = str(data.get("password") or "")
    user = store.find_user(username) if ensure_db() else None
    if not user or not store.check_password(password, user["pw"]):
        return api_csrf_response({"ok": False, "code": "bad_login",
                                  "error": "الاسم أو الباسورد غلط."}, 401)
    if int(user.get("disabled") or 0):
        return api_csrf_response({"ok": False, "code": "disabled",
                                  "error": "الحساب ده متوقف. كلّم صاحب الموقع."}, 403)
    token = store.create_session(user["id"])
    full = store.user_by_id(user["id"]) or user
    resp = api_csrf_response({"ok": True, "user": api_user(full)})
    return set_session_cookie(resp, token)


@app.post("/api/logout")
def api_logout():
    if not api_csrf_ok():
        return api_csrf_fail()
    token = request.cookies.get(SESSION_COOKIE)
    if token:
        try:
            store.delete_session(token)
        except Exception:  # noqa: BLE001
            pass
    resp = api_csrf_response({"ok": True})
    resp.delete_cookie(SESSION_COOKIE, path="/")
    return resp


@app.get("/api/me")
def api_me():
    user = current_user()
    if not user:
        return api_login_required()
    return api_csrf_response({"ok": True, "user": api_user(user)})


@app.get("/api/files")
def api_files():
    user = current_user()
    if not user:
        return api_login_required()
    sort = (request.args.get("sort") or "date").strip()
    if sort not in ("date", "size", "name", "type"):
        sort = "date"
    folder = (request.args.get("folder") or "all").strip()
    items, folders = [], []
    try:
        items = store.history_for(user["id"], sort=sort, folder=folder)
        folders = store.folders_for(user["id"])
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("api files failed: %s", exc)
        return jsonify({"ok": False, "code": "db",
                        "error": "مش قادر أقرا الملفات دلوقتي. جرّب تاني."}), 503
    return api_csrf_response({
        "ok": True,
        "sort": sort,
        "folder": folder,
        "count": len(items),
        "total_size": sum(int(it.get("size") or 0) for it in items),
        "items": [api_file_row(it) for it in items],
        "folders": [api_folder_row(f) for f in folders],
    })


@app.get("/api/folders")
def api_folders():
    user = current_user()
    if not user:
        return api_login_required()
    try:
        folders = store.folders_for(user["id"])
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("api folders failed: %s", exc)
        return jsonify({"ok": False, "code": "db",
                        "error": "مش قادر أقرا المجلدات دلوقتي. جرّب تاني."}), 503
    return api_csrf_response({"ok": True, "folders": [api_folder_row(f) for f in folders]})


@app.post("/api/files/move")
def api_files_move():
    user = current_user()
    if not user:
        return api_login_required()
    data = api_body()
    if not api_csrf_ok(data):
        return api_csrf_fail()
    hid = api_int(data.get("history_id"), 0)
    if hid <= 0:
        return api_csrf_response({"ok": False, "code": "bad_request",
                                  "error": "الملف مش محدد."}, 400)
    folder_raw = str(data.get("folder_id") or "").strip()
    folder_id = "" if folder_raw in ("", "0", "none", "null") else api_int(folder_raw, -1)
    if folder_id == -1:
        return api_csrf_response({"ok": False, "code": "bad_request",
                                  "error": "المجلد مش محدد صح."}, 400)
    ok = False
    try:
        ok = store.move_history(user["id"], hid, folder_id)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("api move failed: %s", exc)
        return api_csrf_response({"ok": False, "code": "db",
                                  "error": "النقل ماحصلش. جرّب تاني."}, 503)
    if not ok:
        return api_csrf_response({"ok": False, "code": "no_folder",
                                  "error": "المجلد ده مش موجود."}, 404)
    return api_csrf_response({"ok": True, "history_id": hid,
                              "folder_id": folder_id or None})


@app.post("/api/files/folder")
def api_files_folder():
    user = current_user()
    if not user:
        return api_login_required()
    data = api_body()
    if not api_csrf_ok(data):
        return api_csrf_fail()
    name = str(data.get("name") or "").strip()[:40]
    if not name:
        return api_csrf_response({"ok": False, "code": "bad_request",
                                  "error": "اكتب اسم للمجلد."}, 400)
    try:
        fid = store.create_folder(user["id"], name)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("api folder create failed: %s", exc)
        return api_csrf_response({"ok": False, "code": "db",
                                  "error": "المجلد ماتعملش. جرّب تاني."}, 503)
    if not fid:
        return api_csrf_response({"ok": False, "code": "bad_request",
                                  "error": "اكتب اسم للمجلد."}, 400)
    return api_csrf_response({"ok": True, "folder": {"id": int(fid), "name": name}})


@app.post("/api/files/folder/delete")
def api_files_folder_delete():
    user = current_user()
    if not user:
        return api_login_required()
    data = api_body()
    if not api_csrf_ok(data):
        return api_csrf_fail()
    fid = api_int(data.get("folder_id"), 0)
    if fid <= 0:
        return api_csrf_response({"ok": False, "code": "bad_request",
                                  "error": "المجلد مش محدد."}, 400)
    try:
        store.delete_folder(user["id"], fid)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("api folder delete failed: %s", exc)
        return api_csrf_response({"ok": False, "code": "db",
                                  "error": "المجلد ماتحذفش. جرّب تاني."}, 503)
    return api_csrf_response({"ok": True, "folder_id": fid})


@app.post("/api/files/delete")
def api_files_delete():
    user = current_user()
    if not user:
        return api_login_required()
    data = api_body()
    if not api_csrf_ok(data):
        return api_csrf_fail()
    hid = api_int(data.get("history_id"), 0)
    if hid <= 0:
        return api_csrf_response({"ok": False, "code": "bad_request",
                                  "error": "الملف مش محدد."}, 400)
    try:
        ok = store.delete_history(user["id"], hid)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("api file delete failed: %s", exc)
        return api_csrf_response({"ok": False, "code": "db",
                                  "error": "الملف ماتحذفش. جرّب تاني."}, 503)
    if not ok:
        return api_csrf_response({"ok": False, "code": "not_found",
                                  "error": "الملف ده مش موجود عندك."}, 404)
    return api_csrf_response({"ok": True, "history_id": hid})


@app.get("/api/history")
def api_history():
    user = current_user()
    if not user:
        return api_login_required()
    rows, ledger, pending = [], [], None
    try:
        rows = store.history_for(user["id"])
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("api history downloads failed: %s", exc)
    invite = {"code": "", "points": int(user.get("points") or 0), "invited": 0,
              "active_theme": ""}
    try:
        invite = store.invite_summary(user["id"])
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("api invite summary failed: %s", exc)
    try:
        ledger = store.ledger_for(user["id"], 20)
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("api ledger failed: %s", exc)
    try:
        pending = store.pending_withdrawal(user["id"])
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("api pending withdrawal failed: %s", exc)
    code = invite.get("code") or ""
    return api_csrf_response({
        "ok": True,
        "user": api_user(user),
        "points": {
            "total": int(invite.get("points") or 0),
            "egp": "%g" % store.points_to_egp(invite.get("points") or 0),
            "per_invite": store.invite_points(),
            "invited": int(invite.get("invited") or 0),
            "code": code,
            "link": "%s/signup?ref=%s" % (request.host_url.rstrip("/"), code),
            "look": theme_for(user)["name"],
        },
        "history": [{
            "title": r.get("title") or "",
            "url": r.get("url") or "",
            "size_h": human_size(int(r.get("size") or 0)) if int(r.get("size") or 0) else "—",
            "when": str(r.get("created_at") or "")[:10],
        } for r in rows],
        "ledger": [{
            "delta": int(l.get("delta") or 0),
            "reason": l.get("reason") or "",
            "balance_after": int(l.get("balance_after") or 0),
            "when": str(l.get("created_at") or "")[:16].replace("T", " "),
        } for l in ledger],
        "pending_withdrawal": ({
            "points": int(pending.get("points") or 0),
            "egp": "%g" % float(pending.get("egp") or 0),
            "method": pending.get("method") or "",
            "status": pending.get("status") or "",
            "created_at": str(pending.get("created_at") or ""),
        } if pending else None),
    })


# --------------------------------------------------------------------------- #
# the native app's own update channel
#
# The old WebView APK and the native app are two different downloads with two
# different version numbers, so they must not share one record: /api/version
# keeps answering exactly as before for the WebView app, and this route reports
# the native one. Like /api/version it never needs an account and is never cached.
# --------------------------------------------------------------------------- #
NATIVE_APK_NAME = (os.environ.get("NATIVE_APK_NAME") or "nzilha-native.apk").strip()
NATIVE_APK_LATEST = (os.environ.get("NATIVE_APK_LATEST") or "nzilha-1.3.1.apk").strip()
NATIVE_VERSION_DEFAULTS = {
    "native_version_code": "1",
    "native_version_name": "1.0.0",
    "native_changelog": "",
    "native_forced": "0",
    "native_apk_sha256": "",
}


def native_version_info():
    """What the native app compares itself against."""
    out = {}
    for key, default in NATIVE_VERSION_DEFAULTS.items():
        try:
            out[key] = store.get_setting(key, default) or default
        except Exception:  # noqa: BLE001
            out[key] = default
    try:
        code = int(str(out["native_version_code"]).strip() or 1)
    except ValueError:
        code = 1
    return {
        "ok": True,
        "code": code,
        "name": str(out["native_version_name"]),
        "changelog": str(out["native_changelog"]),
        "forced": str(out["native_forced"]).strip() == "1",
        "apk_url": mirror_apk(NATIVE_APK_LATEST),
        "sha256": str(out["native_apk_sha256"]).strip(),
    }


@app.get("/api/app/version")
def api_app_version():
    """Read-only, no login: the native app's update check."""
    resp = jsonify(native_version_info())
    resp.headers["Cache-Control"] = "no-store"
    return resp


# --------------------------------------------------------------------------- #
# opens of the Monabbeh app
#
# The app posts a random install id on every launch. We store a one-way hash of
# it and nothing else, then count opens and distinct installs. No account, no
# phone number, no IP, no version string: there is nothing here to identify a
# person, and the endpoint never writes anything but those counts.
# --------------------------------------------------------------------------- #
OPEN_ID_KEYS = ("device_id", "deviceId", "device", "dev_id", "devId", "dev",
                "install_id", "installId", "uuid", "id")


def _open_device_id():
    """Whatever the app calls it, take the first id we can find."""
    data = {}
    try:
        data = request.get_json(silent=True) or {}
    except Exception:  # noqa: BLE001 - a broken body is just no id
        data = {}
    if not isinstance(data, dict):
        data = {}
    for key in OPEN_ID_KEYS:
        for source in (data.get(key), request.form.get(key), request.args.get(key)):
            if source:
                return str(source).strip()[:128]
    raw = ""
    try:
        raw = (request.get_data(as_text=True) or "").strip()
    except Exception:  # noqa: BLE001
        raw = ""
    if raw and len(raw) <= 128 and "=" not in raw and "{" not in raw:
        return raw
    return ""


@app.post("/api/open")
def api_app_open():
    """One ping per launch. Answers fast, never fails the app."""
    raw = _open_device_id()
    counted = False
    if raw and ensure_db():
        try:
            counted = store.record_app_open(store.open_hash(raw))
        except Exception as exc:  # noqa: BLE001 - never break the app for a counter
            app.logger.warning("app open failed: %s", exc)
    resp = jsonify({"ok": True, "counted": bool(counted)})
    resp.headers["Cache-Control"] = "no-store"
    return resp


@app.get("/download/" + NATIVE_APK_NAME)
def native_apk_download():
    """The native APK itself. Drop the file in static/app/ under this name."""
    return send_from_directory(str(Path(app.static_folder) / "app"), NATIVE_APK_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=NATIVE_APK_NAME)


SCAN_APK_1029_NAME = "scan-1.0.29.apk"


@app.get("/download/" + SCAN_APK_1029_NAME)
def scan_apk_1029_download():
    """Card scanner 1.0.29. 1.0.28, 1.0.27, 1.0.24, 1.0.23 and 1.0.22 keep their links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1029_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1029_NAME)


SCAN_APK_1030_NAME = "scan-1.0.30.apk"


@app.get("/download/" + SCAN_APK_1030_NAME)
def scan_apk_1030_download():
    """Card scanner 1.0.30. Older builds keep their links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1030_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1030_NAME)


SCAN_APK_1031_NAME = "scan-1.0.31.apk"


@app.get("/download/" + SCAN_APK_1031_NAME)
def scan_apk_1031_download():
    """Card scanner 1.0.31. Older builds keep their links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1031_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1031_NAME)


SCAN_APK_1032_NAME = "scan-1.0.32.apk"


@app.get("/download/" + SCAN_APK_1032_NAME)
def scan_apk_1032_download():
    """Card scanner 1.0.32. 1.0.29, 1.0.30 and 1.0.31 keep their links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1032_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1032_NAME)


SCAN_APK_1033_NAME = "scan-1.0.33.apk"


@app.get("/download/" + SCAN_APK_1033_NAME)
def scan_apk_1033_download():
    """Card scanner 1.0.33. 1.0.29, 1.0.30, 1.0.31 and 1.0.32 keep their links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1033_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1033_NAME)


SCAN_APK_1034_NAME = "scan-1.0.34.apk"


@app.get("/download/" + SCAN_APK_1034_NAME)
def scan_apk_1034_download():
    """Card scanner 1.0.34. The older builds keep their own links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1034_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1034_NAME)


SCAN_APK_1035_NAME = "scan-1.0.35.apk"


@app.get("/download/" + SCAN_APK_1035_NAME)
def scan_apk_1035_download():
    """Card scanner 1.0.35. The older builds keep their own links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1035_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1035_NAME)


SCAN_APK_1036_NAME = "scan-1.0.36.apk"


@app.get("/download/" + SCAN_APK_1036_NAME)
def scan_apk_1036_download():
    """Card scanner 1.0.36. The older builds keep their own links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1036_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1036_NAME)


SCAN_APK_1037_NAME = "scan-1.0.37.apk"


@app.get("/download/" + SCAN_APK_1037_NAME)
def scan_apk_1037_download():
    """Card scanner 1.0.37. The older builds keep their own links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1037_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1037_NAME)


SCAN_APK_1038_NAME = "scan-1.0.38.apk"


@app.get("/download/" + SCAN_APK_1038_NAME)
def scan_apk_1038_download():
    """Card scanner 1.0.38. The older builds keep their own links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1038_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1038_NAME)


SCAN_APK_1039_NAME = "scan-1.0.39.apk"


@app.get("/download/" + SCAN_APK_1039_NAME)
def scan_apk_1039_download():
    """Card scanner 1.0.39. The older builds keep their own links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1039_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1039_NAME)


SCAN_APK_1040_NAME = "scan-1.0.40.apk"


@app.get("/download/" + SCAN_APK_1040_NAME)
def scan_apk_1040_download():
    """Card scanner 1.0.40. The older builds keep their own links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1040_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1040_NAME)


SCAN_APK_1041_NAME = "scan-1.0.41.apk"


@app.get("/download/" + SCAN_APK_1041_NAME)
def scan_apk_1041_download():
    """Card scanner 1.0.41. The older builds keep their own links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1041_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1041_NAME)


SCAN_APK_1042_NAME = "scan-1.0.42.apk"


@app.get("/download/" + SCAN_APK_1042_NAME)
def scan_apk_1042_download():
    """Card scanner 1.0.42. The older builds keep their own links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1042_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1042_NAME)


SCAN_APK_1043_NAME = "scan-1.0.43.apk"


@app.get("/download/" + SCAN_APK_1043_NAME)
def scan_apk_1043_download():
    """Card scanner 1.0.43. The older builds keep their own links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1043_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1043_NAME)


SCAN_APK_1044_NAME = "scan-1.0.44.apk"


@app.get("/download/" + SCAN_APK_1044_NAME)
def scan_apk_1044_download():
    """Card scanner 1.0.44. The older builds keep their own links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1044_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1044_NAME)


SCAN_APK_1045_NAME = "scan-1.0.45.apk"


@app.get("/download/" + SCAN_APK_1045_NAME)
def scan_apk_1045_download():
    """Card scanner 1.0.45. The older builds keep their own links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1045_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1045_NAME)


SCAN_APK_1046_NAME = "scan-1.0.46.apk"


@app.get("/download/" + SCAN_APK_1046_NAME)
def scan_apk_1046_download():
    """Card scanner 1.0.46. The older builds keep their own links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1046_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1046_NAME)


SCAN_APK_1047_NAME = "scan-1.0.47.apk"


@app.get("/download/" + SCAN_APK_1047_NAME)
def scan_apk_1047_download():
    """Card scanner 1.0.47. The older builds keep their own links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1047_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1047_NAME)


SCAN_APK_1048_NAME = "scan-1.0.48.apk"


@app.get("/download/" + SCAN_APK_1048_NAME)
def scan_apk_1048_download():
    """Card scanner 1.0.48. The older builds keep their own links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1048_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1048_NAME)


SCAN_APK_1049_NAME = "scan-1.0.49.apk"


@app.get("/download/" + SCAN_APK_1049_NAME)
def scan_apk_1049_download():
    """Card scanner 1.0.49. The older builds keep their own links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1049_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1049_NAME)


SCAN_APK_1050_NAME = "scan-1.0.50.apk"


@app.get("/download/" + SCAN_APK_1050_NAME)
def scan_apk_1050_download():
    """Card scanner 1.0.50. The older builds keep their own links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1050_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1050_NAME)


SCAN_APK_1051_NAME = "scan-1.0.51.apk"


@app.get("/download/" + SCAN_APK_1051_NAME)
def scan_apk_1051_download():
    """Card scanner 1.0.51. The older builds keep their own links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1051_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1051_NAME)


SCAN_APK_1052_NAME = "scan-1.0.52.apk"


@app.get("/download/" + SCAN_APK_1052_NAME)
def scan_apk_1052_download():
    """Card scanner 1.0.52. The older builds keep their own links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1052_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1052_NAME)


SCAN_APK_1053_NAME = "scan-1.0.53.apk"


@app.get("/download/" + SCAN_APK_1053_NAME)
def scan_apk_1053_download():
    """Card scanner 1.0.53. The older builds keep their own links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1053_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1053_NAME)


SCAN_APK_1054_NAME = "scan-1.0.54.apk"


@app.get("/download/" + SCAN_APK_1054_NAME)
def scan_apk_1054_download():
    """Card scanner 1.0.54. The older builds keep their own links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1054_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1054_NAME)


SCAN_APK_1056_NAME = "scan-1.0.56.apk"


@app.get("/download/" + SCAN_APK_1056_NAME)
def scan_apk_1056_download():
    """Card scanner 1.0.56. The older builds keep their own links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1056_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1056_NAME)


SCAN_APK_1059_NAME = "scan-1.0.59.apk"


@app.get("/download/" + SCAN_APK_1059_NAME)
def scan_apk_1059_download():
    """Card scanner 1.0.59. The older builds keep their own links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1059_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1059_NAME)


@app.get("/download/idscan-1.0.17.apk")
def scan_apk_1017_alias():
    """Old idscan link name; serves the newest build."""
    return send_from_directory(str(Path(app.static_folder) / "app"), SCAN_APK_1059_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=SCAN_APK_1059_NAME)


MONABBEH_APK_322_NAME = "monabbeh-3.2.2.apk"


@app.get("/download/" + MONABBEH_APK_322_NAME)
def monabbeh_apk_322_download():
    """The 3.2.2 build. 3.2.1 and 3.1.0 keep their own links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), MONABBEH_APK_322_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=MONABBEH_APK_322_NAME)


MONABBEH_APK_321_NAME = "monabbeh-3.2.1.apk"


@app.get("/download/" + MONABBEH_APK_321_NAME)
def monabbeh_apk_321_download():
    """The 3.2.1 build. 3.1.0 keeps its own link."""
    return send_from_directory(str(Path(app.static_folder) / "app"), MONABBEH_APK_321_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=MONABBEH_APK_321_NAME)


# --------------------------------------------------------------------------- #
# monabbeh releases uploaded from the admin page
#
# The APK bytes live in the database (table monabbeh_releases), not on disk:
# the container filesystem is wiped on every deploy, so a file dropped into
# static/app at runtime would disappear. The admin page is the only writer.
# --------------------------------------------------------------------------- #
MONABBEH_APK_MAX_BYTES = 60 * 1024 * 1024
MONABBEH_VERSION_RE = re.compile(r"^[0-9][0-9A-Za-z._-]{0,31}$")
# the only app and the only signing key this page may publish
MONABBEH_PACKAGE = "com.saeed.monabbeh"
APKSIGNER_BIN = os.environ.get("APKSIGNER_BIN") or "/opt/android/apksigner"
MONABBEH_CERT_SHA256 = ("4b62ecfd765960fb0e10aaed882df8a3d53c6ebc6410ee61"
                        "c3d616ce7fcad911")


def apksigner_available():
    return bool(os.path.isfile(APKSIGNER_BIN) and os.access(APKSIGNER_BIN, os.X_OK))


def apksigner_verify(raw):
    """Run the official Android verifier on one APK.

    Returns (status, signer_sha256, detail) where status is
    'ok' (signature valid), 'bad' (rejected) or 'unavailable' (no java/apksigner).
    """
    if not apksigner_available():
        return "unavailable", None, "apksigner not installed"
    tmp = None
    try:
        fd, tmp = tempfile.mkstemp(suffix=".apk")
        with os.fdopen(fd, "wb") as fh:
            fh.write(raw)
        proc = subprocess.run([APKSIGNER_BIN, "verify", "--print-certs", tmp],
                              capture_output=True, timeout=120)
        out = (proc.stdout or b"").decode("utf-8", "replace")
        err = (proc.stderr or b"").decode("utf-8", "replace")
        if proc.returncode != 0:
            return "bad", None, (err or out).strip()[:300]
        found = re.search(r"certificate SHA-256 digest:\s*([0-9a-fA-F]{64})", out)
        if not found:
            return "bad", None, "no signer digest in apksigner output"
        return "ok", found.group(1).lower(), ""
    except subprocess.TimeoutExpired:
        return "bad", None, "apksigner timed out"
    except Exception as exc:  # noqa: BLE001 - a missing JRE shows up here
        return "unavailable", None, type(exc).__name__
    finally:
        if tmp:
            try:
                os.unlink(tmp)
            except OSError:
                pass


def monabbeh_release_url(version):
    """Where to download a release: the mirror when it is published there.

    Releases uploaded from the admin page live in the database and reach the
    mirror on the next sync run, so until the file is in static/app the site's
    own route is the only working link.
    """
    name = "monabbeh-%s.apk" % version
    if apk_shipped(name):
        return mirror_apk(name)
    base = (request.host_url or "https://saeed-net.onrender.com/").rstrip("/")
    return "%s/download/%s" % (base, name)


@app.get("/admin/monabbeh")
@admin_required
def admin_monabbeh():
    rows = []
    try:
        rows = store.monabbeh_releases(40)
    except Exception as exc:  # noqa: BLE001 - the page must still render
        app.logger.warning("monabbeh list failed: %s", exc)
    for r in rows:
        r["when"] = str(r.get("created_at") or "")[:16].replace("T", " ")
        r["mb"] = "%.1f" % (int(r.get("bytes") or 0) / 1048576.0)
        r["url"] = "/download/monabbeh-%s.apk" % r.get("version")
    latest = rows[0] if rows else None
    t = csrf_token()
    return csrf_page(render_template("admin_monabbeh.html", app_name=APP_NAME, rows=rows,
                                     mirror_base=APK_MIRROR_BASE,
                                     latest=latest, me=g.user, csrf=t,
                                     msg=request.args.get("msg") or "",
                                     saved_version=(request.args.get("v") or "").strip(),
                                     version_diff=(request.args.get("diff") == "1"),
                                     verifier=("apksigner" if apksigner_available() else "internal")), t)


@app.post("/admin/monabbeh")
@admin_required
def admin_monabbeh_upload():
    if not csrf_ok():
        return redirect("/admin/monabbeh?msg=csrf")
    typed_version = (request.form.get("version") or "").strip().lstrip("vV")
    notes = (request.form.get("notes") or "").strip()[:500]
    up = request.files.get("apk")
    if not up or not up.filename:
        return redirect("/admin/monabbeh?msg=file")
    raw = up.read(MONABBEH_APK_MAX_BYTES + 1)
    if not raw:
        return redirect("/admin/monabbeh?msg=file")
    if len(raw) > MONABBEH_APK_MAX_BYTES:
        return redirect("/admin/monabbeh?msg=big")
    # the file decides: right app, right key, and its own version number
    try:
        info = apkcheck.inspect(raw)
    except apkcheck.ApkError:
        return redirect("/admin/monabbeh?msg=badapk")
    except Exception as exc:  # noqa: BLE001 - a weird zip must not 500 the page
        app.logger.warning("apk inspect failed: %s", type(exc).__name__)
        return redirect("/admin/monabbeh?msg=badapk")
    if (info.get("package") or "") != MONABBEH_PACKAGE:
        return redirect("/admin/monabbeh?msg=wrongapp")
    # the signature itself: apksigner is the judge, the built-in verifier backs it up
    status, signer, detail = apksigner_verify(raw)
    if status == "bad":
        app.logger.warning("apksigner rejected an upload: %s", detail)
        return redirect("/admin/monabbeh?msg=tampered")
    if status == "unavailable":
        app.logger.warning("apksigner unavailable (%s); using the built-in verifier", detail)
        try:
            sig_ok, sig_reason, signer = apkcheck.verify_signature(raw)
        except Exception as exc:  # noqa: BLE001 - a weird file must not 500 the page
            app.logger.warning("apk verify failed: %s", type(exc).__name__)
            sig_ok, sig_reason, signer = False, "badblock", None
        if not sig_ok:
            if sig_reason in ("badsig", "baddigest", "badblock", "badcert"):
                return redirect("/admin/monabbeh?msg=tampered")
            return redirect("/admin/monabbeh?msg=nosig")
    if (signer or "") != MONABBEH_CERT_SHA256:
        return redirect("/admin/monabbeh?msg=wrongkey")
    apk_version = str(info.get("version_name") or info.get("version_code") or "").strip()
    if not MONABBEH_VERSION_RE.match(apk_version):
        return redirect("/admin/monabbeh?msg=version")
    filename = "monabbeh-%s.apk" % apk_version
    digest = hashlib.sha256(raw).hexdigest()
    try:
        store.monabbeh_save_release(apk_version, notes, filename, digest, raw,
                                    (g.user or {}).get("id"),
                                    version_code=info.get("version_code"))
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("monabbeh save failed: %s", exc)
        return redirect("/admin/monabbeh?msg=error")
    extra = "&diff=1" if (typed_version and typed_version != apk_version) else ""
    return redirect("/admin/monabbeh?msg=saved&v=" + quote(apk_version, safe="") + extra)


@app.post("/admin/monabbeh/delete")
@admin_required
def admin_monabbeh_delete():
    if not csrf_ok():
        return redirect("/admin/monabbeh?msg=csrf")
    version = (request.form.get("version") or "").strip()
    if version and MONABBEH_VERSION_RE.match(version):
        try:
            store.monabbeh_delete_release(version)
        except Exception as exc:  # noqa: BLE001
            app.logger.warning("monabbeh delete failed: %s", exc)
            return redirect("/admin/monabbeh?msg=error")
    return redirect("/admin/monabbeh?msg=deleted")


@app.get("/download/monabbeh-<version>.apk")
def monabbeh_version_download(version):
    """Serve an uploaded release, else fall back to a build shipped in static/app."""
    if MONABBEH_VERSION_RE.match(version or ""):
        row = None
        try:
            row = store.monabbeh_release(version)
        except Exception as exc:  # noqa: BLE001 - fall through to static
            app.logger.warning("monabbeh release read failed: %s", exc)
        if row and row.get("data") is not None:
            blob = row["data"]
            if isinstance(blob, memoryview):
                blob = bytes(blob)
            elif not isinstance(blob, (bytes, bytearray)):
                blob = bytes(blob)
            resp = send_file(io.BytesIO(blob),
                             mimetype="application/vnd.android.package-archive",
                             as_attachment=True,
                             download_name=row.get("filename") or ("monabbeh-%s.apk" % version))
            resp.headers["Cache-Control"] = "public, max-age=300"
            return resp
    name = "monabbeh-%s.apk" % version
    folder = Path(app.static_folder) / "app"
    if MONABBEH_VERSION_RE.match(version or "") and (folder / name).is_file():
        return send_from_directory(str(folder), name,
                                   mimetype="application/vnd.android.package-archive",
                                   as_attachment=True, download_name=name)
    abort(404)


def monabbeh_static_latest():
    """The newest monabbeh build shipped in static/app, or None.

    Releases uploaded from the admin page live in the database; builds shipped
    with the site live in static/app. The newest of the two is the real latest,
    whichever way it arrived.
    """
    best = None
    folder = Path(app.static_folder) / "app"
    for path in folder.glob("monabbeh-*.apk"):
        try:
            info = apkcheck.manifest_from_apk_path(path)
        except apkcheck.ApkError:
            continue
        if info.get("package") not in (None, MONABBEH_PACKAGE):
            continue
        code = info.get("version_code")
        if not isinstance(code, int):
            continue
        if best is None or code > best["version_code"]:
            best = {"version": (info.get("version_name") or "").strip(),
                    "version_code": code,
                    "file": path.name}
    return best


@app.get("/api/monabbeh/latest")
def monabbeh_latest_api():
    row = None
    try:
        row = store.monabbeh_latest()
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("monabbeh latest failed: %s", exc)
    version = (row or {}).get("version") or ""
    notes = (row or {}).get("notes") or ""
    try:
        row_code = int((row or {}).get("version_code") or 0)
    except (TypeError, ValueError):
        row_code = 0
    static = monabbeh_static_latest()
    if static and static["version_code"] > row_code:
        version = static["version"]
        notes = ""
    if not version:
        resp = jsonify({"version": "", "url": "", "notes": ""})
        resp.status_code = 404
        resp.headers["Cache-Control"] = "no-store"
        return resp
    payload = jsonify({"version": version,
                       "url": monabbeh_release_url(version),
                       "notes": notes})
    payload.headers["Cache-Control"] = "no-store"
    return payload


@app.get("/api/scan/latest")
def api_scan_latest():
    """The card scanner's update check.

    The same JSON is published as a static file on the Pages mirror, which
    never sleeps; this route is the fallback for when that is unreachable.
    The numbers come from the newest scan APK in static/app, so they cannot
    drift from the file people actually download.
    """
    try:
        payload = scanfeed.feed()
    except Exception as exc:  # noqa: BLE001 - an empty answer beats a 500
        app.logger.warning("scan feed failed: %s", exc)
        payload = None
    if not payload:
        resp = app.response_class('{"versionCode":0,"versionName":"","url":"","notes":""}',
                                  status=404, mimetype="application/json")
    else:
        resp = app.response_class(json.dumps(payload, ensure_ascii=False),
                                  status=200, mimetype="application/json")
    resp.headers["Cache-Control"] = "no-store"
    resp.headers["Access-Control-Allow-Origin"] = "*"
    resp.headers["Access-Control-Allow-Methods"] = "GET, OPTIONS"
    return resp


@app.get("/download/privacy.json")
def privacy_update_json():
    """«خصوصية الشاشة»'s update check — the same JSON the Pages mirror publishes."""
    try:
        payload = scanfeed.feed("privacy")
    except Exception as exc:  # noqa: BLE001 - an empty answer beats a 500
        app.logger.warning("privacy feed failed: %s", exc)
        payload = None
    if not payload:
        resp = app.response_class('{"versionCode":0,"versionName":"","url":""}',
                                  status=404, mimetype="application/json")
    else:
        resp = app.response_class(json.dumps(payload, ensure_ascii=False),
                                  status=200, mimetype="application/json")
    resp.headers["Cache-Control"] = "no-store"
    resp.headers["Access-Control-Allow-Origin"] = "*"
    resp.headers["Access-Control-Allow-Methods"] = "GET, OPTIONS"
    return resp


@app.get("/updates/musiqa.json")
def musiqa_update_json():
    """«موسيقى»'s update check — the same JSON the Pages mirror publishes."""
    try:
        payload = scanfeed.feed("musiqa")
    except Exception as exc:  # noqa: BLE001 - an empty answer beats a 500
        app.logger.warning("musiqa feed failed: %s", exc)
        payload = None
    if not payload:
        resp = app.response_class('{"versionCode":0,"versionName":"","url":"","notes":""}',
                                  status=404, mimetype="application/json")
    else:
        resp = app.response_class(json.dumps(payload, ensure_ascii=False),
                                  status=200, mimetype="application/json")
    resp.headers["Cache-Control"] = "no-store"
    resp.headers["Access-Control-Allow-Origin"] = "*"
    resp.headers["Access-Control-Allow-Methods"] = "GET, OPTIONS"
    return resp


@app.get("/api/zolma/latest")
def api_zolma_latest():
    """ظُلمة's update check — the same JSON the Pages mirror publishes."""
    try:
        payload = scanfeed.feed("zolma")
    except Exception as exc:  # noqa: BLE001 - an empty answer beats a 500
        app.logger.warning("zolma feed failed: %s", exc)
        payload = None
    if not payload:
        resp = app.response_class('{"versionCode":0,"versionName":"","url":"","notes":""}',
                                  status=404, mimetype="application/json")
    else:
        resp = app.response_class(json.dumps(payload, ensure_ascii=False),
                                  status=200, mimetype="application/json")
    resp.headers["Cache-Control"] = "no-store"
    resp.headers["Access-Control-Allow-Origin"] = "*"
    resp.headers["Access-Control-Allow-Methods"] = "GET, OPTIONS"
    return resp


@app.get("/api/monabbeh/releases")
def monabbeh_releases_api():
    """Every published release, newest first, with the hash of each file.

    The GitHub Actions mirror (apk-mirror-sync.yml) reads this list and copies
    any version it does not have yet into static/app, so a build published from
    /admin/monabbeh reaches the Pages mirror without anyone touching the repo.
    """
    rows = []
    try:
        rows = store.monabbeh_releases(100)
    except Exception as exc:  # noqa: BLE001 - an empty list is a valid answer
        app.logger.warning("monabbeh releases failed: %s", exc)
    out = []
    for row in rows or []:
        version = row.get("version") or ""
        if not MONABBEH_VERSION_RE.match(version):
            continue
        out.append({"version": version,
                    "version_code": row.get("version_code"),
                    "url": monabbeh_release_url(version),
                    "sha256": row.get("sha256") or "",
                    "bytes": row.get("bytes"),
                    "notes": row.get("notes") or ""})
    payload = jsonify({"count": len(out), "releases": out})
    payload.headers["Cache-Control"] = "no-store"
    return payload


KORA_APK_100_NAME = "kora-1.0.0.apk"


@app.get("/download/" + KORA_APK_100_NAME)
def kora_apk_100_download():
    """Kora 1.0.0."""
    return send_from_directory(str(Path(app.static_folder) / "app"), KORA_APK_100_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=KORA_APK_100_NAME)


NZILHA_APK_131_NAME = "nzilha-1.3.1.apk"


@app.get("/download/" + NZILHA_APK_131_NAME)
def nzilha_apk_131_download():
    """The 1.3.1 native build. 1.3.0 keeps its own link at /download/nzilha-native.apk."""
    return send_from_directory(str(Path(app.static_folder) / "app"), NZILHA_APK_131_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=NZILHA_APK_131_NAME)


MONABBEH_APK_NAME = "monabbeh-2.1.apk"


@app.get("/download/" + MONABBEH_APK_NAME)
def monabbeh_apk_download():
    """A separate APK hosted for its owner. Same static/app/ folder, same headers."""
    return send_from_directory(str(Path(app.static_folder) / "app"), MONABBEH_APK_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=MONABBEH_APK_NAME)


MONABBEH_APK_22_NAME = "monabbeh-2.2.apk"


@app.get("/download/" + MONABBEH_APK_22_NAME)
def monabbeh_apk_22_download():
    """The 2.2 build of the same app. Same folder and headers; 2.1 keeps its own link."""
    return send_from_directory(str(Path(app.static_folder) / "app"), MONABBEH_APK_22_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=MONABBEH_APK_22_NAME)


MONABBEH_APK_23_NAME = "monabbeh-2.3.apk"


@app.get("/download/" + MONABBEH_APK_23_NAME)
def monabbeh_apk_23_download():
    """The 2.3 build of the same app. Same folder and headers; 2.1 and 2.2 keep their links."""
    return send_from_directory(str(Path(app.static_folder) / "app"), MONABBEH_APK_23_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=MONABBEH_APK_23_NAME)


MONABBEH_APK_24_NAME = "monabbeh-2.4.apk"


@app.get("/download/" + MONABBEH_APK_24_NAME)
def monabbeh_apk_24_download():
    """The 2.4 build of the same app. Same folder and headers; the older links keep working."""
    return send_from_directory(str(Path(app.static_folder) / "app"), MONABBEH_APK_24_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=MONABBEH_APK_24_NAME)


MONABBEH_APK_25_NAME = "monabbeh-2.5.apk"


@app.get("/download/" + MONABBEH_APK_25_NAME)
def monabbeh_apk_25_download():
    """The 2.5 build of the same app. Same folder and headers; the older links keep working."""
    return send_from_directory(str(Path(app.static_folder) / "app"), MONABBEH_APK_25_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=MONABBEH_APK_25_NAME)


MONABBEH_APK_26_NAME = "monabbeh-2.6.apk"


@app.get("/download/" + MONABBEH_APK_26_NAME)
def monabbeh_apk_26_download():
    """The 2.6 build of the same app. Same folder and headers; the older links keep working."""
    return send_from_directory(str(Path(app.static_folder) / "app"), MONABBEH_APK_26_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=MONABBEH_APK_26_NAME)


MONABBEH_APK_27_NAME = "monabbeh-2.7.apk"


@app.get("/download/" + MONABBEH_APK_27_NAME)
def monabbeh_apk_27_download():
    """The 2.7 build of the same app. Same folder and headers; the older links keep working."""
    return send_from_directory(str(Path(app.static_folder) / "app"), MONABBEH_APK_27_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=MONABBEH_APK_27_NAME)


MONABBEH_APK_300A1_NAME = "monabbeh-3.0.0-alpha1.apk"


@app.get("/download/" + MONABBEH_APK_300A1_NAME)
def monabbeh_apk_300a1_download():
    """The 3.0.0-alpha1 build of the same app. Same folder and headers; the older links keep working."""
    return send_from_directory(str(Path(app.static_folder) / "app"), MONABBEH_APK_300A1_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=MONABBEH_APK_300A1_NAME)


MONABBEH_APK_300A2_NAME = "monabbeh-3.0.0-alpha2.apk"


@app.get("/download/" + MONABBEH_APK_300A2_NAME)
def monabbeh_apk_300a2_download():
    """The 3.0.0-alpha2 build of the same app. Same folder and headers; the older links keep working."""
    return send_from_directory(str(Path(app.static_folder) / "app"), MONABBEH_APK_300A2_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=MONABBEH_APK_300A2_NAME)


MONABBEH_APK_300A3_NAME = "monabbeh-3.0.0-alpha3.apk"


@app.get("/download/" + MONABBEH_APK_300A3_NAME)
def monabbeh_apk_300a3_download():
    """The 3.0.0-alpha3 build of the same app. Same folder and headers; the older links keep working."""
    return send_from_directory(str(Path(app.static_folder) / "app"), MONABBEH_APK_300A3_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=MONABBEH_APK_300A3_NAME)


MONABBEH_APK_300_NAME = "monabbeh-3.0.0.apk"


@app.get("/download/" + MONABBEH_APK_300_NAME)
def monabbeh_apk_300_download():
    """The 3.0.0 build of the same app. Same folder and headers; the older links keep working."""
    return send_from_directory(str(Path(app.static_folder) / "app"), MONABBEH_APK_300_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=MONABBEH_APK_300_NAME)


MONABBEH_APK_301_NAME = "monabbeh-3.0.1.apk"


@app.get("/download/" + MONABBEH_APK_301_NAME)
def monabbeh_apk_301_download():
    """The 3.0.1 build, signed with the new key. Same folder and headers; 3.0.0 keeps its link."""
    return send_from_directory(str(Path(app.static_folder) / "app"), MONABBEH_APK_301_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=MONABBEH_APK_301_NAME)


MONABBEH_APK_310_NAME = "monabbeh-3.1.0.apk"


@app.get("/download/" + MONABBEH_APK_310_NAME)
def monabbeh_apk_310_download():
    """The 3.1.0 build, signed with the new 3.1.0 key. 3.0.1 keeps its link."""
    return send_from_directory(str(Path(app.static_folder) / "app"), MONABBEH_APK_310_NAME,
                               mimetype="application/vnd.android.package-archive",
                               as_attachment=True, download_name=MONABBEH_APK_310_NAME)


# --------------------------------------------------------------------------- #
# the app's signing keystore
#
# The keystore is never in the repo and is never served. It arrives as a base64
# environment variable (MONABBEH_KEYSTORE_B64) and is written once at startup to
# a private directory outside static/, as a 600 file inside a 700 directory.
# There is no route that reads it back and its contents are never logged: only
# the path, the byte count and the mode go to the log.
# --------------------------------------------------------------------------- #
KEYSTORE_ENV = "MONABBEH_KEYSTORE_B64"
NZILHA_KEYSTORE_ENV = "NZILHA_KEYSTORE_B64"
IDSCAN_KEYSTORE_ENV = "IDSCAN_KEYSTORE_B64"
IDSCAN_KEYSTORE_PATH = os.environ.get("IDSCAN_KEYSTORE_PATH") or \
    "/var/lib/idscan/idscan-release.jks"
NZILHA_KEYSTORE_PATH = os.environ.get("NZILHA_KEYSTORE_PATH") or \
    "/var/lib/nzilha/nzilha-release.jks"
KEYSTORE_PATH = os.environ.get("MONABBEH_KEYSTORE_PATH") or \
    "/var/lib/monabbeh/monabbeh-release-301.jks"


def materialize_signing_key(env_name=KEYSTORE_ENV, target=None, label="keystore"):
    """Write a keystore from the environment, once, somewhere private."""
    raw = (os.environ.get(env_name) or "").strip()
    if not raw:
        return None
    try:
        blob = base64.b64decode(raw, validate=True)
    except Exception as exc:  # noqa: BLE001 - a bad value must not stop the site
        app.logger.warning("keystore: value is not valid base64 (%s)", type(exc).__name__)
        return None
    path = Path(target or KEYSTORE_PATH)
    try:
        path.parent.mkdir(parents=True, exist_ok=True)
        os.chmod(str(path.parent), 0o700)
        tmp = path.with_name(path.name + ".tmp")
        with open(tmp, "wb") as fh:
            fh.write(blob)
        os.chmod(str(tmp), 0o600)
        os.replace(str(tmp), str(path))
        app.logger.warning("%s: ready at %s (%d bytes, mode 600, dir 700)",
                           label, path, len(blob))
        return path
    except Exception as exc:  # noqa: BLE001
        app.logger.warning("%s: could not be written (%s)", label, type(exc).__name__)
        return None


materialize_signing_key()
materialize_signing_key(NZILHA_KEYSTORE_ENV, NZILHA_KEYSTORE_PATH, "nzilha keystore")
materialize_signing_key(IDSCAN_KEYSTORE_ENV, IDSCAN_KEYSTORE_PATH, "idscan keystore")
threading.Thread(target=janitor, daemon=True).start()
threading.Thread(target=leaderboard_loop, daemon=True).start()


if __name__ == "__main__":
    port = int(os.environ.get("PORT", "8080"))
    print(f"{APP_NAME} running on http://0.0.0.0:{port}")
    app.run(host="0.0.0.0", port=port, threaded=True)
