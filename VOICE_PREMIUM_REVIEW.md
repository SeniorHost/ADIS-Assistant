# ADIS: revisión local de voz continua y orbe

Base: e2c393dfff59cdfb185b3da118d160144eec7ffe.
Rama: dev/adis-premium-continuous-voice.

Causas identificadas:
- El detector detenía la captura tras un parcial de activación y una espera de 700 ms; podía perder la continuación del comando al pasar a otra sesión.
- El servicio, el gestor de voz y el motor imponían plazos independientes de 8/10 segundos, sin distinguir una frase larga de silencio inicial.
- La sensibilidad existente modificaba reglas textuales, sin un filtro acústico ni estabilidad temporal; variantes amplias se aceptaban con pocas garantías.
- La calibración consistía en etiquetar transcripciones; no medía ruido ni proponía ajustes con repeticiones reales.
- El overlay mostraba solo el renderizador, mientras la conversación añadía su propio texto. El halo y los trazos dejaban el núcleo poco visible.
- Algunas rutas regresaban a IDLE inmediatamente después de solicitar TTS, antes de que terminara de hablar.

Diseño:
- Una única captura Vosk conserva la frase completa: confirmar wake cambia la presentación, no el dueño del micrófono. Solo al finalizar por silencio se extrae y ejecuta el comando.
- Una activación aislada llega a Dime y luego a escucha offline. Una activación con orden pasa directamente al motor local existente.
- Ajustes acotados de silencio inicial, pausa final y máximo; el máximo cancela, no ejecuta texto truncado.
- Sensibilidad persistente aplicada al umbral RMS relativo al ruido, estabilidad de parciales y confianza real por palabra cuando existe. Las variantes no canónicas requieren resultado final y confianza alta. No hay parámetro nativo Vosk de sensibilidad.
- Calibración sobre el mismo micrófono, sin órdenes durante el asistente: preparación, cuatro segundos de ruido, cinco repeticiones, cuatro segundos de observación, recomendación y guardado explícito. No se conserva PCM ni transcripción de las repeticiones.
- Orbe compartido, 270 dp conversación y 118 dp flotante (antes 220/96), adaptable; gradientes de núcleo y brillo, filamentos conservados, estados rotulados y transición amortiguada. Límites existentes de 30 fps activo y 15 fps inactivo, pausa con pantalla apagada y al retirar la vista; sin bitmaps animados ni desenfoques costosos.
- Reintentos de micrófono limitados; solo una captura sostenida sana o reinicio explícito restablece el presupuesto.

Limitaciones: RMS y silencio son reglas locales, no un clasificador neuronal de ruido. Una voz reproducida por otra fuente puede activar un detector por frase; esta calibración no verifica identidad. La ausencia de activaciones en dos ventanas cortas no demuestra una tasa de falsos positivos a largo plazo. Los números de confianza Vosk no son probabilidades calibradas de identidad. TTS anima por ciclo de reproducción y callbacks disponibles; no se afirma precisión fonética.

Validación física pendiente: modelo Vosk instalado, permisos de micrófono/notificaciones/superposición y restricciones de batería Samsung; activación a distintas distancias, ruido/TV, órdenes continuas y pausas, nombres compuestos, voz TTS instalada sin conexión, cierre/reapertura/pantalla bloqueada y rotación/escalado de fuentes. Medir latencia, batería, CPU/GPU en S21+ Android 15. No se ejecutaron pruebas instrumentadas en un teléfono.

No se publica la rama, no se modifica main, no se ejecuta GitHub Actions y no se genera APK.

## Validación local

Se ejecuta `testDebugUnitTest lintDebug --continue --no-daemon` con JDK 21 y SDK Android existente, sin `assembleDebug`, publicación ni GitHub Actions. Resultado verificado al terminar: 137 pruebas, cero fallos, cero errores y cero omitidas; incluye las 98 originales y 39 adicionales. Android Lint: cero errores, 85 advertencias y una sugerencia. Las advertencias no se han ocultado ni desactivado. Se comprobó también `git diff --check`.

