# ADIS: cambios para prueba de GitHub Actions

- Se conserva el proyecto Kotlin/Android original y sus servicios de voz, WhatsApp y accesibilidad.
- Workflow ajustado a la configuración que anteriormente compiló en GitHub Actions: Ubuntu 24.04, Java 17, Gradle 9.3.1, SDK 36, firma de prueba y artefacto `ADIS-Debug-APK`.
- Nuevo reconocimiento local de órdenes como «Oye ADIS, mándale un mensaje a Amor Mío y dile te amo». No necesita Gemini para interpretar esa orden. WhatsApp sigue necesitando conexión para entregar el mensaje.
- La automatización de llamadas ya no debería pulsar llamar cuando no puede verificar el título del chat ni afirmar éxito solo por vencer un temporizador.

## Importante

**No se ha verificado una compilación completa en este entorno.** Sube el contenido del ZIP a la raíz del repositorio y ejecuta Actions. Si falla, comparte el primer error real del log.

**No se incluye APK compilado ni claves secretas.** El workflow genera una firma de depuración nueva en cada ejecución; las actualizaciones pueden requerir desinstalar la app previa y eso puede borrar sus datos. Para pruebas repetibles, guarda una clave de firma de desarrollo estable en secretos del repositorio.

La detección de «Oye ADIS» y la transcripción sin internet requieren que los motores de reconocimiento y modelos locales estén realmente instalados y funcionando; esta modificación garantiza únicamente que el *análisis de la orden de envío* no necesite Gemini.

El bloqueo de Play Protect no queda resuelto por estos cambios. No desactives protecciones como solución de distribución.
