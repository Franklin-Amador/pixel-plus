# Pixel Plus

Funciones extra para Android puro (Pixel 8 Pro), sin root y sin dependencias externas.

## Funciones

- **Volumen por app** (`app/src/main/java/dev/pixelplus/appvolume/`): un deslizador de 0–200 % por app.
  Aplica un efecto `DynamicsProcessing` a la sesión de audio de cada app, así que funciona
  aunque suenen varias a la vez. Altavoz y audífonos pueden tener volúmenes distintos.
- **Panel de volumen** (`volumepanel/`): sustituye el del sistema; pide confirmación al pasar
  del 60 % solo si el audio sale por audífonos. Mantener pulsado un botón sube o baja seguido.
  En la cámara y en las apps que elijas, los botones funcionan como siempre. La barra multimedia es la
  principal; cada app que suena tiene una barra fina con su icono debajo. El tamaño se elige en la app.
- **Captura y enviar** (`screenshot/`): botón de ajustes rápidos que captura y comparte sin guardar.
- **Bloquear pantalla** (`lockscreen/`): acceso directo de la app, pensado para Quick Tap
  (doble toque en la parte trasera).

## Instalar

Requisitos: Android 15 o superior. Está pensada y probada en un Pixel 8 Pro con Android 17; en otros teléfonos puede
no comportarse igual.

1. Descarga el APK de la versión más alta de [`releases/`](releases/) y ábrelo en el teléfono (Android pedirá permiso
   para instalar apps de origen desconocido).
2. Abre Pixel Plus y activa las funciones que quieras; la app indica el permiso que necesita cada una.
3. Si Android no deja activar el servicio de accesibilidad por ser una app instalada a mano: Ajustes → Apps →
   Pixel Plus → menú ⋮ → *Permitir ajustes restringidos*.

Los APK van firmados con una clave de depuración: es una app de uso personal, fuera de Play Store. Si compilas tu
propia copia, desinstala antes la publicada (la firma será distinta).

## Permisos y privacidad

La app no pide permiso de Internet: nada sale del teléfono salvo lo que compartas tú.

| Permiso | Para qué |
| --- | --- |
| Accesibilidad | Botones de volumen, bloquear pantalla y capturar. Solo recibe qué app está al frente, no su contenido. |
| Notificaciones | El aviso fijo del servicio de volumen por app. |
| Acceso a Modos («No molestar») | Poner el teléfono en silencio desde el panel. |
| Ver todas las apps | Mostrar el nombre y el icono de las apps que suenan. |
| `DUMP` (opcional, por ADB) | Detectar también las apps que no anuncian su sesión de audio. |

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

## Compilar

Hace falta JDK 17 o superior y el SDK de Android (plataforma 37 y build-tools 37.0.0), indicado con `ANDROID_HOME`
o en `local.properties` (`sdk.dir=...`). No hace falta Android Studio.

```bash
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

El APK queda en `app/build/outputs/apk/release/`.

## Scripts para Windows

- `vincular.bat`: vincula el teléfono con el PC (solo la primera vez, o si el teléfono lo olvida). En el teléfono:
  Depuración inalámbrica → *Vincular con código*.
- `instalar-wifi.bat`: compila, se conecta por depuración inalámbrica y lo instala. `instalar.bat IP:PUERTO` se
  conecta a una dirección concreta.
- `conectar.bat`: comprueba la conexión y se conecta al teléfono vinculado que encuentre en la red.
- `publicar.bat 1.1`: cierra una versión que ya funciona: copia el APK a `releases/`, hace el commit con el mensaje
  de `commit-msg.txt` y pone el tag `v1.1`.
- `enviar-apk.bat`: deja el APK de la versión actual en la carpeta Descargas del teléfono.
- `lint.bat`: análisis completo de lint.
- `log-bloqueo.bat` y `prueba-bloqueo.bat`: diagnóstico del bloqueo con Quick Tap (etiqueta `PixelPlusLock`).

Buscan `adb` en `ANDROID_HOME` o en `%LOCALAPPDATA%\Android\Sdk` y dejan su resultado en un `.log`.

Si la conexión inalámbrica falla aunque el teléfono aparezca en la red, hay que volver a vincular (o conectar por
USB). Para evitarlo, activar en Opciones de desarrollador «Desactivar tiempo de espera de autorización de ADB».

Opcional, para detectar todas las apps (no solo las que anuncian su sesión de audio):

```bash
adb shell pm grant dev.pixelplus android.permission.DUMP
```

## Desarrollo

Las reglas del proyecto, el mapa del código y las trampas conocidas de Android 17 están en [AGENTS.md](AGENTS.md)
(lo leen los asistentes de código, y sirve igual para personas).
