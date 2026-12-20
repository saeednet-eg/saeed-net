# Saeed net - video/audio downloader
FROM python:3.11-slim

# ffmpeg is needed to merge video+audio and to make MP3 files
RUN apt-get update \
 && apt-get install -y --no-install-recommends ffmpeg ca-certificates curl unzip default-jre-headless \
 && rm -rf /var/lib/apt/lists/*

# the official Android APK verifier: /admin/monabbeh vets every upload with it
RUN mkdir -p /opt/android \
 && curl -sSL -o /tmp/bt.zip https://dl.google.com/android/repository/build-tools_r34-linux.zip \
 && unzip -q -j /tmp/bt.zip 'android-14/apksigner' 'android-14/lib/apksigner.jar' -d /opt/android \
 && rm -f /tmp/bt.zip \
 && chmod +x /opt/android/apksigner

ENV APKSIGNER_BIN=/opt/android/apksigner

WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

COPY . .

# downloads go to a temp dir inside the container; nothing is kept long-term
ENV DOWNLOAD_DIR=/tmp/saeed-net \
    SITE_NAME="نزّلها" \
    PORT=8080 \
    PYTHONUNBUFFERED=1

EXPOSE 8080

# single worker + threads: jobs are tracked in memory
CMD gunicorn -w 1 --threads 8 -b 0.0.0.0:${PORT} --timeout 120 app:app
