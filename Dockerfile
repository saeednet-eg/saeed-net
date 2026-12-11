# Saeed net - video/audio downloader
FROM python:3.11-slim

# ffmpeg is needed to merge video+audio and to make MP3 files
RUN apt-get update \
 && apt-get install -y --no-install-recommends ffmpeg ca-certificates \
 && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

COPY . .

# downloads go to a temp dir inside the container; nothing is kept long-term
ENV DOWNLOAD_DIR=/tmp/saeed-net \
    SITE_NAME="Saeed net" \
    PORT=8080 \
    PYTHONUNBUFFERED=1

EXPOSE 8080

# single worker + threads: jobs are tracked in memory
CMD gunicorn -w 1 --threads 8 -b 0.0.0.0:${PORT} --timeout 120 app:app
