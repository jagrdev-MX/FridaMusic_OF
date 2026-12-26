# FridaMusic V3 — Claude Code

**Fuente única de reglas del proyecto: [`AGENTS.md`](AGENTS.md).** Léelo completo antes de analizar o editar código; no sustituyas sus instrucciones por este resumen.

@AGENTS.md

## Aplicación en Claude

- Comprueba rama, estado Git y archivos afectados antes de proponer cambios.
- Reutiliza implementaciones existentes antes de crear clases o servicios.
- Para código nuevo propio de FridaMusic, usa `com.jagr.fridamusic...`; conserva `com.mochyy.mochymusic...` en código heredado.
- No migres el namespace ni paquetes existentes sin autorización expresa.
- Respeta los límites sobre compilaciones, pruebas, commits y push indicados por el usuario.
- Mantén las atribuciones y compatibilidad de forks descritas en `AGENTS.md`.

Si el mecanismo `@AGENTS.md` no está disponible en el entorno, abre y lee `AGENTS.md` explícitamente.
