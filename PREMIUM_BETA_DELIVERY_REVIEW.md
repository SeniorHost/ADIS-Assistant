# ADIS Premium Voice: revisión previa a entrega beta

Rama exclusiva: dev/adis-premium-continuous-voice.
Fuente Android autorizada: 6fcaaba7907f903212dbd5925c3c2fbd5062f97c.
Base offline-first: e2c393dfff59cdfb185b3da118d160144eec7ffe.

Árbol inicial limpio y fuente conservada. Esta preparación cambia solo el workflow y este informe; no modifica código Android, el orbe, comandos ni main.

## Revisión de Lint

Se inspeccionaron las 85 advertencias y la sugerencia del XML local:

- 35 avisos de nuevas versiones de dependencias y herramientas. No constituyen por sí mismos un diagnóstico de vulnerabilidad; actualizar todo introduciría cambios ajenos a esta beta.
- 24 sugerencias UseKtx: APIs equivalentes para preferencias y URI. Sin fallo de permisos, estabilidad o seguridad señalado por estos avisos.
- 9 recursos sin uso: no se eliminan funcionalidades ni recursos para esta entrega.
- 8 condiciones/carpetas SDK redundantes con minSdk 26: no bloquean Android 15.
- 7 avisos sobre forma o ubicación de iconos: afectan presentación/densidades, no el renderizador animado compartido.
- 1 etiqueta redundante del manifiesto.
- 1 aviso BatteryLife: el diagnóstico permite al usuario solicitar voluntariamente una excepción a optimizaciones de batería mediante el diálogo del sistema, con alternativa al panel de ajustes. No se aplica automáticamente ni elude el consentimiento. La distribución en Google Play necesitaría revisar sus políticas; esta entrega es una beta de pruebas. El consumo debe medirse físicamente con y sin excepción.
- 1 sugerencia UnnecessaryArrayInit: inicialización redundante de un array en LocalIntentRouter; no justifica cambiar lógica para esta entrega.

No se identificó en estos avisos un defecto crítico que requiera cambiar el código Android de la beta. No se suprimen advertencias ni se desactivan comprobaciones. Esto no equivale a una auditoría independiente de vulnerabilidades de todas las dependencias.

## Garantías del workflow

- Solo admite la rama autorizada y comprueba el SHA real del checkout contra GITHUB_SHA.
- Exige que la fuente Premium Voice y su base sean ancestros.
- Exige igualdad de app y archivos Gradle con la fuente autorizada; impide entregar la beta anterior.
- Ejecuta pruebas y Lint antes de assembleDebug; exige exactamente 137 pruebas, cero fallos, errores y omisiones, y presencia de las suites nuevas de voz/calibración/orbe y las de overlay/recuperación.
- Bloquea la APK si Lint contiene Error o Fatal.
- Compila una APK debug en runner nuevo y verifica su firma; no descarga ni reutiliza una APK anterior.
- Publica APK, manifiesto de procedencia, resumen de validación, tamaño y SHA-256. La clave de firma no se publica.
- La clave API de prueba es un marcador, no una credencial personal. La clave del usuario se configura en la app.
- El certificado debug se genera en el runner como en las betas anteriores: no se garantiza actualización sobre una instalación firmada con otro certificado. Si Android rechaza la actualización por firma, el usuario deberá decidir desinstalar la beta anterior, con pérdida de sus datos locales; conviene anotar su configuración antes.

La ejecución y los bytes del artefacto se verificarán después de la publicación autorizada de esta rama. No se afirma prueba física en Android.
