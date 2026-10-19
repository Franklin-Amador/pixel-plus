@echo off
rem Pasa el analisis de lint completo y deja el resultado en lint.log
rem (el informe detallado queda en app\build\reports\lint-results-release.html).
setlocal
cd /d "%~dp0"
if not defined ANDROID_HOME if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
if not defined ANDROID_HOME if exist "%LOCALAPPDATA%\Packages\Claude_pzs8sxrjxfjjc\LocalCache\Local\Android\Sdk\platform-tools\adb.exe" set "ANDROID_HOME=%LOCALAPPDATA%\Packages\Claude_pzs8sxrjxfjjc\LocalCache\Local\Android\Sdk"
echo Pasando lint...
call gradlew.bat lintRelease > lint.log 2>&1
if errorlevel 1 (echo RESULTADO: ERROR >> lint.log) else (echo RESULTADO: OK >> lint.log)
type app\build\reports\lint-results-release.txt >> lint.log 2>nul
timeout /t 5 >nul
