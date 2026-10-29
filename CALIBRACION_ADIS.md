# ADIS — Calibración de la frase de activación

En **Ajustes > Calibrar 'Oye ADIS'**, deja la escucha activa y pronuncia la frase. Observa la última transcripción de Vosk y pulsa **Sí, dije ADIS** si corresponde; si no corresponde, pulsa **No era ADIS**. Repite unas 20 veces, variando velocidad y distancia.

- Se almacenan únicamente variantes de texto y conteos en preferencias locales. No se guarda audio ni se envía a servidores.
- Una variante se habilita al confirmarse **al menos dos veces**, sin ejemplos negativos.
- Solo se admiten variantes cortas (2–3 palabras) que comiencen por oye/oie/oy/oi/hey/ey. No se permite activar con una palabra aislada.
- Cada resultado final de Vosk puede etiquetarse una sola vez desde la interfaz.
- **Borrar calibración** revierte los ajustes locales.
- Las transcripciones que omitan completamente la palabra inicial (por ejemplo, solo «adís») no se pueden aprender con este método por seguridad.
- Esto es calibración de transcripciones, no entrenamiento de un modelo acústico. Si Vosk escucha palabras totalmente distintas o no devuelve un resultado final, hará falta mejorar el modelo acústico o integrar un detector de wake word dedicado.

## Validación pendiente

No se ha ejecutado `assembleDebug` en este entorno: falta el SDK de Android y el wrapper `gradlew` en el archivo original. Se requiere ejecutar GitHub Actions y probar la detección con el teléfono. La compilación exitosa previa no valida esta nueva versión.
