# Corrección local offline-first: Galaxy S21+ / Android 15

Base examinada: b1fcf50. Rama local: fix/adis-offline-first-s21-android15.
No hay autorización para publicar esta rama ni generar una APK en esta fase.

## Causas raíz comprobables en el código

1. El parser de mensajes trataba «Abre WhatsApp» como ABRIR_CHAT sin contacto. Esa ruta podía elegir pendientes y responder «No tienes pendientes». Ahora la aplicación sin destinatario se resuelve antes de los parsers de chats; «Abre el chat de Ana» conserva su función específica.
2. Vosk detectaba la activación, pero AdisVoiceManager creaba SpeechRecognizer para el comando posterior. Tener Vosk instalado no garantizaba dictado offline. Ahora la misma captura/modelo Vosk del servicio recibe también la orden posterior a «Dime»; no se crea un reconocedor Android de red ni hay fallback silencioso a un proveedor.
3. Algunas acciones no tenían parser local ni ejecutor completo. LocalIntentRouter ejecutaba ciertas acciones y el motor ignoraba su booleano, anunciando el texto previsto aunque Android hubiera rechazado la acción. Ahora hay resoluciones tipadas, validación, resultados comprobados o solicitudes de interacción claramente identificadas.
4. El flotante dependía exclusivamente de emisiones de estado transitorias y del montaje de ComposeView/lifecycle en una ventana externa. Los errores de adjuntar la ventana se descartaban. Se sustituyó ese montaje por el mismo EnergyOrbView nativo ya aprobado, un evento explícito de wake, un propietario único y diagnóstico de permisos/estado/fallo de WindowManager. Sin una traza del Samsung no se puede atribuir el fallo físico a una única excepción histórica.
5. HTTP 429 significa rechazo de cuota del proveedor, no falta de Internet. Faltaba una pausa por Retry-After. Ahora se respeta en segundos o fecha HTTP, con 60 segundos de pausa si el encabezado no es válido/está ausente. No hay reintento automático ni cambio de clave; 429 termina la solicitud sin probar otro modelo.
6. El cliente podía enviar historial reciente junto con una pregunta externa. Ahora solo sale la pregunta explícita actual; las órdenes/contactos locales no viajan como contexto. La transcripción de audio sigue siendo una operación externa explícita y comparte la pausa de cuota.

## Separación de responsabilidades

- A: local/LocalCommandResolver.kt, LocalCommandCoordinator y LocalQueryBoundary: resolución determinista, parámetros preservados, aclaraciones, turnos de alarma/contacto y prioridad local. AndroidLocalActions ejecuta APIs permitidas; AndroidActionLauncher gestiona actividad visible o notificación con PendingIntent.
- B: voice/OfflineCommandInput.kt y WakeWordForegroundService: Vosk, propiedad exclusiva del micrófono, preparación y plazo de captura. AdisVoiceManager coordina TTS local y callbacks con generación para descartar resultados antiguos. La carga no consume los ocho segundos para hablar; existe un presupuesto global de recuperación.
- C: OrbOverlayManager y OverlayPolicy/OverlayController: instancia única, evento de wake, visibilidad, pantalla desbloqueada y diagnóstico. EnergyOrbView, OrbMotion, AssistantOrb y AdisOverlayOrb conservan el diseño aprobado.
- D: GeminiManager, OnlineQueryPolicy y ApiCooldown: solo preguntas/generación externas explícitas, errores diferenciados, fuentes verificables y cuota. Una consulta lenta no mantiene bloqueada la escucha de activación; resultados anteriores se descartan al iniciar otra interacción.

## Funciones offline y límites de ejecución

