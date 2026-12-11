@echo off
cd /d "%~dp0"
python -m pip install -r requirements.txt
set PORT=8080
python app.py
pause
