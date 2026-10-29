<div align="center">

# ◈ ADIS

### Tu asistente de voz para Android

**Activación por voz · Comandos locales · Automatización inteligente**

![Android](https://img.shields.io/badge/Android-Nativo-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
![Estado](https://img.shields.io/badge/Estado-En%20desarrollo-263238?style=for-the-badge)

---

### ✦ SAPPHIRE DESIGN ✦
*Diseño y desarrollo del proyecto ADIS*

</div>

## ¿Qué es ADIS?

**ADIS** es un asistente virtual nativo para Android que busca ejecutar acciones mediante la voz, con la frase de activación **«Oye ADIS»**. El proyecto combina reconocimiento de voz local, procesamiento de órdenes y funciones opcionales de IA.

## Funcionalidades en desarrollo

- **Activación por voz:** escucha de «Oye ADIS» y reconocimiento local mediante Vosk.
- **Calibración de voz:** registro de variantes de transcripción para mejorar la detección.
- **Comandos locales:** interpretación de órdenes habituales sin consultar Gemini.
- **WhatsApp:** integración mediante automatización de interfaz y permisos explícitos de Android; puede variar según la versión de WhatsApp.
- **Gemini:** consultas de IA cuando corresponda y exista una configuración válida.

> **Estado:** proyecto experimental. La compilación y las funciones deben verificarse en un dispositivo real. La automatización de WhatsApp no es una API oficial de WhatsApp y puede requerir ajustes.

## Compilar APK desde GitHub Actions

1. Abre la pestaña **Actions** de este repositorio.
2. Selecciona **Build ADIS APK**.
3. Pulsa **Run workflow** y elige la rama `main`.
4. Espera a que finalice la compilación.
5. En la ejecución, descarga el artefacto **ADIS-Debug-APK**.

El archivo descargado contiene un **APK de depuración**, no una versión de publicación para Google Play.

### Requisitos técnicos

- Android SDK 36 y Java 17 para el entorno de compilación configurado.
- Proyecto Gradle/Kotlin.
- Permisos de micrófono y otros permisos Android según la función.
- Una clave válida de Gemini solo para las funciones que usan ese servicio.

**Seguridad:** no publiques claves API, contraseñas ni archivos `.env` con secretos. Los APK firmados con claves de depuración diferentes pueden no instalarse como actualización directa.

## Documentación

Consulta `CALIBRACION_ADIS.md` y los demás documentos del repositorio para conocer las pruebas y limitaciones de la calibración.

---

<div align="center">

**ADIS · Android Voice Assistant**

**Made by SAPPHIRE DESIGN** 💎

</div>
