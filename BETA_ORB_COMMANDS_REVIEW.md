# Beta local: orbe compartido, comandos y consultas verificables

Base: beta anterior f2769f0. Rama de trabajo local: dev/adis-orb-commands-online-beta.
No se autoriza desde este documento publicar ramas, ejecutar workflows ni empaquetar APK.

## Arquitectura observada

MainActivity aloja Compose y navegación; AdisViewModel expone el motor singleton AdisEngine, Room y permisos. El motor ejecuta primero parsers locales, después LocalIntentRouter y finalmente GeminiManager. Vosk detecta la activación y SpeechRecognizer recoge el comando. WhatsApp combina contactos, notificaciones, accesibilidad y acceso a archivos.

Antes existían tres dibujos distintos de orbe (conversación, Compose overlay y servicio heredado). La alarma interna usa una hora fija y carece de parser de voz; varios ActionType no tienen una implementación local completa. Los recordatorios almacenados no implican que exista un aviso programado. La transcripción de archivos usa Gemini y requiere red.

## Implementación prevista para revisión

- EnergyOrbView es el renderer nativo común de ambas superficies. Reutiliza ocho Path y shaders preparados al cambiar tamaño. Geometría acotada a 96 segmentos por filamento, sin texturas/bitmaps estáticos ni filtros de desenfoque. OrbMotion define los estados y limita aproximadamente a 15 fps en reposo/error y 30 fps activo.
- onRangeStart del TTS proporciona pulsos durante la reproducción cuando el motor instalado soporta ese callback. Es sincronización por segmentos hablados, no análisis PCM ni medición de volumen. Los motores sin estos eventos mantienen el movimiento base.
- OrbOverlayManager sigue siendo el único propietario de la ventana TYPE_APPLICATION_OVERLAY. Oculta el flotante en primer plano y libera composición y lifecycle al retirarlo. El renderer deja de programar fotogramas al desconectarse, ocultarse o apagarse la pantalla.
- CommandRegistry reúne catálogo, variantes y vocabulario de llamadas, utilidades y mensajes. Comandos muestra ejemplos, requisitos, dependencia de red y estado. No presenta alarmas, avisos, linterna, ajustes o música como órdenes de voz implementadas si falta una ruta completa.
- Las llamadas requieren una frase completa; conservan partículas, tildes y nombres compuestos. Negaciones, condiciones y órdenes alternativas/encadenadas se rechazan. Abrir aplicaciones requiere coincidencia exacta y única entre aplicaciones visibles con launcher.
- Las respuestas conversacionales locales ya no usan coincidencias arbitrarias dentro de preguntas largas. Las consultas recientes tienen prioridad sobre los patrones conversacionales cuando no son consultas de mensajes o audios.
- Gemini habilita google_search en preguntas dependientes de actualidad y exige metadatos de respaldo con fuentes HTTPS. Sin respaldo explica la limitación y no muestra el resultado generado como un dato reciente. El fallback en línea solo produce respuestas de pregunta; no puede seleccionar acciones del teléfono.
- Se distinguen ausencia de clave, falta de conectividad validada, HTTP de autorización, cuota, disponibilidad, tiempo agotado y respuesta inválida. No se imprimen cuerpos del proveedor ni excepciones crudas. La transcripción lleva la clave en cabecera, no en la URL.

## Causa investigada de «necesito acceso a Internet»

El manifiesto ya incluye INTERNET y ACCESS_NETWORK_STATE. El cliente anterior pedía al modelo usar búsqueda en su instrucción, pero no enviaba la herramienta de búsqueda. Tampoco validaba metadatos de fuentes. Una API configurada permite generar respuestas, pero no prueba que el teléfono tenga red, que la clave sea aceptada, que tenga cuota ni que la herramienta esté disponible. Esta es una causa comprobable del código; sin logs del teléfono no se atribuye a ella con certeza la respuesta observada.

Referencia técnica: https://ai.google.dev/gemini-api/docs/google-search

## Límites que requieren teléfono real

No se han medido CPU, GPU, batería, fluidez, superposición en distintas marcas ni latencia/sincronía del TTS en hardware. Se necesita probar denegación/revocación de permisos, pantalla apagada, cambio entre aplicaciones, fabricantes con restricciones de batería y motores TTS con/sin eventos de reproducción.

Las consultas de actualidad requieren que la clave y el modelo permitan búsqueda; la cuota puede diferir de la generación normal. No se ha probado una clave personal en este entorno. Las pruebas HTTP usan respuestas simuladas y no certifican un dato sísmico real. La captura de voz posterior a Vosk puede depender del reconocimiento de Android y necesitar conexión.

## Validación

Comando completado con JDK 21, Gradle 9.3.1 y SDK 36.1: `gradle testDebugUnitTest lintDebug --continue --no-daemon`.

Resultado real: 61 pruebas, 0 fallos, 0 errores y 0 omitidas. Lint: 0 errores, 88 advertencias y 1 sugerencia. BUILD SUCCESSFUL.

Se cubren variantes de llamada, nombres compuestos, negación/condiciones/órdenes ambiguas, parámetros de mensajes/notas/aplicaciones, disponibilidad del catálogo, transiciones/entrada de amplitud del orbe, dibujo nativo transparente y deformación, conectividad, HTTP, tiempo agotado, respuestas inválidas, fuentes de respaldo y separación entre preguntas actuales y comandos locales. Se conserva la suite anterior y se añaden pruebas de cálculo local con tildes y rechazo de operandos inválidos.

Los tests HTTP usan un interceptor local con respuestas simuladas. No se utilizó una clave personal ni se verificó un sismo real. No hay APK generada. Los informes completos quedan en app/build/reports y app/build/test-results (archivos locales de validación, no publicados).

Durante una ejecución apareció el diagnóstico no bloqueante de KSP/IntelliJ AWT ya observado en la beta anterior. No se desactivaron pruebas ni reglas de lint para superarlo; las tareas y todas las pruebas finalizaron correctamente.

Se mantiene el cliente generateContent y los modelos anteriores documentados (gemini-3.5-flash-lite y gemini-3.8-flash). Las referencias HTTPS respaldadas se pueden abrir desde el chat; el TTS remite a ellas en pantalla.


## Revisión de advertencias previa a entrega autorizada

Se revisaron las 88 advertencias originales. Se corrigió el límite de API del tipo de servicio de micrófono (Android 11/API 30) y se garantizó por tipo Application que los singletons AdisEngine y OrbOverlayManager no retienen una Activity. No cambia la geometría, colores ni animación del orbe.

La solicitud de excepción de batería es opcional y se inicia por una acción del usuario, para la escucha continua. Se conserva su funcionalidad; esta entrega es una beta, no una publicación en tienda. Los avisos restantes son de estilo, recursos, versiones disponibles y comprobaciones de SDK redundantes. No se cambiaron dependencias ni se suprimieron reglas.

Validación local tras la revisión: 61 pruebas, 0 fallos, 0 errores, 0 omitidas. Lint: 0 errores, 85 advertencias y 1 sugerencia. Workflow restringido a dev/adis-orb-commands-online-beta, con pruebas, lint y compilación obligatorios antes de subir APK.
