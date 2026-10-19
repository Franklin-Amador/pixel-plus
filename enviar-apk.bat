@echo off
rem Copia el APK de la version actual (releases\PixelPlus-X.apk) a Descargas en el telefono.
rem   enviar-apk.bat        -> version de app\build.gradle.kts
rem   enviar-apk.bat 1.1    -> esa version
rem Deja todo en enviar.log.
setlocal
cd /d "%~dp0"
set "LOG=%~dp0enviar.log"
if not defined ANDROID_HOME if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
if not defined ANDROID_HOME if exist "%LOCALAPPDATA%\Packages\Claude_pzs8sxrjxfjjc\LocalCache\Local\Android\Sdk\platform-tools\adb.exe" set "ANDROID_HOME=%LOCALAPPDATA%\Packages\Claude_pzs8sxrjxfjjc\LocalCache\Local\Android\Sdk"
set "ADB=%ANDROID_HOME%\platform-tools\adb.exe"
set "VER=%~1"
if "%VER%"=="" for /f "tokens=3" %%V in ('findstr /c:"versionName" app\build.gradle.kts') do set "VER=%%~V"
set "APK=releases\PixelPlus-%VER%.apk"
echo === %date% %time% > "%LOG%"
echo APK=%APK% >> "%LOG%"
if not exist "%APK%" (
    echo RESULTADO: ERROR no existe %APK% >> "%LOG%"
    goto :end
)
"%ADB%" start-server >nul 2>&1
set "SERIAL="
for /f "skip=1 tokens=1,2" %%A in ('"%ADB%" devices') do if "%%B"=="device" if not defined SERIAL set "SERIAL=-s %%A"
if "%SERIAL%"=="" (
    echo RESULTADO: ERROR no hay telefono conectado >> "%LOG%"
    goto :end
)
"%ADB%" %SERIAL% push "%APK%" /sdcard/Download/ >> "%LOG%" 2>&1
if errorlevel 1 (
    echo RESULTADO: ERROR al copiar >> "%LOG%"
    goto :end
)
echo --- en el telefono >> "%LOG%"
"%ADB%" %SERIAL% shell ls -l /sdcard/Download/PixelPlus-%VER%.apk >> "%LOG%" 2>&1
echo RESULTADO: OK >> "%LOG%"
:end
timeout /t 5 >nul
