# FridaMusic™ V3 — Fase 4.1

Revisión estática del código y recursos, sin compilaciones, tests, linters ni pruebas manuales. Rama backup/beta-v3-20261207; árbol limpio al comenzar. Sin commits, push, PR, releases ni modificación de master.

## Cambios y pantallas

- Discord: etiquetas GitHub, botón predeterminado, error de autorización, identidad Gateway y nombres de imágenes enviadas con FridaMusic. Solo se normaliza el segundo botón si conserva exactamente Open Mochy y destino MOCHY. Preferencias y personalizaciones restantes intactas; la siguiente escritura de ajustes persiste la normalización.
- Rich Presence: URLs main → master y logo fridamusic.png copiado del isotipo oficial sin transformación. La vista previa ya utiliza un logo oficial. El archivo mochy.png permanece por compatibilidad de enlaces.
- Traducciones: cambios puntuales de marca en 36 carpetas de idiomas. Discord, avisos de imágenes, importación de backups/CSV, restauración en onboarding, sesión de scrobbling y aviso de dispositivo inaccesible. No se cambian claves ni placeholders.
- Historial importado: Played in FridaMusic, preservando origin="mochy". Vinculación de dispositivos: nombres anunciados y errores con FridaMusic, sin cambiar protocolos.
- Copias: reconocimiento de mochy-computer- y fridamusic-computer-. Ordenación y comparación del cursor sin prefijo de marca para no omitir archivos nuevos tras migrar. No se renombra ni borra información anterior; el emisor externo queda pendiente de migración coordinada.
- Callbacks activos centralizados en Gradle/BuildConfig y placeholders del manifiesto; siguen usando los esquemas anteriores. El marcador sin credenciales cambia a fridamusic-discord-unset.

Revisados Ajustes/Integraciones, Discord y vista previa, BackupScreen, BackupScheduleCards, RestoreBackupSheet, WebDavSignInSheet, CloudBackupManager, CloudAccountStore, CloudOAuth, CloudSignIn, CloudLoginActivity, BackupCloud, ReturningPages y OnboardingCloud. Dropbox, WebDAV, restauración y programación ya usan marca correcta en las rutas revisadas. OneDrive sigue oculto. No se observó la app en ejecución.

## Compatibilidad

Se conservan FridaMusic Backups y lectura de Mochy Backups, ambos prefijos de ZIP, limpieza automática limitada a nuevas copias propias, mochy-transfer, paquetes, preferencias, enum MOCHY, recursos, cabeceras X-Mochy-*, tipos de descubrimiento, MIME y etiquetas criptográficas. Music/Mochy es una carpeta real de ComputerCopy; su aviso se conserva. Mochy’s Bar identifica un servicio externo, no se renombra como propio. Créditos y atribuciones intactos. PKCE, state, cifrado y sandbox sin cambios.

## OAuth pendiente

| Proveedor | Pendiente |
| --- | --- |
| Discord | DISCORD_CLIENT_ID ausente/vacío en local.properties. ID original encontrado en master remoto: 1543937368900370554. Confirmar propiedad, scope sdk.social_layer_presence y callback discord-1543937368900370554:/authorize/callback antes de configurarlo. No activado. |
| Dropbox | DROPBOX_APP_KEY ausente/vacío. Verificar aplicación propia, App Folder, permisos y mochy-backup://dropbox. Cambiar de aplicación puede cambiar la carpeta accesible y requiere nueva autorización; no reutilizar tokens con otra App Key. |
| OneDrive | ONEDRIVE_CLIENT_ID ausente/vacío. Verificar aplicación pública, PKCE, permisos y mochy-backup://onedrive. Después añadir CloudKind.OneDrive en ShownClouds y OnboardingClouds. CloudShare excluye OneDrive para ordenadores; habilitar backups no resuelve esa limitación. |
| WebDAV | Sin Client ID; HTTPS, credenciales y carpetas compatibles conservados. |
| Módulos | mochy-modules://signed-in permanece. Un nuevo esquema requiere coordinación con backend y actividad receptora. |

build.yml, build_pr.yml y release.yml referencian los tres GitHub Secrets. Su existencia y valores no fueron verificados: el conector no permite consultar Secrets. Gradle prioriza local.properties sobre entorno; una propiedad presente pero vacía puede impedir el fallback. No se cambió esa precedencia ni los workflows.

El master local y origin/master local están desactualizados respecto al master remoto consultado, 30888a5454e79337d4a0685eece7bd9f9893e5d8. No se hizo checkout, fetch ni merge.

