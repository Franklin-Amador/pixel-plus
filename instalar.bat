@echo off
rem Compila el APK de release y lo instala en el telefono conectado por ADB (cable o inalambrico).
rem Uso: instalar.bat            -> instala en el dispositivo ya conectado
rem      (sin argumentos usa la conexion automatica de adb a los telefonos vinculados)
rem      instalar.bat IP:PUERTO  -> se conecta a esa direccion
rem Deja todo en instalar.log.
setlocal
cd /d "%~dp0"
set "LOG=%~dp0instalar.log"
rem Busca el SDK: ANDROID_HOME, la ruta normal o la que usa la app de Claude (instalado desde ahi).
if not defined ANDROID_HOME if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
if not defined ANDROID_HOME if exist "%LOCALAPPDATA%\Packages\Claude_pzs8sxrjxfjjc\LocalCache\Local\Android\Sdk\platform-tools\adb.exe" set "ANDROID_HOME=%LOCALAPPDATA%\Packages\Claude_pzs8sxrjxfjjc\LocalCache\Local\Android\Sdk"
set "ADB=%ANDROID_HOME%\platform-tools\adb.exe"

if not defined JAVA_HOME if exist "%ProgramFiles%\Android\Android Studio\jbr\bin\java.exe" set "JAVA_HOME=%ProgramFiles%\Android\Android Studio\jbr"

echo === %date% %time% > "%LOG%"
echo ANDROID_HOME=%ANDROID_HOME% >> "%LOG%"
if not exist "%ADB%" (
    echo No se encontro el Android SDK. >> "%LOG%"
    goto :fail
)

set "TARGET=%~1"
set "SERIAL="
if not "%TARGET%"=="" (
    echo --- adb connect %TARGET% >> "%LOG%"
    "%ADB%" connect %TARGET% >> "%LOG%" 2>&1
    set "SERIAL=-s %TARGET%"
) else (
    rem Sin direccion: adb se conecta solo a los telefonos ya vinculados (los busca en la red).
    "%ADB%" start-server >nul 2>&1
    echo --- sin direccion: conexion automatica de adb >> "%LOG%"
)

echo --- compilando >> "%LOG%"
echo Compilando...
call gradlew.bat assembleRelease >> "%LOG%" 2>&1
if errorlevel 1 goto :fail

echo --- dispositivos >> "%LOG%"
"%ADB%" devices -l >> "%LOG%" 2>&1

rem Si el mismo telefono aparece dos veces (conexion manual y automatica), se usa el primero.
if "%SERIAL%"=="" for /f "skip=1 tokens=1,2" %%A in ('"%ADB%" devices') do if "%%B"=="device" if not defined SERIAL set "SERIAL=-s %%A"
echo --- instalando >> "%LOG%"
echo Instalando...
"%ADB%" %SERIAL% install -r app\build\outputs\apk\release\app-release.apk >> "%LOG%" 2>&1
if errorlevel 1 goto :fail

echo RESULTADO: OK >> "%LOG%"
echo Listo: instalado.
timeout /t 5 >nul
exit /b 0

:fail
echo RESULTADO: ERROR >> "%LOG%"
echo Algo fallo, revisa instalar.log
timeout /t 10 >nul
exit /b 1
