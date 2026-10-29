# README Privado — Arquitectura y Políticas de Privacidad de Adis

## 1. Arquitectura de Privacidad (Local First)
Adis procesa la gran mayoría de las operaciones directamente en el dispositivo:
- **Reconocimiento de voz offline:** Mediante Vosk y Web Speech API.
- **Base de datos local:** Todo el historial de chat, memorias, recordatorios y preferencias del usuario se almacena localmente en SQLite/Room (`adis_assistant.db`), la cual está explícitamente excluida de las copias de seguridad en la nube (`backup_rules.xml` y `data_extraction_rules.xml`).
- **Minimización de datos:** Antes de enviar cualquier consulta a servicios externos (Gemini), se enmascaran números de teléfono, correos electrónicos y datos sensibles.

## 2. Configuración del Proxy Segura (ProxyGeminiBackend)
Para entornos de producción públicos donde no se debe exponer la API Key de Gemini en el APK:
1. Desplegar un servidor proxy ligero (Node.js/Express o Cloud Functions) que reciba solicitudes autenticadas desde la app de Adis.
2. Configurar la URL del proxy en las variables de entorno de la aplicación.
3. El servidor proxy reenvía la petición a la API oficial de Google Gemini usando la clave privada almacenada de forma segura en el servidor.

## 3. Cumplimiento con Políticas de Google Play
- **AccessibilityService (`AdisAccessibilityService`):** Utilizada exclusivamente para automatizar la pulsación del botón "Enviar" en WhatsApp cuando el usuario dicta un mensaje por voz, mejorando la accesibilidad manos libres. No recopila datos con fines de marketing ni monitorea la actividad del usuario fuera de la interacción de mensajería solicitada.
- **NotificationListenerService (`AdisNotificationListenerService`):** Permite leer y responder notificaciones de chat entrantes para lectura y respuesta por voz bajo consentimiento explícito del usuario.
- **SYSTEM_ALERT_WINDOW:** Empleada para mostrar el orbe flotante interactivo sobre otras aplicaciones cuando Adis está activa en segundo plano.
