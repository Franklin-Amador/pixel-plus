# Instrucciones para agentes

Guía para asistentes de código que trabajen en Pixel Plus. Qué hace la app y cómo se compila e instala está en
[README.md](README.md); aquí van las reglas, las decisiones ya tomadas y las trampas conocidas.

## Forma de trabajar

- Responder en español. Textos de la app, comentarios y commits, también en español.
- No añadir líneas `Co-Authored-By` ni otra atribución a la IA en commits, tags o PR.
- Ser franco: explicar los límites y las desventajas de cada opción, y decirlo cuando una idea no se puede hacer
  o no conviene.
- No hay pruebas automáticas: un cambio está terminado cuando compila, **se instala** en el teléfono y se comprueba
  allí. Compilar sin instalar ya hizo dar por malo un arreglo que nunca llegó al teléfono.
- Antes de capturar la pantalla del teléfono por ADB, pedir permiso: puede haber contenido privado.

## Restricciones

- **Sin dependencias.** Ni AndroidX ni Compose: solo el framework de Android y Views. La app debe seguir siendo
  muy ligera.
- **Solo Android reciente** (`minSdk` 35, pensada para un Pixel 8 Pro). No añadir código de compatibilidad.
- **No renombrar `VolumeKeyService`** (ni moverlo de paquete): Android desactiva el servicio de accesibilidad y hay
  que volver a activarlo a mano.
- **Que parezca parte de Android.** El objetivo de diseño es «como si solo se hubiera agregado la función», no una
  app de terceros. Las barras imitan el panel de volumen de Android 17 (`PillSlider`) y los colores salen del tema
  del sistema (con un tema monocromo se ve gris; no es un error).
- **Permisos mínimos.** El servicio de accesibilidad no lee el contenido de la pantalla
  (`canRetrieveWindowContent="false"`); que siga así. La app no pide permiso de Internet.
- **No abrir Ajustes desde el panel flotante** (la ventana del servicio de accesibilidad): provocó que se abriera
  una pantalla que no era. Los permisos se piden desde la app.

## Mapa del código

Todo está en `app/src/main/java/dev/pixelplus/`.

| Archivo o carpeta | Qué hace |
| --- | --- |
| `MainActivity.kt` | Pantalla principal: estado general, mezclador y lista de funciones. |
| `FeatureActivity.kt` | Detalle de cada función: explicación, permisos y opciones. |
| `appvolume/AppVolumeEngine.kt` | Detecta las sesiones de audio y les aplica el volumen guardado. |
| `appvolume/SessionEffect.kt` | `DynamicsProcessing` como ganancia de entrada, con limitador. |
| `appvolume/VolumeStore.kt` | Volumen por paquete y salida (los audífonos usan el sufijo `\|hp`). |
| `appvolume/AudioOutput.kt` | Decide si el audio sale por altavoz o por audífonos. |
| `appvolume/AppVolumeService.kt` | Servicio en primer plano que mantiene vivo el motor. |
| `volumepanel/VolumeKeyService.kt` | Accesibilidad: botones de volumen, bloqueo y captura. |
| `volumepanel/VolumePanel.kt`, `PillSlider.kt` | Panel flotante y sus barras. |
| `volumepanel/VolumeGuard.kt` | Confirmación al pasar del 60 %. |
| `volumepanel/KeyExclusions.kt` | Apps donde los botones hacen lo de siempre. |
| `screenshot/` | Botón de ajustes rápidos «Captura y enviar». |
| `lockscreen/LockActivity.kt` | Atajo «Bloquear pantalla» (`res/xml/shortcuts.xml`). |

## Decisiones de comportamiento

- **Aviso del 60 %:** solo con audífonos (cable, USB o Bluetooth), nunca por el altavoz. Al confirmar se sube un
  único paso por encima del límite (64 % con 25 pasos), aunque se hubiera pedido más.
- Android no distingue una bocina o un auto Bluetooth (A2DP) de unos audífonos: cuentan como audífonos.
- **Volumen por app:** solo se engancha el efecto si el valor no es 100 %, para no tocar el audio sin motivo.
- Los botones no se interceptan en llamadas, con el teléfono sonando ni en las apps excluidas.
- **Bloqueo:** es un atajo de la app para usarlo con Quick Tap (Abrir app → engranaje junto a Pixel Plus). Se
  descartaron el doble toque en un hueco del inicio (imposible sin ser el lanzador) y un segundo icono (Quick Tap
  solo lista uno por paquete).

## Android 17: trampas conocidas

- `adb shell cmd media_session volume --set` se ignora: no sirve para probar el volumen.
- `adb shell input keyevent VOLUME_*` se salta en parte el filtro de teclas y muestra el panel del sistema. Para
  probar el panel propio hay que pulsar los botones físicos.
- Los cambios de volumen hechos desde unos audífonos Bluetooth siempre muestran el panel del sistema; sin root no
  se puede evitar.
- Poner el teléfono en silencio activa «No molestar», así que hace falta el acceso a Modos. Sin él, el panel salta
  esa opción y la app lo avisa. Para probarlo: `adb shell cmd notification disallow_dnd dev.pixelplus` (y
  `allow_dnd` para devolverlo).
- Las teclas filtradas por accesibilidad no generan repeticiones; `VolumeKeyService` las simula.

## ADB inalámbrico

- El puerto de conexión cambia cada vez: se descubre con `adb mdns services` (`_adb-tls-connect`) y luego
  `adb connect`. El teléfono puede salir dos veces en `adb devices`; usar `-s`.
- En Git Bash, poner `MSYS_NO_PATHCONV=1` antes de usar rutas del teléfono como `/sdcard/Download`.

## Publicar una versión

Solo cuando el cambio está comprobado en el teléfono:

1. Subir `versionCode` (+1) y `versionName` (+0.1) en `app/build.gradle.kts`.
2. Añadir la línea correspondiente en «Versiones» del README.
3. Compilar (`assembleRelease`) y escribir el mensaje del commit en `commit-msg.txt`.
4. `publicar.bat <versión>`: copia el APK a `releases/`, hace el commit y crea el tag.
5. `git push origin main --follow-tags`.

## El repositorio es público

No subir correos personales, direcciones IP, códigos de vinculación, registros (`*.log`), capturas ni claves. Usar
el correo `noreply` de GitHub en los commits.
