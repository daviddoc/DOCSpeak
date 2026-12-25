# DOCSpeak

Motor de texto a voz para Android, sin conexión y con voces en español de España. Derivado de [SherpaTTS](https://github.com/woheller69/ttsengine) 3.5 (© woheller69, GPLv3).

- **Voces:** diez de España, más Pocket TTS, Supertonic y Kokoro, con muestra para escuchar antes de descargar. Otras apps pueden elegir cualquiera de las instaladas; la llamada «DOCSpeak» es la elegida en la app.
- **Importar:** paquetes de sherpa-onnx o voces sueltas de Piper (`ModelFiles.kt` las reconoce y las prepara).
- **Texto:** `SpanishNormalizer.java` escribe en letra cifras, fechas, horas, importes, unidades, ordinales, números romanos, abreviaturas y siglas.
- **Laura y Alejandro:** `SpanishPhonemizer.java` pasa el texto a sus fonemas.
- **Interfaz:** Ink Design System (`docs/DESIGN_SYSTEM.md`).

## Compilar y probar
Todo va en `.github/workflows/apk.yml`, que se lanza a mano con una tarea: `apk` (sin firmar), `capturas`, `emulador` (descarga voces y lee en un Android real) o `voces` (convierte y publica las de `VOCES.md`; los móviles las descargan de ahí, así que no hay que borrar esa versión).

La APK se firma aparte: la clave no está en el repositorio.

Licencia: GPLv3. El README original está en `README-SherpaTTS.md`.
