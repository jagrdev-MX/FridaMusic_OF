# FridaMusic V3 — Reglas maestras para agentes de desarrollo

> **Autoridad del proyecto:** este archivo rige a Codex, Claude, Gemini y otros agentes que trabajen en este repositorio. Las guías específicas (`CLAUDE.md`, `GEMINI.md`, `CODEX.md`) remiten aquí y no deben contradecirlo. Las instrucciones explícitas del usuario y las políticas de seguridad aplicables tienen prioridad cuando corresponda. Antes de editar, leer este archivo completo y cualquier `AGENTS.md` más específico en el árbol afectado.

## 1. Identidad y alcance

- Proyecto: **FridaMusic V3**, fork de **Mochy Music**.
- Repositorio oficial de FridaMusic: <https://github.com/jagrdev-MX/FridaMusic_OF>.
- Upstream de referencia: <https://github.com/realidkroo/Mochy-Music>.
- Rama de trabajo habitual: `backup/beta-v3-20261207`. **Verificar la rama real** antes de actuar; no asumir que siempre será la activa.
- `applicationId` oficial: `com.jagr.fridamusic`.
- `namespace` actual heredado en el módulo `app`: `com.mochyy.mochymusic`. **No cambiarlo por iniciativa propia**.
- Paquetes de código existentes: `com.mochyy.mochymusic` y, para código nuevo propio de FridaMusic, `com.jagr.fridamusic`. Ambos pueden convivir.
- Identidad visible: **FridaMusic**. No cambiar IDs de instalación, firmas, versionado, canales de distribución o marca sin solicitud expresa.

## 2. Atribución, licencias y forks

- Mantener `LICENSE`, `NOTICE`, avisos de copyright, atribuciones y condiciones de las licencias correspondientes. No atribuir a FridaMusic código de terceros como si fuera original.
- Reconocer claramente que FridaMusic deriva de Mochy Music y conservar las atribuciones pertinentes a Mochy, realidkroo y los proyectos anteriores o dependencias (incluidos ViviMusic y Metrolist cuando correspondan). Consultar las licencias y fuentes reales, no inventar titulares ni obligaciones.
- Un fork de **FridaMusic** debe identificar sus cambios y reconocer tanto a **FridaMusic / jagrdev-MX** como a los autores upstream y terceros según corresponda. Mantener avisos existentes y una sección visible de créditos en README y/o Acerca de, junto con `LICENSE` y `NOTICE` cuando apliquen.
- No eliminar ni vaciar este archivo durante un rebranding o fork. Los derivados pueden extender las reglas del proyecto, respetando licencias y atribuciones. No imponer restricciones incompatibles con las licencias de software libre.
- No borrar nombres antiguos de Mochy, ViviMusic, Metrolist u otros cuando sean necesarios para atribución, compatibilidad, protocolos o documentación histórica.
- No eliminar ni modificar marcadores de créditos existentes (por ejemplo, `mochy-credit`) sin comprobar primero su función y preservar el contenido y atribuciones.

## 3. Funciones gratuitas, privacidad y monetización

- No agregar anuncios ni SDKs publicitarios. No crear paywalls, suscripciones obligatorias ni ventajas funcionales condicionadas a donaciones sin una decisión explícita del responsable y revisión de las licencias aplicables.
- Las aportaciones y compras de apoyo existentes son voluntarias y no desbloquean funciones.
- **Firebase Analytics y Crashlytics están permitidos en FridaMusic V3** para métricas de uso y diagnóstico; no eliminarlos ni agregar anuncios por confundirlos con monetización. Respetar consentimiento, transparencia, políticas de privacidad y configuración de distribución aplicables.
- No introducir telemetría adicional, rastreo oculto ni nuevos permisos sin justificar su necesidad.

## 4. Regla esencial: reutilizar antes de crear

**Antes de crear cualquier clase, servicio, integración, función, ViewModel, repositorio, proveedor, componente UI o módulo nuevo:**

1. Buscar implementaciones equivalentes en **todo el repositorio**, incluidos `com.mochyy.mochymusic`, `com.jagr.fridamusic`, `modules/`, `providers/` y source sets (`main`, `gms`, `foss`, `fdroid`, `test`).
2. Comprobar si la función ya existe pero está oculta, desconectada de la UI o limitada a una variante.
3. **Preferir reutilizar, conectar o extender** la implementación existente. No crear una segunda implementación que haga lo mismo sin justificación.
4. Si se necesita un reemplazo, definir una única fuente de verdad y un plan de transición; evitar dos servicios, receptores, workers, listeners, flujos o gestores activos para la misma responsabilidad.
5. Antes de registrar componentes, revisar manifest, Hilt/DI, navegación, inicializadores y ciclos de vida para prevenir dobles registros.
6. Si existen clases homónimas en distintos paquetes, usar imports inequívocos o alias Kotlin; no confundir igualdad de nombres con duplicación funcional.
7. Informar qué se reutilizó, qué se creó y por qué.

## 5. Convención de paquetes: FridaMusic y Mochy conviven