| Orden | Implementación | Requisitos / confirmación real |
|---|---|---|
| Llama/Marca/Haz una llamada/Quiero llamar a un contacto | Contactos + TelecomManager.placeCall | READ_CONTACTS y CALL_PHONE. Si falta el segundo, se ofrece el marcador con confirmación del usuario. Una solicitud aceptada no se anuncia como llamada conectada. |
| Corta/Cuelga la llamada | TelecomManager.endCall y comprobación del booleano | Android 9+ y ANSWER_PHONE_CALLS; Android puede exigir autorización adicional/default dialer. No finaliza llamadas VoIP de WhatsApp. Un rechazo se informa sin fingir éxito. |
| Abre/Inicia WhatsApp, Instagram u otra app visible | Intent de launcher, alias conocidos y coincidencia exacta/única | App instalada. Abrir la interfaz no requiere Internet; su contenido/servicios pueden requerirlo. |
| Abre la cámara / Ajustes | Acciones estándar Android, sin paquetes Samsung fijos | App compatible y restricciones del sistema. |
| Pon una alarma a las 7 / Despiértame a las siete | ACTION_SET_ALARM con hora/minuto, EXTRA_SKIP_UI=false | Reloj compatible. El usuario confirma en Reloj; no se afirma que la alarma esté creada. |
| Programa una alarma para mañana | Pide primero la hora y conserva el dato entre turnos | La API estándar no tiene una fecha única universal: se preconfigura la hora y se pide confirmar mañana en Reloj. No se introducen días de repetición semanal para fingir una fecha. |
| Enciende/Apaga la linterna | CameraManager.setTorchMode y confirmación de TorchCallback | CAMERA concedido, flash disponible/libre. Un cambio no confirmado se informa como tal. |
| Sube/Baja el volumen | STREAM_MUSIC, lectura antes y después | Volumen multimedia; respeta volumen fijo/límites/restricciones de Android. |
| Manda un SMS / Envía un mensaje de texto | Contacto único + ACTION_SENDTO/smsto, texto opcional | READ_CONTACTS y app Mensajes compatible. No necesita SEND_SMS: el usuario revisa y confirma. Enviar usa el servicio móvil/SIM, no Gemini; ADIS no afirma que se haya enviado. |

Un destinatario con varios contactos/números requiere aclaración; no se escoge el primero. Los nombres compuestos y acentos se conservan. Las negaciones, condiciones y órdenes encadenadas no se ejecutan como una acción única. Las órdenes no comprendidas se aclaran localmente; no se envían por defecto a Gemini.

Se mantienen las rutas de WhatsApp con contacto explícito, notificaciones, audios, notas, cálculo y respuestas locales existentes. WhatsApp necesita su propia conexión para entregar mensajes o establecer llamadas. Las transcripciones y preguntas externas necesitan red y cuota.

## Diagnóstico y recuperación

- En Diagnóstico se muestra estado del servicio/captura, último error, modelo/voz local, estado del overlay, permisos de cámara y finalización de llamadas.
- Si Android detuvo el servicio, el usuario debe abrir ADIS e iniciarlo de forma visible. No se fuerzan reinicios de micrófono que Android 14/15 prohíba en segundo plano.
- El flotante requiere SYSTEM_ALERT_WINDOW, pantalla encendida/desbloqueada y ADIS fuera de primer plano. El evento de wake conserva una ventana transitoria aunque los estados de TTS/escucha cambien rápidamente. No se adjuntan dos ventanas y un fallo no provoca reintentos en bucle.
- Si Android no permite abrir otra app silenciosamente desde segundo plano, se ofrece una notificación que requiere un toque. Sin permiso de notificaciones se pide continuar desde ADIS.
- Hace falta descargar una vez el modelo Vosk español. Para respuesta hablada offline también debe existir una voz española TTS instalada que no requiera red; si falta, el diagnóstico pide instalarla y la captura Vosk sigue disponible.
- El diagnóstico de wake no conserva el contenido de conversaciones captadas en segundo plano. No se añaden claves ni cuerpos del proveedor a logs. El historial local visible de la app se conserva como funcionalidad existente.

## Validación y aspectos pendientes

