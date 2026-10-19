@echo off
rem Vincula el telefono por depuracion inalambrica (solo hace falta una vez).
rem Pide el codigo de 6 digitos que muestra "Vincular con codigo".
setlocal
rem Busca el SDK: ANDROID_HOME, la ruta normal o la que usa la app de Claude (instalado desde ahi).
if not defined ANDROID_HOME if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
if not defined ANDROID_HOME if exist "%LOCALAPPDATA%\Packages\Claude_pzs8sxrjxfjjc\LocalCache\Local\Android\Sdk\platform-tools\adb.exe" set "ANDROID_HOME=%LOCALAPPDATA%\Packages\Claude_pzs8sxrjxfjjc\LocalCache\Local\Android\Sdk"
set "ADB=%ANDROID_HOME%\platform-tools\adb.exe"
if not exist "%ADB%" (
    echo No encuentro adb.
    pause
    exit /b 1
)
set /p "PAR=IP:PUERTO de vinculacion: "
if "%PAR%"=="" exit /b 1
"%ADB%" pair %PAR%
pause