## Privacidad de imágenes

UploadedPictures envía imágenes elegidas y portadas locales convertidas a PNG/JPEG; SpinningArtwork envía GIF de portadas/artistas; CanvasGif envía GIF de Canvas/covers animados. PictureHosts intenta Uguu, Catbox y Litterbox. Discord también recibe URLs de imágenes web.

El código asigna reutilización de 3 horas a Uguu, 30 días a Catbox y 72 horas a Litterbox. Los 30 días son caché de la app, NO una orden de borrado: el código describe Catbox como persistente. No se verificaron políticas actuales ni se garantiza borrado remoto. Los servidores reciben imágenes y datos de conexión; quien obtenga la URL puede acceder al contenido. Desactivar Presence o cerrar sesión no borra necesariamente las copias externas.

Los avisos existentes mencionan alojamiento externo, pero algunos solo Uguu; no explican todos los fallbacks ni su retención. No se encontró consentimiento separado por proveedor. Recomendación posterior: consentimiento informado antes de subir contenido local y explicación de destinos/retención. Servicios y fallback sin cambios.

## Google Drive — plan mínimo Fase 4.4

Upstream consultado: ba940bbda85a1e473e7750b1dafeee191bbd6297. No se incorporó código.

1. Portar GoogleDriveCloud.kt, GoogleDriveLogin.kt y GoogleDriveSignIn.kt real de src/debug más sustituto src/noDriveBackup. Adaptar capacidades GMS/FOSS y perfiles LOCAL/GITHUB/PLAY, sin copiar ciegamente la limitación debug.
2. Portar modules/google-drive-backup: REST con drive.appdata y appDataFolder. Upstream usa OkHttp 5.3.2, kotlinx-serialization-json 1.6.3, Kotlin JVM 2.3.10, toolchain 21 y target 1.8. Alinear versiones locales al portar. JUnit 4.13.2 y MockWebServer 5.3.2 son de tests.
3. Integrar includeBuild, dependencia com.mochyy.mochymusic:google-drive-backup y Play Services Auth 22.0.0 solo donde corresponda.
4. Ampliar CloudKind, cuenta persistida, fábrica CloudBackupManager, ViewModel, backups/onboarding y traducciones. Revisar explícitamente CloudShare para ordenadores.
5. Preparar Drive API, proyecto OAuth y consentimiento usando package/certificados existentes. Conservar o migrar compatiblemente la propiedad mochyBackup que filtra archivos.

## Bloqueos y límites

- El master remoto V2 no contiene assets/discord/v1 de V3. Las URLs quedan preparadas, pero imágenes remotas requieren publicar esos archivos en master con autorización posterior. No se publicó nada.
- Faltan credenciales y registros externos verificados. Cambiar aplicación OAuth puede afectar sesiones y acceso a copias existentes.
- No se afirma funcionamiento validado: el propietario debe comprobar preferencias personalizadas, callbacks, backups de ambos nombres y sincronización mixta.
- La clave histórica discord_information todavía describe KizzyRPC/extracción de token; no se encontraron usos Kotlin en la beta. Solo se cambió la marca, conservando atribuciones. No representa el OAuth actual.
- Sin cambios en reproducción/audio, JioSaavn, crossmix, applicationId, SDK, versión, firma, perfiles o permisos Play.

## Fuentes

- https://github.com/jagrdev-MX/FridaMusic_OF/blob/30888a5454e79337d4a0685eece7bd9f9893e5d8/docs/discord-rich-presence.md
- https://github.com/realidkroo/Mochy-Music/tree/ba940bbda85a1e473e7750b1dafeee191bbd6297/modules/google-drive-backup

## Archivos modificados

