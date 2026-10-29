# ADIS: compilacion desde Chrome

1. Crea un repositorio **privado** en github.com/new, sin README inicial.
2. Descomprime este ZIP. En el repositorio, pulsa **Add file > Upload files**, arrastra los archivos y carpetas extraidos (incluida la carpeta oculta `.github`) y confirma el commit. Si Chrome no permite subir carpetas, usa github.dev o sube los archivos en grupos manteniendo las rutas.
3. En Settings > Secrets and variables > Actions > New repository secret crea `GEMINI_API_KEY` si deseas usar Gemini. **Atencion:** esta configuracion incrusta la clave en el APK de pruebas: no compartas el APK ni uses esta estrategia en una version publica. Para produccion usaremos un backend.
4. Abre Actions > ADIS - APK de pruebas > Run workflow. Tambien puede arrancar automaticamente tras subir archivos a main.
5. Si aparece verde, abre la ejecucion y descarga el artefacto `ADIS-debug-apk` desde tu Samsung. Descomprime e instala el APK.
6. Si falla, copia el texto del primer error de compilacion y compartelo en ChatGPT para corregirlo.

**Importante:** la compilacion no ha sido probada en GitHub. Las versiones de AGP, Kotlin y KSP y el SDK Android pueden necesitar ajustes. El archivo `debug.keystore` se genera de nuevo en cada ejecucion; para instalar actualizaciones sin desinstalar, habra que usar una clave persistente y protegida.
