@echo off
rem Prueba del bloqueo imitando a Quick Tap: abre Chrome, lanza el atajo con las mismas banderas
rem (NEW_TASK + CLEAR_TASK + TASK_ON_HOME = 0x1000c000), espera a que se desbloquee y guarda registros.
setlocal
cd /d "%~dp0"
if not defined ANDROID_HOME if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
if not defined ANDROID_HOME if exist "%LOCALAPPDATA%\Packages\Claude_pzs8sxrjxfjjc\LocalCache\Local\Android\Sdk\platform-tools\adb.exe" set "ANDROID_HOME=%LOCALAPPDATA%\Packages\Claude_pzs8sxrjxfjjc\LocalCache\Local\Android\Sdk"
set "ADB=%ANDROID_HOME%\platform-tools\adb.exe"
set "SERIAL="
for /f "skip=1 tokens=1,2" %%A in ('"%ADB%" devices') do if "%%B"=="device" if not defined SERIAL set "SERIAL=-s %%A"
echo === %date% %time% > prueba.log
"%ADB%" %SERIAL% logcat -c
"%ADB%" %SERIAL% shell monkey -p com.android.chrome -c android.intent.category.LAUNCHER 1 >> prueba.log 2>&1
timeout /t 4 >nul
echo --- bloqueo >> prueba.log
"%ADB%" %SERIAL% shell am start -f 0x1000c000 -a android.intent.action.VIEW -n dev.pixelplus/.lockscreen.LockActivity >> prueba.log 2>&1
echo Desbloquea el telefono ahora...
timeout /t 30 >nul
echo --- registros >> prueba.log
"%ADB%" %SERIAL% logcat -d -v time -s PixelPlusLock:V ActivityTaskManager:I AndroidRuntime:E >> prueba.log 2>&1
echo --- app al frente >> prueba.log
"%ADB%" %SERIAL% shell "dumpsys activity activities | grep -E 'topResumedActivity|ResumedActivity'" >> prueba.log 2>&1