- app/build.gradle.kts
- app/src/main/AndroidManifest.xml
- app/src/main/kotlin/com/mochyy/mochymusic/backup/BackupCloud.kt
- app/src/main/kotlin/com/mochyy/mochymusic/backup/CloudBackupManager.kt
- app/src/main/kotlin/com/mochyy/mochymusic/backup/CloudOAuth.kt
- app/src/main/kotlin/com/mochyy/mochymusic/discord/DiscordAuth.kt
- app/src/main/kotlin/com/mochyy/mochymusic/discord/DiscordGateway.kt
- app/src/main/kotlin/com/mochyy/mochymusic/discord/PresenceImages.kt
- app/src/main/kotlin/com/mochyy/mochymusic/discord/PresenceSettings.kt
- app/src/main/kotlin/com/mochyy/mochymusic/discord/SpinningArtwork.kt
- app/src/main/kotlin/com/mochyy/mochymusic/discord/UploadedPictures.kt
- app/src/main/kotlin/com/mochyy/mochymusic/importer/ServiceHistoryArchive.kt
- app/src/main/kotlin/com/mochyy/mochymusic/link/LinkPairingDoor.kt
- app/src/main/kotlin/com/mochyy/mochymusic/link/phone/PhoneLinkHost.kt
- app/src/main/kotlin/com/mochyy/mochymusic/link/phone/PhonePairing.kt
- app/src/main/kotlin/com/mochyy/mochymusic/link/tv/TvControl.kt
- app/src/main/kotlin/com/mochyy/mochymusic/link/tv/TvPairing.kt
- app/src/main/kotlin/com/mochyy/mochymusic/modules/browser/ModuleFeed.kt
- app/src/main/res/values-ar/strings.xml
- app/src/main/res/values-b+sr+Latn/strings.xml
- app/src/main/res/values-bg/strings.xml
- app/src/main/res/values-bn/strings.xml
- app/src/main/res/values-bs/strings.xml
- app/src/main/res/values-ca/strings.xml
- app/src/main/res/values-cs/strings.xml
- app/src/main/res/values-de/strings.xml
- app/src/main/res/values-el/strings.xml
- app/src/main/res/values-es-rUS/strings.xml
- app/src/main/res/values-es/mochy_strings.xml
- app/src/main/res/values-es/onboarding_strings.xml
- app/src/main/res/values-es/settings_extra_strings.xml
- app/src/main/res/values-es/settings_language.xml
- app/src/main/res/values-es/strings.xml
- app/src/main/res/values-et/strings.xml
- app/src/main/res/values-fi/strings.xml
- app/src/main/res/values-fr/strings.xml
- app/src/main/res/values-hr/strings.xml
- app/src/main/res/values-hu/strings.xml
- app/src/main/res/values-in/mochy_strings.xml
- app/src/main/res/values-in/strings.xml
- app/src/main/res/values-it/strings.xml
- app/src/main/res/values-iw/strings.xml
- app/src/main/res/values-ja/mochy_strings.xml
- app/src/main/res/values-ja/strings.xml
- app/src/main/res/values-ko/mochy_strings.xml
- app/src/main/res/values-ko/onboarding_strings.xml
- app/src/main/res/values-ko/settings_extra_strings.xml
- app/src/main/res/values-ko/settings_language.xml
- app/src/main/res/values-ko/strings.xml
- app/src/main/res/values-ko/tv_strings.xml
- app/src/main/res/values-ml/strings.xml
- app/src/main/res/values-nb-rNO/strings.xml
- app/src/main/res/values-nl/strings.xml
- app/src/main/res/values-pl/strings.xml
- app/src/main/res/values-pt-rBR/mochy_strings.xml
- app/src/main/res/values-pt-rBR/onboarding_strings.xml
- app/src/main/res/values-pt-rBR/settings_extra_strings.xml
- app/src/main/res/values-pt-rBR/settings_language.xml
- app/src/main/res/values-pt-rBR/strings.xml
- app/src/main/res/values-pt/strings.xml
- app/src/main/res/values-ro/strings.xml
- app/src/main/res/values-ru/strings.xml
- app/src/main/res/values-sk/strings.xml
- app/src/main/res/values-tr/mochy_strings.xml
- app/src/main/res/values-tr/onboarding_strings.xml
- app/src/main/res/values-tr/settings_extra_strings.xml
- app/src/main/res/values-tr/settings_language.xml
- app/src/main/res/values-tr/strings.xml
- app/src/main/res/values-uk/strings.xml
- app/src/main/res/values-vi/mochy_strings.xml
- app/src/main/res/values-vi/onboarding_strings.xml
- app/src/main/res/values-vi/settings_extra_strings.xml
- app/src/main/res/values-vi/strings.xml
- app/src/main/res/values-zh-rCN/mochy_strings.xml
- app/src/main/res/values-zh-rCN/strings.xml
- app/src/main/res/values-zh-rTW/strings.xml
- app/src/main/res/values/mochy_strings.xml
- app/src/main/res/values/onboarding_strings.xml
- app/src/main/res/values/settings_extra_strings.xml
- app/src/main/res/values/settings_language.xml
- app/src/main/res/values/strings.xml
- assets/discord/v1/fridamusic.png
- FRIDAMUSIC_PHASE_4_1.md
