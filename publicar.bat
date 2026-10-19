@echo off
rem Cierra una version que ya funciona en el telefono:
rem   publicar.bat 1.1   (o doble clic: toma la version de app\build.gradle.kts)
rem Copia el APK compilado a releases\PixelPlus-1.1.apk, hace el commit con el mensaje de
rem commit-msg.txt (si existe) y le pone el tag v1.1. Deja todo en git.log.
setlocal
cd /d "%~dp0"
set "VER=%~1"
rem Sin numero: usa el versionName de app\build.gradle.kts.
if "%VER%"=="" for /f "tokens=3" %%V in ('findstr /c:"versionName" app\build.gradle.kts') do set "VER=%%~V"
set "LOG=%~dp0git.log"
echo === %date% %time% > "%LOG%"
if "%VER%"=="" (
    echo Uso: publicar.bat VERSION >> "%LOG%"
    echo RESULTADO: ERROR >> "%LOG%"
    goto :end
)
copy /y app\build\outputs\apk\release\app-release.apk "releases\PixelPlus-%VER%.apk" >> "%LOG%" 2>&1
if errorlevel 1 (
    echo RESULTADO: ERROR no hay APK compilado >> "%LOG%"
    goto :end
)
git add -A >> "%LOG%" 2>&1
echo --- archivos >> "%LOG%"
git status --short >> "%LOG%" 2>&1
if exist commit-msg.txt (
    git commit -F commit-msg.txt >> "%LOG%" 2>&1
) else (
    git commit -m "Pixel Plus %VER%" >> "%LOG%" 2>&1
)
if errorlevel 1 (
    echo RESULTADO: ERROR en el commit >> "%LOG%"
    goto :end
)
rem Si el tag ya existe (cambios despues de publicar), solo se hace el commit.
git rev-parse -q --verify refs/tags/v%VER% >nul || git tag -a v%VER% -m "Pixel Plus %VER%" >> "%LOG%" 2>&1
if exist commit-msg.txt del commit-msg.txt
echo --- historial >> "%LOG%"
git log --oneline --decorate -n 3 >> "%LOG%" 2>&1
echo RESULTADO: OK >> "%LOG%"
:end
timeout /t 5 >nul
