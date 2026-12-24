# DOCSpeak

Motor de texto a voz para Android, sin conexión, derivado de [SherpaTTS](https://github.com/woheller69/ttsengine) 3.5 (© woheller69, GPLv3).

**Qué cambia:** en español, antes de llegar a la voz, el texto pasa por `SpanishNormalizer.java`, que escribe en letra cifras, fechas, horas, importes, unidades, ordinales, números romanos, abreviaturas y siglas sin vocales. Así las voces de Coqui, que solo conocen letras, dejan de saltárselos. Se puede desactivar en la pantalla principal.

Se instala junto a SherpaTTS (identificador `es.doc.docspeak`).

## Uso
1. Abre DOCSpeak y descarga la voz `es-css10` (sección Coqui).
2. En Ajustes de Android → Salida de texto a voz, elige DOCSpeak.

## Pruebas
`test/SpanishNormalizerTest.java` se ejecuta con cualquier JDK (ver `.github/workflows/apk.yml`).

Licencia: GPLv3. El README original está en `README-SherpaTTS.md`.