Las pruebas nuevas cubren: activación aislada y continua, preservación de parámetros y segmentos Vosk, rechazo de ruido/impulsos y baja confianza, sensibilidad acústica efectiva, límites de frase y silencio inicial, cambios de ajustes y persistencia, calibración con y sin confianza disponible, calidad insuficiente y falsas coincidencias, límites y recuperación de micrófono, rótulos/tamaño/profundidad del orbe, escucha superior a ocho segundos e integración con el coordinador offline sin llamadas al proveedor. Las pruebas previas de permisos, ciclo de vida y un solo overlay continúan en la suite. No se utiliza audio real de un dispositivo para medir exactitud de Vosk.

La confianza utilizada procede exclusivamente de `conf` de las palabras de activación, solicitando la salida por palabra del reconocedor de mejor hipótesis. Se ignora la puntuación global de alternativas, que no es una probabilidad normalizada. Si no hay confianza válida, se informa como no disponible; las variantes no canónicas no activan sin ella.

El watchdog sin paquetes también usa el presupuesto de recuperación: cinco reintentos acotados; después requiere intervención del usuario. Los plazos de carga/preparación se distinguen del tiempo real de captura. No se afirma latencia, batería ni compatibilidad física medidas.

## Archivos de implementación y pruebas

- `app/src/main/java/com/example/engine/AdisEngine.kt`
- `app/src/main/java/com/example/service/WakeWordForegroundService.kt`
- `app/src/main/java/com/example/ui/components/AdisOverlayOrb.kt`
- `app/src/main/java/com/example/ui/components/AssistantOrb.kt`
- `app/src/main/java/com/example/ui/components/EnergyOrbView.kt`
- `app/src/main/java/com/example/ui/components/OrbPanelView.kt`
- `app/src/main/java/com/example/ui/components/OrbPresentation.kt`
- `app/src/main/java/com/example/ui/overlay/OrbOverlayManager.kt`
- `app/src/main/java/com/example/ui/screens/SettingsScreen.kt`
- `app/src/main/java/com/example/ui/screens/VoiceTuningCards.kt`
- `app/src/main/java/com/example/util/WakeCalibration.kt`
- `app/src/main/java/com/example/util/WakeWordMatcher.kt`
- `app/src/main/java/com/example/voice/AdisVoiceManager.kt`
- `app/src/main/java/com/example/voice/OfflineCommandInput.kt`
- `app/src/main/java/com/example/voice/session/ContinuousVoiceSession.kt`
- `app/src/main/java/com/example/voice/session/MicrophoneRecovery.kt`
- `app/src/main/java/com/example/voice/session/VoiceCalibrationController.kt`
- `app/src/main/java/com/example/voice/session/VoiceCalibrationSession.kt`
- `app/src/main/java/com/example/voice/session/VoiceSettings.kt`
- `app/src/main/java/com/example/voice/session/VoskTranscriptParser.kt`
- `app/src/test/java/com/example/ui/components/EnergyOrbRendererTest.kt`
- `app/src/test/java/com/example/ui/components/OrbPresentationTest.kt`
- `app/src/test/java/com/example/voice/OfflineInputRecoveryTest.kt`
- `app/src/test/java/com/example/voice/session/ContinuousOfflineIntegrationTest.kt`
- `app/src/test/java/com/example/voice/session/ContinuousVoiceSessionTest.kt`
- `app/src/test/java/com/example/voice/session/MicrophoneRecoveryTest.kt`
- `app/src/test/java/com/example/voice/session/VoiceCalibrationSessionTest.kt`
- `app/src/test/java/com/example/voice/session/VoiceSettingsStoreTest.kt`
- `app/src/test/java/com/example/voice/session/VoskTranscriptParserTest.kt`

## Antes de una futura entrega autorizada

Esta rama local parte directamente de e2c393d y conserva la base offline-first. El workflow de la beta anterior sigue sin tocarse; antes de una publicación futura deberá revisarse su filtro de rama y el commit esperado para asegurar que compile esta actualización, no una beta antigua. No se ha ejecutado ni autorizado ahora esa entrega. El commit final se consulta con `git log -1` en la rama local.

El resultado final de Vosk puede rectificar un parcial: si revoca la activación o entrega confianza insuficiente, se cancela la orden y se retoma la escucha. La confianza de un segmento posterior de comando no sustituye la confianza de la activación. Se añadieron pruebas de estas tres situaciones.

Nota de entorno: KSP emitió una excepción AWT al cerrar componentes internos de IntelliJ en algunas ejecuciones; no falló ninguna tarea y la validación final terminó con BUILD SUCCESSFUL y código 0. No corresponde a una excepción observada en Android.
