# Recuperación ADIS: estado previo a autorización

## Evidencia recuperada

- Base: 88baf4b7bf1ba8d4e194ce97c4c172dc08269ff5, que sigue siendo origin/main.
- Rama remota recuperada: review/offline-first-adis-20261029, c794a21b5959165a862371ccb52264d39e662c68.
- No aparecen dev/adis-stability-voice ni test/adis-apk-delivery entre las referencias locales, remotas, reflog u objetos locales recuperables.
- GitHub autenticado como SeniorHost. Se consultaron todas las páginas de ejecuciones, artefactos y ramas; no hay releases.
- Se descargaron y verificaron las 17 APK de los artefactos vigentes. Ninguna coincide con 65.064.145 bytes y SHA-256 cab311815a0c81acb53d37922d910039424937d47539b3760071b033ddfce8da.
- APK del artefacto más reciente (ejecución 40876378824): 65.047.761 bytes, SHA-256 1de0b93835410347658d03943fa62dcbc6a6d334623934653652b10882d8e6fa.
- APK del commit base (ejecución 40867494894): 65.047.761 bytes, SHA-256 30b5ed25f9c60e9b45c206f16629e51aa38230dd049d03fb056e7e9424dbef93.
- Estos artefactos antiguos son distintos de la APK solicitada y no incluyen esta reconstrucción. No se presentan como beta nueva.
- No se ha verificado el historial compartido de ChatGPT; la reconstrucción utiliza las instrucciones aportadas y el historial Git disponible.

## Trabajo preparado localmente

Rama nueva: dev/adis-stability-voice-recovery-20261031, basada en la revisión remota recuperada.

Se conservan las correcciones de esa revisión: flujo de activación y escucha posterior, ayuda local, reutilización del router y ajustes de Gemini/panel ya existentes en dicha rama.

Se añadieron controles para:

- Pausar Vosk antes de iniciar reconocimiento manual; serializar el cierre del worker y liberar su micrófono antes del relevo.
- Evitar que callbacks de reconocimiento/TTS antiguos alteren una sesión nueva.
- Mantener un límite de escucha aunque haya ruido, parciales o fin de voz sin resultado; impedir que un START repetido reinicie la sesión.
- Evitar reanudación por watchdog mientras el motor tiene una sesión activa; medir intervalos con reloj monotónico.
- Liberar efectos de audio y modelos nativos tras errores/cancelación; detener el servicio cuando falla startForeground.
- Comprobar paquete, título exacto normalizado del contacto y borrador exacto antes del clic automático de WhatsApp. Si no pueden verificarse, no se pulsa Enviar.
- Conservar distintos números del mismo contacto como alternativas, en lugar de escoger silenciosamente el primero.
- Añadir visibilidad del servicio TTS en Android moderno.

El diseño y recursos de los orbes permanecen iguales a 88baf4b. No se han agregado credenciales ni modificado main.

## Validación efectuada y pendiente

Efectuada: git diff --check, parseo de AndroidManifest.xml y YAML del workflow, comparación de componentes/recursos de los orbes, revisión de referencias y artefactos remotos.

Se agregaron 6 pruebas unitarias del guard de WhatsApp y 3 pruebas Robolectric del ciclo de escucha. No se han ejecutado ni se afirma que pasen. Tampoco se han confirmado las 49 pruebas de la tarea perdida.

Este entorno contiene Java 21, pero no se detectaron Gradle ni Android SDK instalados. El workflow usa Java 17, Gradle 9.3.1 y SDK Android configurados en el runner de GitHub.

Se requiere autorización antes de iniciar una nueva compilación. El workflow preparado ejecuta testDebugUnitTest, lintDebug y assembleDebug en una sola invocación. Solo tras éxito publica ADIS-Beta-APK con APK, SHA256SUMS.txt y SIZES.txt; también conserva informes de validación. El evento push y el guard del job restringen esta copia del workflow a la rama nueva, sin merge a main.

No hay compilación nueva ni APK beta nueva todavía. La compilación resultante será distinta de la APK original.

## Pruebas físicas necesarias

Tras la validación automatizada: instalar en Android real (minSdk 26), descargar/seleccionar modelo Vosk pequeño para equipos de 4 GB, conceder permisos, comprobar «Oye ADIS» solo y con comando, interrupción de TTS, silencio/ruido, bloqueo/desbloqueo y restricciones de batería de cada fabricante. Probar llamadas, WhatsApp y WhatsApp Business, contactos ambiguos, texto cambiado, chat equivocado, accesibilidad desactivada y recuperación tras errores.

Vosk reconoce la activación offline; el reconocimiento posterior utiliza SpeechRecognizer de Android, cuya disponibilidad y funcionamiento offline dependen del proveedor instalado. No se garantiza compatibilidad física universal ni se ha probado en un teléfono.

La firma debug del workflow es nueva; actualizar una instalación firmada con otra clave puede requerir desinstalarla y perder sus datos. Esta beta se debe identificar como una nueva compilación de prueba.

## Siguiente paso solicitado

Autorizar publicar exclusivamente dev/adis-stability-voice-recovery-20261031 y ejecutar su workflow de validación/compilación beta. No se hará merge ni modificación de main.
