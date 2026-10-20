@echo off
rem Diagnostico del servicio de accesibilidad de Pixel Plus. Deja el resultado en bloqueo.log.
setlocal
cd /d "%~dp0"
if not defined ANDROID_HOME if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
if not defined ANDROID_HOME if exist "%LOCALAPPDATA%\Packages\Claude_pzs8sxrjxfjjc\LocalCache\Local\Android\Sdk\platform-tools\adb.exe" set "ANDROID_HOME=%LOCALAPPDATA%\Packages\Claude_pzs8sxrjxfjjc\LocalCache\Local\Android\Sdk"
set "ADB=%ANDROID_HOME%\platform-tools\adb.exe"
set "SERIAL="
for /f "skip=1 tokens=1,2" %%A in ('"%ADB%" devices') do if "%%B"=="device" if not defined SERIAL set "SERIAL=-s %%A"
echo === %date% %time% > bloqueo.log
echo --- servicios de accesibilidad activos >> bloqueo.log
"%ADB%" %SERIAL% shell settings get secure enabled_accessibility_services >> bloqueo.log 2>&1
echo --- servicio enlazado >> bloqueo.log
"%ADB%" %SERIAL% shell "dumpsys accessibility | grep -i -E 'pixelplus|Bound services|Enabled services'" >> bloqueo.log 2>&1
echo --- proceso >> bloqueo.log
"%ADB%" %SERIAL% shell pidof dev.pixelplus >> bloqueo.log 2>&1
echo --- version instalada >> bloqueo.log
"%ADB%" %SERIAL% shell "dumpsys package dev.pixelplus | grep -E 'versionName|lastUpdateTime'" >> bloqueo.log 2>&1
echo --- registros de Pixel Plus y errores >> bloqueo.log
"%ADB%" %SERIAL% logcat -d -v time -b main,system,crash -s PixelPlusLock:V AndroidRuntime:E >> bloqueo.log 2>&1
echo --- registros del proceso de la app >> bloqueo.log
for /f %%P in ('"%ADB%" %SERIAL% shell pidof dev.pixelplus') do "%ADB%" %SERIAL% logcat -d -v time --pid=%%P >> bloqueo.log 2>&1
