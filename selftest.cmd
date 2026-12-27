@echo off
setlocal
cd /d "%~dp0"
set "PYTHONUTF8=1"
set "AI_KEY="
if defined COURSE_PYTHON goto provided
py -3 -c "import sys; sys.exit(sys.version_info < (3,10))" >nul 2>&1
if not errorlevel 1 goto launcher
set "COURSE_PYTHON=python"
:provided
"%COURSE_PYTHON%" -B launch.py --check
goto done
:launcher
py -3 -B launch.py --check
:done
if errorlevel 1 (
  echo See README.md for requirements and recovery.
  pause
  exit /b 1
)
if not defined COURSE_AUTOCLOSE pause
endlocal
