# FridaMusic™ V3: recursos de marca

Los PNG originales se copiaron sin modificar desde las fuentes locales oficiales.
La carpeta de la mascota y los PNG de Frida ya integrados no se modificaron.

| Carpeta | Contenido y uso |
| --- | --- |
| Principal | Isotipo a color, versiones redondas y fondo oscuro. El isotipo transparente alimenta launcher, splash y Home. |
| Monocromaticos | Copias blanca y negra de la silueta alfa de FridaFlayerdinamic2, sin redibujar el logo. Se usan en tint, notificaciones e iconos temáticos. |
| Dynamic | FridaFlayerdinamic, FridaFlayerdinamic2 y FridaPr originales. |
| Premium | Logo Premium original, archivado y sin uso en la aplicación. |

Los recursos rasterizados conservan los identificadores anteriores. Los PNG en
drawable-xxxhdpi declaran densidad 4x: 96 px equivalen a 24 dp, y 432 px a 108 dp.
El splash usa 1152 px (288 dp), con un isotipo cuadrado centrado de 576 px (144 dp).
Home usa frida_mark sin tint y una caja de 34 × 34 dp, también usada por la animación.
La mascota del launcher es una copia WebP sin pérdidas, ajustada dentro del círculo
seguro de 66 dp de un icono adaptativo de 108 dp. Los originales permanecen intactos.

nav_mochy_filled y nav_mochy_outline usan el mismo isotipo; la selección se distingue
con el tint existente. Los aliases, preferencias, tres familias y fondos no cambian.
widget_turntable_default_art toma automáticamente el nuevo ic_launcher_foreground.

Pendiente: el archivo horizontal logofmpr.png no pudo recuperarse (fallo DNS).
Los dos tv_banner.png existentes permanecen sin cambios. Los recursos icon.png,
monochrome_logo.png e ic_stat_name.png tampoco se sustituyeron: no se encontraron
referencias directas en el Kotlin/XML del módulo principal.

No se ejecutaron compilaciones, tests ni pruebas manuales. Validación pendiente
por el propietario con universalGmsDebug.
