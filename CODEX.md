# FridaMusic V3 — Guía complementaria para Codex

> **Importante:** Codex suele descubrir las instrucciones del proyecto mediante `AGENTS.md`. Este archivo `CODEX.md` es una referencia complementaria y **no debe suponerse cargado automáticamente**. La fuente de verdad es [`AGENTS.md`](AGENTS.md).

## Antes de cualquier cambio

1. Leer `AGENTS.md` completo y cualquier instrucción más específica aplicable.
2. Confirmar rama, `git status`, `git diff` y alcance de la solicitud.
3. Buscar clases, funciones y servicios existentes antes de crear otros nuevos.
4. Mantener `com.mochyy.mochymusic...` en archivos heredados; usar `com.jagr.fridamusic...` para código nuevo exclusivo de FridaMusic.
5. Evitar implementaciones duplicadas, registros dobles, imports ambiguos y cambios masivos de paquetes.
6. No cambiar `namespace` ni `applicationId` sin autorización expresa.
7. Respetar licencias, atribuciones y reglas para forks del archivo maestro.
8. Validar según lo autorizado y reportar claramente qué se verificó.

## Convención breve

- **Reutilizar antes de crear.**
- **Conservar antes de migrar.**
- **No inventar rutas ni resultados.**
- **No sobrescribir cambios locales.**
- **No commit/push sin autorización explícita.**

Cuando una instrucción de este archivo parezca distinta de `AGENTS.md`, consultar el maestro y solicitar aclaración si persiste un conflicto.