- **Código nuevo exclusivo de FridaMusic:** declarar `package com.jagr.fridamusic...` y ubicarlo bajo la ruta correspondiente, por ejemplo `app/src/main/kotlin/com/jagr/fridamusic/features/voice/`.
- En source sets o módulos diferentes, utilizar la raíz Kotlin/Java de **ese módulo** y la estructura de paquetes que corresponda; no mover todo indiscriminadamente a `app`.
- **Código heredado existente de Mochy:** conservar su `package com.mochyy.mochymusic...`, sus rutas y sus imports al modificarlo. Se permite que código nuevo de FridaMusic lo importe y viceversa.
- No renombrar en masa `com/mochyy/mochymusic`, clases, paquetes ni carpetas; no cambiar `namespace` ni `applicationId` salvo tarea de migración expresamente aprobada y planificada.
- No duplicar clases existentes solo para que parezcan pertenecer a `com.jagr.fridamusic`.
- Al añadir una función dentro de un archivo existente, respetar el paquete de ese archivo. Para funcionalidades nuevas y autónomas, preferir el paquete FridaMusic.
- Verificar `R`, `BuildConfig`, recursos generados y referencias a componentes Android: **el paquete de una clase nueva no cambia automáticamente el namespace Gradle**.
- Conservar nombres persistentes y contratos externos (authorities, acciones de intents, esquemas Room, nombres de bases de datos, formatos de respaldo, nombres serializados, APIs de módulos) salvo migración compatible explícita.

## 6. Seguridad de cambios y Git

1. Antes de editar: revisar `git branch --show-current`, `git status --short`, `git diff`, `git diff --cached` y reglas `AGENTS.md` relevantes.
2. Respetar **todos los cambios locales**, aunque no estén confirmados. No sobrescribirlos, revertirlos, formatearlos ni moverlos por conveniencia.
3. Trabajar solo en el alcance solicitado; no hacer refactors globales, actualizaciones de dependencias ni cambios cosméticos no pedidos.
4. Inspeccionar upstream o FridaMusic V2 de forma selectiva cuando sea necesario; **nunca copiar a ciegas** código que pueda eliminar hotfixes de V3.
5. No usar `git reset --hard`, `git clean -fd`, force push ni rebase destructivo sobre trabajo ajeno.
6. No crear commits, ramas remotas, PR, releases ni hacer push sin autorización expresa para esa operación. Si el usuario autoriza publicar, verificar rama, remoto y diff antes.
7. Nunca incorporar secretos, claves, tokens, keystores, credenciales ni contenido de `local.properties` en commits, logs o respuestas.
8. No cambiar versionCode/versionName, firma, `applicationId`, permisos, CI, esquemas de datos o configuración de Play sin necesidad explícita.

## 7. Arquitectura y compatibilidad de FridaMusic V3

- Preservar reproducción Media3/ExoPlayer, calidad de audio, precarga, crossmix, navegación, UI dinámica y optimizaciones locales.
- Mantener integraciones existentes, incluidos Music Together local, Android Auto, Cast, reconocimiento musical, Discord, proveedores, backups, SAF, WebDAV, Billing y Firebase, salvo solicitud explícita.
- Las funciones pueden diferir por distribución (`LOCAL`, `GITHUB`, `PLAY`) y source set (`gms`, `foss`, etc.). No suponer que una implementación sirve para todas las variantes.
- Music Together opera actualmente en red local; no prometer sincronización perfecta ni introducir servidores remotos sin diseño y autorización.
- Preservar compatibilidad con backups y formatos anteriores, incluidas rutas heredadas cuando corresponda.
- Mantener código de integraciones ocultas si la decisión del proyecto es ocultar la UI, no eliminarlas.
- Evitar regresiones de accesibilidad, internacionalización, permisos, rendimiento, batería y privacidad.

## 8. Comprobación y comunicación

- Primero identificar las tareas Gradle disponibles (`./gradlew tasks` o inspección de scripts) y ejecutar solo las comprobaciones pertinentes **si el usuario autoriza compilaciones/pruebas**. No asumir que una tarea antigua como `compileArm64FossDebugKotlin` existe en V3.
- Si el usuario prohíbe compilar, ejecutar pruebas, ADB, logcat, commit o push, respetarlo y limitarse a revisión estática.
- Validar imports, referencias, manifest, source sets, conflictos de nombres y registros duplicados; ejecutar `git diff --check` cuando proceda.
- No afirmar que algo está probado sin ejecutarlo. Diferenciar: **implementado**, **compila**, **probado en dispositivo** y **pendiente**.
- Al finalizar, resumir archivos modificados, motivo, posibles riesgos, pruebas realizadas/no realizadas y pasos pendientes en español claro.
- Preguntar únicamente cuando una ambigüedad impida proceder con seguridad. No inventar archivos, rutas ni resultados.

## 9. Instrucciones para agentes que trabajen en forks de FridaMusic

- Detectar primero si se trabaja en el repositorio oficial o en un fork; verificar `git remote -v`, rama, licencias y cambios de identidad.
- Respetar el nombre y paquete que haya elegido el mantenedor del fork, sin sobrescribir la identidad original de FridaMusic por automatismo.
- Conservar avisos y atribuciones de FridaMusic, Mochy y terceros según las licencias aplicables. Identificar claramente las modificaciones del fork.
- No asumir que un fork puede utilizar credenciales, firmas, Firebase, Billing, OAuth, dominios, claves o servicios del proyecto oficial. Exigir configuración propia cuando sea necesaria.
- Evitar enlaces, canales de actualización y endpoints que apunten al proyecto oficial cuando deban pertenecer al fork; comprobar cada integración individualmente.
- No alterar contratos públicos ni formatos compatibles sin un plan de migración.
- No exigir atribuciones o restricciones adicionales que contradigan los derechos otorgados por las licencias aplicables.

## 10. Prioridad operativa

**Orden de decisión:** seguridad y licencias aplicables → preservar datos y trabajo existente → reutilizar implementaciones → cambios mínimos → validación verificable → informe claro.

En caso de duda, detener la operación destructiva y explicar el riesgo antes de actuar.
