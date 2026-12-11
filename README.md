# Saeed net — video & audio downloader

A small self-hosted web app: paste a link, pick a quality, get the file.
Built on [yt-dlp](https://github.com/yt-dlp/yt-dlp) + ffmpeg, so it works with
YouTube, TikTok, Instagram, Facebook, X, SoundCloud and most other sites yt-dlp
supports. Arabic RTL, mobile-first, one page. No accounts, no ads, no analytics.

## What it does

- Fetches the title, thumbnail and duration before you download.
- Quality choices: best available, 1080p / 720p / 480p / 360p, and audio-only MP3.
- Merges video+audio with ffmpeg and prefers H.264/AAC MP4 so phones can play it.
- Clear Arabic error messages for blocked, private, deleted or unsupported links.
- Background jobs with a progress bar (works behind hosting proxies that time out
  long requests), 2 concurrent downloads, files deleted after 2 hours.

## Files

```
app.py                 Flask app (info + job + file endpoints, yt-dlp runner)
templates/index.html   the single Arabic page (inline CSS/JS, no CDN)
requirements.txt       flask, yt-dlp, gunicorn
Dockerfile             python:3.11-slim + ffmpeg (used by Render)
render.yaml            Render blueprint (free plan, Docker runtime)
Procfile               for Heroku-style hosts
run.sh / start.bat     local run (Linux/macOS, Windows)
دليل-التشغيل.md        short Arabic how-to for a non-technical user
```

## Run locally

```bash
python3 -m pip install -r requirements.txt
python3 app.py            # http://localhost:8080
```

Requirements: Python 3.10+, and ffmpeg on PATH (needed to merge video+audio and
to make MP3s). Ubuntu: `sudo apt install ffmpeg`, macOS: `brew install ffmpeg`,
Windows: `winget install Gyan.FFmpeg` (or `choco install ffmpeg`).

Open it on a phone on the same Wi-Fi: `http://<computer-lan-ip>:8080`.

## Deploy on Render (free tier)

1. Push this folder to a GitHub repo.
2. Render → New → Blueprint → pick the repo. `render.yaml` does the rest
   (Docker runtime, `/healthz` health check, `SITE_NAME=Saeed net`).
   Or: New → Web Service → Runtime **Docker** → it reads the `Dockerfile`.
3. Free-tier facts: the service sleeps after ~15 minutes idle (first visit then
   takes ~50s to wake), 512 MB RAM, ephemeral disk, single instance.
   Run **one** gunicorn worker (`-w 1 --threads 8`) — jobs live in memory, so
   multiple workers would not share them.

A small VPS (1 vCPU / 1 GB) is a better fit for real use: it does not sleep, has
a real disk, and datacenter-IP blocks are less common on residential-ish hosts.
Any host works as long as ffmpeg is installed and `PORT` is respected:

```bash
docker build -t saeed-net .
docker run -p 8080:8080 -e PORT=8080 saeed-net
```

## Configuration (environment variables)

| Variable | Default | Meaning |
| --- | --- | --- |
| `PORT` | `8080` | Port to listen on (Render sets this). |
| `SITE_NAME` | `Saeed net` | Page title / brand. |
| `DOWNLOAD_DIR` | `$TMPDIR/saeed-net` | Where files are written. |
| `MAX_CONCURRENT` | `2` | Parallel downloads (`1` on small hosts). |
| `MAX_JOB_SECONDS` | `900` | Hard timeout per download. |
| `JOB_TTL_SECONDS` | `7200` | Files/jobs deleted after this. |
| `INFO_TIMEOUT` | `60` | Timeout for reading link info. |
| `COOKIES_FILE` | – | Path to a Netscape `cookies.txt`. |
| `PROXY` | – | Proxy URL passed to yt-dlp, e.g. `http://user:pass@host:port`. |
| `YTDLP_EXTRA_ARGS` | – | Extra yt-dlp flags, e.g. `--extractor-args youtube:player_client=tv`. |

## Known limits

- **YouTube bot checks.** YouTube often refuses datacenter IPs ("Sign in to
  confirm you're not a bot"). Fixes, in order of ease: a residential proxy
  (`PROXY`), an exported `cookies.txt` from a logged-in browser
  (`COOKIES_FILE`), or running the app on a home connection / VPS that YouTube
  does not flag. The app already tries several player clients.
- Instagram, Facebook, TikTok, X and Vimeo increasingly require login cookies for
  some content; without `COOKIES_FILE` those links return the "needs login" error.

### Unblocking YouTube on a server (cookies)

1. On a computer, sign in to YouTube in a browser and export cookies with a
   `cookies.txt` extension (Netscape format).
2. Locally: put the file next to `app.py` and set `COOKIES_FILE=./cookies.txt`.
3. On Render: Dashboard → your service → **Secret Files** → add a file named
   `cookies.txt` with that content, then set the env var
   `COOKIES_FILE=/etc/secrets/cookies.txt` and redeploy.
   Keep the repo private if you ever commit the file instead.
4. A residential proxy (`PROXY=http://user:pass@host:port`) also fixes it and
   needs no Google account; it costs a few dollars a month.

The cookies expire after a while (weeks to months); export fresh ones when the
bot check comes back.
- Playlists download their **first** video only (`--no-playlist`).
- 4K/long downloads need RAM and disk: fine locally, risky on a 512 MB free tier.
- Sites change constantly; run `pip install -U yt-dlp` (or rebuild the image) when
  a site stops working.
- The app has no authentication. Anyone with the URL can use it. Keep the link
  private, and if you publish it, put it behind a password or a rate limit.

## Note

You are responsible for what you download with this tool. Respect copyright and
each site's terms of service; only download content you have the right to keep.

---
أنت المسؤول عن المحتوى اللي بتحمّله — التزم بحقوق النشر وشروط كل موقع.
