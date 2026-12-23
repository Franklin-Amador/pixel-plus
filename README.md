# Pixel Plus

Funciones extra para Android puro (Pixel 8 Pro), sin root y sin dependencias externas.

## Funciones

- **Volumen por app** (`app/src/main/java/dev/pixelplus/appvolume/`): un deslizador de 0–200 % por app.
  Aplica un efecto `DynamicsProcessing` a la sesión de audio de cada app, así que funciona
  aunque suenen varias a la vez.
- **Panel de volumen** (`volumepanel/`): sustituye el del sistema; pide confirmación al pasar
  del 60 % solo si el audio sale por audífonos. Mantener pulsado un botón sube o baja seguido.
  En la cámara y en las apps que elijas, los botones funcionan como siempre. La barra multimedia es la
  principal; cada app que suena tiene una barra fina con su icono debajo. El tamaño se elige en la app.
- **Captura y enviar** (`screenshot/`): botón de ajustes rápidos que captura y comparte sin guardar.
- **Bloquear pantalla** (`lockscreen/`): acceso directo de la app, pensado para Quick Tap
  (doble toque en la parte trasera).

## Versiones

Cada cambio que funciona en el teléfono sube `versionCode`/`versionName` en `app/build.gradle.kts`
y deja el APK en `releases/PixelPlus-<versión>.apk`.

- **1.3** (2026-10-26): volumen por app distinto según la salida de audio. Cada tarjeta del mezclador tiene un selector
  «Altavoz / Audífonos»; los audífonos (cable, USB o Bluetooth) usan su propio volumen y, si no se les da uno, el del
  altavoz. Al conectar o quitar unos audífonos, las apps que suenan pasan solas al volumen de su nueva salida.
- **1.2** (2026-10-20): al bloquear con Quick Tap y desbloquear se vuelve a la app donde estabas. Quick Tap abre el
  atajo con `FLAG_ACTIVITY_TASK_ON_HOME`, así que al cerrarse Android ponía el inicio; ahora, tras bloquear, la app
  de antes se trae al frente detrás de la pantalla de bloqueo. Explicación de las barras de 0 a 200 % en el detalle
  de «Volumen por app».
- **1.1** (2026-10-18): nuevo estilo del panel (barra multimedia principal y barras finas por app con su icono);
  tamaño de las barras a elegir en la app (compacto, normal o grande) con vista previa; botón directo a los ajustes
  de Quick Tap en «Bloquear pantalla», y si falta la accesibilidad el atajo abre esa explicación en vez de la app;
  las barras se deslizan suave siguiendo el dedo y el volumen del sistema vibra levemente en cada paso;
  las columnas ya no cambian de ancho con el porcentaje.
- **1.0** (2026-10-18): los botones de volumen se dejan a la cámara y a las apps elegidas (disparar, pasar página);
  restablecer una app al 100 % con pulsación larga; se olvidan los volúmenes de apps desinstaladas; el panel ya no
  parpadea al cambiar lo que suena; el aviso del 60 % reconoce más adaptadores USB-C; corregido un fallo al apagar y
  encender el mezclador muy rápido; las capturas recién compartidas ya no se borran mientras se envían.
- **0.7** (2026-10-18): mantener pulsado un botón de volumen vuelve a subir o bajar seguido.
- **0.6** (2026-10-13): el botón de modo ya no abre Ajustes sin acceso a Modos (alterna sonido/vibración) y la app avisa para conceder ese acceso y poder usar Silencio.
- **0.5** (2026-10-11): barras de volumen al estilo de Android 17 (agarradera, icono dentro) en el panel y en el mezclador.
- **0.4** (2026-10-11): rediseño de la pantalla principal (estado general, mezclador primero, funciones con su detalle).
- **0.3** (2026-10-11): icono nuevo (módulos con colores de Google, compatible con iconos temáticos).
- **0.2** (2026-10-11): aviso del 60 % solo con audífonos; bloquear pantalla con Quick Tap.
- **0.1** (2026-10-07): volumen por app, panel de volumen, captura y enviar.

## Compilar e instalar

Doble clic en `instalar-wifi.bat`: compila, se conecta al teléfono por depuración inalámbrica y lo instala.
Cuando una versión funciona en el teléfono, `publicar.bat 1.1` (con su número) copia el APK a `releases/`,
hace el commit con el mensaje de `commit-msg.txt` y le pone el tag `v1.1`.
`enviar-apk.bat` deja ese APK en la carpeta Descargas del teléfono (`/sdcard/Download/`).

Otros scripts (todos dejan su `.log` junto a ellos):
- `conectar.bat`: comprueba la conexión y se conecta solo al teléfono vinculado que encuentre en la red.
- `lint.bat`: análisis completo de lint.
- `log-bloqueo.bat` y `prueba-bloqueo.bat`: diagnóstico del bloqueo con Quick Tap (registros con la etiqueta
  `PixelPlusLock`; la prueba imita a Quick Tap con `am start -f 0x1000c000`).

Si la conexión inalámbrica falla aunque el teléfono aparezca en la red, el teléfono olvidó el PC: hay que volver a
vincular (o conectar por USB). Para evitarlo, en Opciones de desarrollador activar «Desactivar tiempo de espera de
autorización de ADB».
Todo queda en `instalar.log`. `instalar.bat IP:PUERTO` se conecta a una dirección concreta.

La primera vez (o si el teléfono olvida el PC) hay que vincularlo: en el teléfono, Depuración inalámbrica →
*Vincular con código*, y en el PC `vincular.bat`. Después la conexión es automática aunque cambie el puerto.

A mano:

```bash
./gradlew.bat assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

Opcional, para detectar todas las apps (no solo las que anuncian su sesión de audio):

```bash
adb shell pm grant dev.pixelplus android.permission.DUMP
```

El SDK de Android (y `adb`) está en
`%LOCALAPPDATA%\Packages\Claude_pzs8sxrjxfjjc\LocalCache\Local\Android\Sdk`: se instaló desde la app de Claude,
que guarda su `AppData` ahí. Los scripts lo buscan solos (también en `%LOCALAPPDATA%\Android\Sdk` o `ANDROID_HOME`).
