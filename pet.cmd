@echo off
python -B "%~dp0plugins\watcher\pet.py" %*
exit /b %errorlevel%