Resultado final real: `gradle testDebugUnitTest lintDebug --continue --no-daemon` terminó con BUILD SUCCESSFUL. Se ejecutaron 98 pruebas: 0 fallos, 0 errores y 0 omitidas. Se conservan las 61 pruebas anteriores y se añaden 37. Android Lint: 0 errores, 85 advertencias y 1 sugerencia; no se desactivaron pruebas ni reglas. Las advertencias restantes se refieren principalmente a versiones disponibles, estilo/recursos y la petición opcional de excepción de batería.

La compilación del código para pruebas fue exitosa. No se ejecutó assembleDebug ni se generó APK. Hay un diagnóstico ocasional no bloqueante heredado de KSP/IntelliJ AWT; las tareas y los XML de pruebas/lint finalizaron correctamente. Los informes locales se encuentran en app/build/reports y app/build/test-results.

Comprobaciones adicionales: git diff --check; ninguna modificación de los renderers aprobados del orbe ni de .github/workflows. No se ha publicado la rama ni modificado main. Las peticiones a Gemini de las pruebas se interceptan localmente con claves ficticias; no se utilizó ni modificó una clave personal.

Las pruebas usan JDK 21, Gradle 9.3.1, SDK de compilación 36.1 y Robolectric, incluyendo Android 15/API 35 simulado. Hay integración del pipeline de reconocimiento entregado por el transporte offline con el resolver, contactos mediante ContentProvider de prueba, intents SMS/marcador/reloj, volumen mediante AudioManager y notificaciones. Se comprueba que el proveedor no se invoca para las órdenes locales, sus fallos y aclaraciones, ni durante una pausa 429.

No se ha grabado audio en un S21+, decodificado un comando real con su modelo instalado ni mostrado una ventana real sobre otra app en ese teléfono. Quedan por comprobar: permisos OEM, pantalla bloqueada, suspensión/batería, audio/TTS, nombres pronunciados, cancelación de llamadas por política de Android, linterna con la cámara ocupada, fecha en el reloj Samsung, toque en notificaciones y aperturas de actividad desde segundo plano. No se certifican consumo, latencia ni funcionamiento físico.


## Archivos modificados o añadidos

- `.gitignore`
- `OFFLINE_FIRST_S21_REVIEW.md`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/java/com/example/commands/CommandRegistry.kt`
- `app/src/main/java/com/example/data/api/ApiCooldown.kt`
- `app/src/main/java/com/example/data/api/GeminiManager.kt`
- `app/src/main/java/com/example/data/api/OnlineQueryPolicy.kt`
- `app/src/main/java/com/example/engine/AdisEngine.kt`
- `app/src/main/java/com/example/engine/MessageIntentParser.kt`
- `app/src/main/java/com/example/local/AndroidLocalActions.kt`
- `app/src/main/java/com/example/local/LocalCommandResolver.kt`
- `app/src/main/java/com/example/service/WakeWordForegroundService.kt`
- `app/src/main/java/com/example/ui/AdisViewModel.kt`
- `app/src/main/java/com/example/ui/components/ListeningDiagnosticCard.kt`
- `app/src/main/java/com/example/ui/overlay/OrbOverlayManager.kt`
- `app/src/main/java/com/example/ui/overlay/OverlayPolicy.kt`
- `app/src/main/java/com/example/ui/screens/CommandsScreen.kt`
- `app/src/main/java/com/example/util/WhatsAppAudioHelper.kt`
- `app/src/main/java/com/example/voice/AdisVoiceManager.kt`
- `app/src/main/java/com/example/voice/OfflineCommandInput.kt`
- `app/src/test/java/com/example/data/api/ApiQuotaTest.kt`
- `app/src/test/java/com/example/data/api/GeminiNetworkTest.kt`
- `app/src/test/java/com/example/local/AndroidLocalActionsTest.kt`
- `app/src/test/java/com/example/local/LocalPipelineTest.kt`
- `app/src/test/java/com/example/local/SmsAndroid15IntegrationTest.kt`
- `app/src/test/java/com/example/ui/overlay/OverlayActivationTest.kt`
- `app/src/test/java/com/example/voice/AdisVoiceManagerLifecycleTest.kt`
- `app/src/test/java/com/example/voice/OfflineInputRecoveryTest.kt`
