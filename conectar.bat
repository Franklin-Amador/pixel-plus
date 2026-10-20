@echo off
rem Comprueba si el telefono esta conectado por ADB (wifi o cable). Deja el resultado en conexion.log.
setlocal
cd /d "%~dp0"
if not defined ANDROID_HOME if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
if not defined ANDROID_HOME if exist "%LOCALAPPDATA%\Packages\Claude_pzs8sxrjxfjjc\LocalCache\Local\Android\Sdk\platform-tools\adb.exe" set "ANDROID_HOME=%LOCALAPPDATA%\Packages\Claude_pzs8sxrjxfjjc\LocalCache\Local\Android\Sdk"
set "ADB=%ANDROID_HOME%\platform-tools\adb.exe"
echo === %date% %time% > conexion.log
"%ADB%" start-server >> conexion.log 2>&1
rem Da tiempo a que adb encuentre los telefonos vinculados en la red.
timeout /t 4 >nul
"%ADB%" mdns services >> conexion.log 2>&1
rem Si aun no esta conectado, se conecta a la direccion que el telefono anuncia en la red.
set "DEV="
for /f "skip=1 tokens=1,2" %%A in ('"%ADB%" devices') do if "%%B"=="device" set "DEV=%%A"
rem Hasta 4 intentos: el primero suele fallar justo despues de arrancar adb.
for /l %%I in (1,1,4) do (
    if not defined DEV (
        for /f "tokens=3" %%A in ('"%ADB%" mdns services ^| findstr _adb-tls-connect') do "%ADB%" connect %%A >> conexion.log 2>&1
        timeout /t 3 >nul
        for /f "skip=1 tokens=1,2" %%A in ('"%ADB%" devices') do if "%%B"=="device" set "DEV=%%A"
    )
)
"%ADB%" devices -l >> conexion.log 2>&1
