@echo off
rem ============================================================================
rem  Bulgarian A1 - one-click signed release build.
rem  Double-click this file. Everything else (tool detection, local configuration,
rem  signing key on the first run, checks, build, verification) is automatic.
rem  Options:  /nopause  do not wait for a key press at the end (automation).
rem ============================================================================
setlocal EnableExtensions DisableDelayedExpansion
pushd "%~dp0" || exit /b 1
set "RC=1"
set "NO_PAUSE=0"
if /I "%~1"=="/nopause" set "NO_PAUSE=1"
if not exist "scripts\build-release.ps1" (
    echo ERROR: Project delivery is incomplete: scripts\build-release.ps1 is missing.
    goto :done
)
"%SystemRoot%\System32\WindowsPowerShell\v1.0\powershell.exe" -NoLogo -NoProfile -NonInteractive -ExecutionPolicy Bypass -File "scripts\build-release.ps1"
set "RC=%ERRORLEVEL%"
:done
if not "%RC%"=="0" echo BUILD FAILED - see the log in .build-local\logs
popd
if "%NO_PAUSE%"=="0" pause
exit /b %RC%
