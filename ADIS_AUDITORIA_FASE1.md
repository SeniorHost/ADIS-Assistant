# ADIS — Auditoría fase 1 (revisión estática)

## Correcciones aplicadas
- Respuesta rápida de WhatsApp: eliminada selección arbitraria de otra notificación; ahora exige coincidencia exacta y única del remitente.
- Selección automática de audio: desactivada la selección de archivos por simple cercanía temporal. Sin asociación verificable entre remitente y archivo, no se transcribe un audio potencialmente equivocado.
- Transcripción: eliminada selección de un audio de cualquier remitente cuando no se encuentra el contacto solicitado.

## Pendiente antes de usar en producción
1. Implementar vínculo verificable entre mensaje y nota de voz; como alternativa, selección explícita del archivo por el usuario.
2. Revisar el flujo de reproducción por accesibilidad y confirmar acciones en el dispositivo real.
3. Auditar permisos, ciclo de vida del servicio de micrófono, API keys y protección de datos.
4. Perfilar rendimiento de Compose y medir bloqueos del hilo principal.
5. Compilar, ejecutar tests y probar Android real; **no se ha compilado ni probado este parche**.

## Restricciones
Las notificaciones de WhatsApp no proporcionan necesariamente un URI reproducible del audio. Android limita acceso a archivos de otras aplicaciones. No se deben saltar estas restricciones.
