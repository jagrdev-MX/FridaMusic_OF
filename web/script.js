const RELEASE_ENDPOINT = 'https://api.github.com/repos/jagrdev-MX/FridaMusic_OF/releases?per_page=30';
const RELEASES_URL = 'https://github.com/jagrdev-MX/FridaMusic_OF/releases';
const CHANGELOG_URL = 'https://github.com/jagrdev-MX/FridaMusic_OF/blob/master/web/release/CHANGELOG.md';
const DESKTOP_RELEASE_ENDPOINT = 'https://api.github.com/repos/jagrdev-MX/FridaMusic-Desktop-Releases/releases?per_page=100';
const DESKTOP_RELEASES_URL = 'https://github.com/jagrdev-MX/FridaMusic-Desktop-Releases/releases';

const translations = {
  es: {
    'nav.home': 'Inicio',
    'nav.identity': 'Identidad',
    'nav.features': 'Características',
    'nav.interface': 'Interfaz',
    'nav.downloads': 'Descargas',
    'nav.closedBeta': 'Beta cerrada',
    'nav.repository': 'Repositorio',
    'nav.support': 'Soporte',
    'nav.menu': 'Abrir navegación',
    'hero.download': 'Descarga oficial',
    'hero.tagline': 'Donde la elegancia y la música se encuentran. Una experiencia visual inmersiva diseñada para sentir cada nota.',
    'hero.repository': 'Repositorio',
    'hero.fridaLabs': 'Frida Labs',
    'hero.fridaWebsite': 'Sitio Frida Labs',
    'hero.support': 'Soporte Técnico',
    'identity.title': 'Identidad de Marca',
    'identity.desc': 'FridaMusic combina la elegancia del vidrio con la energía de los colores neon, creando un ecosistema visual único para tu música.',
    'features.kicker': 'Características',
    'features.title': 'Lo que ya hace FridaMusic',
    'features.subtitle': 'Funciones respaldadas por la app Android actual y su arquitectura en evolución.',
    'features.library.title': 'Biblioteca local organizada',
    'features.library.desc': 'Escanea la música del dispositivo, muestra canciones recientes y permite filtrar notas de voz para mantener la colección más limpia.',
    'features.search.title': 'Búsqueda y descubrimiento',
    'features.search.desc': 'Busca canciones, artistas y playlists, conserva historial de búsquedas y combina resultados remotos con tu biblioteca local.',
    'features.player.title': 'Reproducción fluida',
    'features.player.desc': 'Incluye play/pause, anterior, siguiente, seek, repeat, miniplayer y una vista inmersiva para controlar cada pista con claridad.',
    'features.playlists.title': 'Playlists, favoritos e historial',
    'features.playlists.desc': 'Permite crear playlists, marcar canciones como favoritas y recuperar reproducciones recientes desde una base local persistente.',
    'features.lyrics.title': 'Letras y metadatos visuales',
    'features.lyrics.desc': 'Integra carátulas, artistas, títulos y letras; cuando existen datos sincronizados, la vista de letras puede seguir la reproducción.',
    'features.design.title': 'Diseño Vitrea inmersivo',
    'features.design.desc': 'Interfaz oscura con glassmorphism, gradientes y microdetalles visuales consistentes entre inicio, biblioteca, reproductor y ajustes.',
    'features.settings.title': 'Ajustes útiles de experiencia',
    'features.settings.desc': 'Ofrece temporizador, ecualizador del sistema, tema visual, escaneo manual, filtro de notas de voz y restauración de la última sesión.',
    'features.android.title': 'Android en evolución',
    'features.android.desc': 'FridaMusic está centrada en Android y sigue creciendo: ya tiene base funcional sólida, con módulos y pantallas que continúan refinándose.',
    'interface.kicker': 'Interfaz',
    'interface.title': 'Un vistazo a FridaMusic',
    'interface.subtitle': 'Recorre la experiencia visual de la app con sus proporciones originales y una transición de cortina.',
    'interface.carousel': 'Galería de la interfaz de FridaMusic',
    'interface.previous': 'Ver imagen anterior',
    'interface.next': 'Ver imagen siguiente',
    'interface.hint': 'Desliza, usa las flechas o elige una vista para recorrer la galería.',
    'interface.slide1.title': 'Toda tu música, sin límites',
    'interface.slide1.desc': 'La identidad de FridaMusic reúne descubrimiento y reproducción en una sola experiencia.',
    'interface.slide1.alt': 'Presentación de FridaMusic con tres teléfonos y el mensaje Toda tu música sin límites',
    'interface.slide2.title': 'Home con estilo',
    'interface.slide2.desc': 'Recomendaciones por momento para encontrar el ritmo perfecto desde el inicio.',
    'interface.slide2.alt': 'Pantalla Home de FridaMusic con recomendaciones musicales por actividad',
    'interface.slide3.title': 'Navegación flotante moderna',
    'interface.slide3.desc': 'Minirreproductor y accesos principales siempre visibles y al alcance.',
    'interface.slide3.alt': 'Detalle del minirreproductor y la navegación flotante de FridaMusic',
    'interface.slide4.title': 'Todo desde un solo lugar',
    'interface.slide4.desc': 'Reproductor, letras y cola de reproducción integrados en una misma vista.',
    'interface.slide4.alt': 'Tres vistas del reproductor de FridaMusic con portada, letras y cola',
    'interface.slide5.title': 'Control y letras sincronizadas',
    'interface.slide5.desc': 'Controla cada canción y sigue la letra sin perder el ritmo.',
    'interface.slide5.alt': 'Reproductor de FridaMusic junto a una vista de letras sincronizadas',
    'interface.slide6.title': 'Descarga FridaMusic',
    'interface.slide6.desc': 'Instala la app gratis o visita el repositorio oficial del proyecto.',
    'interface.slide6.alt': 'Cartel de descarga gratuita de FridaMusic con accesos a Google Play y GitHub',
    'downloads.kicker': 'Descargas',
    'downloads.title': 'Instala FridaMusic',
    'downloads.copy': 'Elige la edición oficial para Android o Desktop, o consulta el código fuente del proyecto.',
    'downloads.platform': 'Plataforma',
    'downloads.android': 'Android',
    'downloads.desktop': 'FridaMusic Desktop',
    'downloads.available': 'Disponible',
    'downloads.openSource': 'Open Source',
    'downloads.requirements': 'Requisito',
    'downloads.requirementsValue': 'Android API 24+',
    'downloads.distribution': 'Distribución',
    'downloads.distributionValue': 'Google Play',
    'downloads.platforms': 'Plataformas',
    'downloads.windows': 'Windows',
    'downloads.macos': 'macOS',
    'downloads.linux': 'Linux',
    'downloads.googlePlay': 'Google Play',
    'downloads.androidReleases': 'GitHub Releases',
    'downloads.versionLabel': 'Versión actual',
    'downloads.loading': 'Buscando versión...',
    'downloads.readyWithApk': 'APK disponible.',
    'downloads.readyWithoutApk': 'Esta versión no incluye APK.',
    'downloads.empty': 'Sin releases públicas por ahora.',
    'downloads.error': 'GitHub no respondió. Abre Releases para descargar.',
    'downloads.downloadApk': 'Descargar APK',
    'downloads.unavailable': 'APK no disponible',
    'downloads.releases': 'Ver releases',
    'downloads.changelog': 'Ver changelog',
    'downloads.previous': 'Versiones anteriores',
    'downloads.desktopLoading': 'Buscando versión Rust...',
    'downloads.desktopReady': 'Versión Rust disponible.',
    'downloads.desktopEmpty': 'Sin releases Rust públicas por ahora.',
    'downloads.desktopError': 'GitHub no respondió. Abre Releases para descargar.',
    'downloads.downloadDesktop': 'Descargar FridaMusic Desktop',
    'downloads.downloadWindows': 'Descargar para Windows',
    'downloads.downloadMacos': 'Descargar para macOS',
    'downloads.downloadLinux': 'Descargar para Linux',
    'downloads.latestRelease': 'Ver última release',
    'downloads.viewAllVersions': 'Ver todas las versiones',
    'downloads.sourceCode': 'Código fuente',
    'downloads.github': 'GitHub',
    'downloads.sourceCopy': 'Explora el proyecto, revisa el código y sigue su desarrollo público en GitHub.',
    'downloads.viewSource': 'Ver código en GitHub',
    'beta.kicker': 'Programa de pruebas',
    'beta.title': 'Acceso beta cerrada',
    'beta.copy': 'Solicita acceso anticipado a FridaMusic y ayuda a probar las próximas versiones antes de su lanzamiento público.',
    'beta.bannerAlt': 'FridaMusic, programa de beta cerrada',
    'beta.status': 'Inscripción mediante solicitud',
    'beta.infoTitle': 'Cómo solicitar acceso',
    'beta.infoCopy': 'El acceso se gestiona con el formulario oficial que aparece en esta misma sección.',
    'beta.step1Title': 'Completa tus datos',
    'beta.step1Copy': 'Usa el correo de la cuenta de Google Play con la que participarás.',
    'beta.step2Title': 'Envía la solicitud',
    'beta.step2Copy': 'Revisa que la información sea correcta antes de enviarla.',
    'beta.step3Title': 'Espera la confirmación',
    'beta.step3Copy': 'El equipo revisará la solicitud y te indicará los siguientes pasos si se habilita tu acceso.',
    'beta.action': 'Llenar formulario',
    'beta.note': 'Enviar el formulario no activa el acceso de forma inmediata ni garantiza un lugar.',
    'beta.formKicker': 'Solicitud de acceso',
    'beta.formTitle': 'Formulario de beta cerrada',
    'beta.formCopy': 'Completa la solicitud aquí para terminar el proceso sin salir de FridaMusic.',
    'beta.formFrameTitle': 'Formulario de acceso a la beta cerrada de FridaMusic',
    'support.kicker': 'Soporte',
    'support.title': 'Ayuda y seguimiento',
    'support.copy': '¿Necesitas ayuda? Escríbenos o abre un issue en GitHub. Indica tu versión, dispositivo y qué ocurrió para que podamos revisarlo.',
    'support.emailTitle': 'Soporte directo',
    'support.emailCopy': 'Usa el correo oficial ya publicado en la landing para consultas de soporte.',
    'support.emailAction': 'Escribir por correo',
    'support.issuesTitle': 'Incidencias',
    'support.issuesCopy': 'Reporta problemas o mejoras en el tablero público de issues del repositorio.',
    'support.issuesAction': 'Abrir issues',
    'support.privacyTitle': 'Política de privacidad',
    'support.privacyCopy': 'Consulta cómo FridaMusic accede, almacena y transmite datos según el comportamiento verificable del proyecto.',
    'support.privacyAction': 'Consultar política',
    'team.title': 'Equipo',
    'team.roleCeo': 'CEO DEV',
    'team.roleCoFounder': 'Co-fundador Dev',
    'team.accountantTitle': 'Contador y técnico en sistemas',
    'team.softwareTitle': 'Ingeniero de software',
    'team.profile': 'Ver perfil',
    'footer.copy': '© 2026 Frida Labs MX. Hecho con pasión por el diseño.',
  },
  en: {
    'nav.home': 'Home',
    'nav.identity': 'Identity',
    'nav.features': 'Features',
    'nav.interface': 'Interface',
    'nav.downloads': 'Downloads',
    'nav.closedBeta': 'Closed beta',
    'nav.repository': 'Repository',
    'nav.support': 'Support',
    'nav.menu': 'Open navigation',
    'hero.download': 'Official Download',
    'hero.tagline': 'Where elegance and music meet. An immersive visual experience designed to feel every note.',
    'hero.repository': 'Repository',
    'hero.fridaLabs': 'Frida Labs',
    'hero.fridaWebsite': 'Frida Labs Website',
    'hero.support': 'Technical Support',
    'identity.title': 'Brand Identity',
    'identity.desc': 'FridaMusic combines glass-like elegance with neon energy to create a distinctive visual ecosystem for your music.',
    'features.kicker': 'Features',
    'features.title': 'What FridaMusic already does',
    'features.subtitle': 'Functions backed by the current Android app and its evolving architecture.',
    'features.library.title': 'Organized local library',
    'features.library.desc': 'Scans device music, shows recent songs, and can filter voice notes to keep the collection cleaner.',
    'features.search.title': 'Search and discovery',
    'features.search.desc': 'Search songs, artists, and playlists, keep search history, and combine remote results with the local library.',
    'features.player.title': 'Fluid playback',
    'features.player.desc': 'Includes play/pause, previous, next, seek, repeat, miniplayer, and an immersive view to control each track clearly.',
    'features.playlists.title': 'Playlists, favorites, and history',
    'features.playlists.desc': 'Create playlists, mark songs as favorites, and recover recent playback from persistent local storage.',
    'features.lyrics.title': 'Lyrics and visual metadata',
    'features.lyrics.desc': 'Integrates artwork, artists, titles, and lyrics; when synced data exists, the lyrics view can follow playback.',
    'features.design.title': 'Immersive Vitrea design',
    'features.design.desc': 'Dark interface with glassmorphism, gradients, and visual micro-details across home, library, player, and settings.',
    'features.settings.title': 'Useful experience settings',
    'features.settings.desc': 'Offers timer, system equalizer, visual theme, manual scan, voice-note filtering, and last-session restore.',
    'features.android.title': 'Android in evolution',
    'features.android.desc': 'FridaMusic is Android-first and still growing: it already has a solid functional base while modules and screens keep being refined.',
    'interface.kicker': 'Interface',
    'interface.title': 'A look at FridaMusic',
    'interface.subtitle': 'Explore the app experience in its original proportions with a curtain-style transition.',
    'interface.carousel': 'FridaMusic interface gallery',
    'interface.previous': 'View previous image',
    'interface.next': 'View next image',
    'interface.hint': 'Swipe, use the arrows, or choose a view to explore the gallery.',
    'interface.slide1.title': 'All your music, without limits',
    'interface.slide1.desc': 'FridaMusic brings discovery and playback together in one visual experience.',
    'interface.slide1.alt': 'FridaMusic presentation with three phones and the message All your music without limits',
    'interface.slide2.title': 'A stylish Home',
    'interface.slide2.desc': 'Recommendations for every moment help you find the perfect rhythm from the start.',
    'interface.slide2.alt': 'FridaMusic Home screen with music recommendations by activity',
    'interface.slide3.title': 'Modern floating navigation',
    'interface.slide3.desc': 'The mini player and main destinations remain visible and within reach.',
    'interface.slide3.alt': 'Close-up of the FridaMusic mini player and floating navigation',
    'interface.slide4.title': 'Everything in one place',
    'interface.slide4.desc': 'Player, lyrics, and playback queue come together in a single view.',
    'interface.slide4.alt': 'Three FridaMusic player views featuring artwork, lyrics, and queue',
    'interface.slide5.title': 'Controls and synced lyrics',
    'interface.slide5.desc': 'Control every song and follow the lyrics without missing the beat.',
    'interface.slide5.alt': 'FridaMusic player beside a synchronized lyrics view',
    'interface.slide6.title': 'Download FridaMusic',
    'interface.slide6.desc': 'Install the app for free or visit the project official repository.',
    'interface.slide6.alt': 'Free FridaMusic download poster with Google Play and GitHub access',
    'downloads.kicker': 'Downloads',
    'downloads.title': 'Install FridaMusic',
    'downloads.copy': 'Choose the official Android or Desktop edition, or explore the project source code.',
    'downloads.platform': 'Platform',
    'downloads.android': 'Android',
    'downloads.desktop': 'FridaMusic Desktop',
    'downloads.available': 'Available',
    'downloads.openSource': 'Open Source',
    'downloads.requirements': 'Requirement',
    'downloads.requirementsValue': 'Android API 24+',
    'downloads.distribution': 'Distribution',
    'downloads.distributionValue': 'Google Play',
    'downloads.platforms': 'Platforms',
    'downloads.windows': 'Windows',
    'downloads.macos': 'macOS',
    'downloads.linux': 'Linux',
    'downloads.googlePlay': 'Google Play',
    'downloads.androidReleases': 'GitHub Releases',
    'downloads.versionLabel': 'Current version',
    'downloads.loading': 'Checking version...',
    'downloads.readyWithApk': 'APK available.',
    'downloads.readyWithoutApk': 'No APK in this release.',
    'downloads.empty': 'No public releases yet.',
    'downloads.error': 'GitHub did not respond. Open Releases to download.',
    'downloads.downloadApk': 'Download APK',
    'downloads.unavailable': 'APK unavailable',
    'downloads.releases': 'View releases',
    'downloads.changelog': 'View changelog',
    'downloads.previous': 'Previous versions',
    'downloads.desktopLoading': 'Checking Rust version...',
    'downloads.desktopReady': 'Rust release available.',
    'downloads.desktopEmpty': 'No public Rust releases yet.',
    'downloads.desktopError': 'GitHub did not respond. Open Releases to download.',
    'downloads.downloadDesktop': 'Download FridaMusic Desktop',
    'downloads.downloadWindows': 'Download for Windows',
    'downloads.downloadMacos': 'Download for macOS',
    'downloads.downloadLinux': 'Download for Linux',
    'downloads.latestRelease': 'View latest release',
    'downloads.viewAllVersions': 'View all versions',
    'downloads.sourceCode': 'Source code',
    'downloads.github': 'GitHub',
    'downloads.sourceCopy': 'Explore the project, review the code, and follow its public development on GitHub.',
    'downloads.viewSource': 'View source on GitHub',
    'beta.kicker': 'Testing program',
    'beta.title': 'Closed beta access',
    'beta.copy': 'Request early access to FridaMusic and help test upcoming versions before their public release.',
    'beta.bannerAlt': 'FridaMusic closed beta program',
    'beta.status': 'Application required',
    'beta.infoTitle': 'How to request access',
    'beta.infoCopy': 'Access is managed through the official form shown in this same section.',
    'beta.step1Title': 'Complete your details',
    'beta.step1Copy': 'Use the email for the Google Play account you will use to participate.',
    'beta.step2Title': 'Submit your application',
    'beta.step2Copy': 'Check that your information is correct before sending it.',
    'beta.step3Title': 'Wait for confirmation',
    'beta.step3Copy': 'The team will review the application and share the next steps if your access is enabled.',
    'beta.action': 'Fill out the form',
    'beta.note': 'Submitting the form does not activate access immediately or guarantee a place.',
    'beta.formKicker': 'Access application',
    'beta.formTitle': 'Closed beta form',
    'beta.formCopy': 'Complete your application here to finish the process without leaving FridaMusic.',
    'beta.formFrameTitle': 'FridaMusic closed beta access form',
    'support.kicker': 'Support',
    'support.title': 'Help and tracking',
    'support.copy': 'Need help? Email us or open a GitHub issue. Include your version, device and what happened so we can look into it.',
    'support.emailTitle': 'Direct support',
    'support.emailCopy': 'Use the official email already published on the landing page for support questions.',
    'support.emailAction': 'Send email',
    'support.issuesTitle': 'Issues',
    'support.issuesCopy': 'Report problems or improvements in the repository public issues board.',
    'support.issuesAction': 'Open issues',
    'support.privacyTitle': 'Privacy policy',
    'support.privacyCopy': 'Learn how FridaMusic accesses, stores, and transmits data based on the project\'s verifiable behavior.',
    'support.privacyAction': 'View policy',
    'team.title': 'Team',
    'team.roleCeo': 'CEO DEV',
    'team.roleCoFounder': 'Co-founder Dev',
    'team.accountantTitle': 'Accountant & Systems Tech',
    'team.softwareTitle': 'Software Engineer',
    'team.profile': 'View profile',
    'footer.copy': '© 2026 Frida Labs MX. Made with passion for design.',
  },
  pt: {
    'nav.home': 'Início',
    'nav.identity': 'Identidade',
    'nav.features': 'Características',
    'nav.interface': 'Interface',
    'nav.downloads': 'Downloads',
    'nav.closedBeta': 'Beta fechada',
    'nav.repository': 'Repositório',
    'nav.support': 'Suporte',
    'nav.menu': 'Abrir navegação',
    'hero.download': 'Download oficial',
    'hero.tagline': 'Onde elegância e música se encontram. Uma experiência visual imersiva criada para sentir cada nota.',
    'hero.repository': 'Repositório',
    'hero.fridaLabs': 'Frida Labs',
    'hero.fridaWebsite': 'Site da Frida Labs',
    'hero.support': 'Suporte técnico',
    'identity.title': 'Identidade da Marca',
    'identity.desc': 'FridaMusic combina a elegância do vidro com a energia dos tons neon para criar um ecossistema visual único para sua música.',
    'features.kicker': 'Características',
    'features.title': 'O que FridaMusic já faz',
    'features.subtitle': 'Funções respaldadas pelo app Android atual e por sua arquitetura em evolução.',
    'features.library.title': 'Biblioteca local organizada',
    'features.library.desc': 'Escaneia as músicas do dispositivo, mostra faixas recentes e permite filtrar notas de voz para manter a coleção mais limpa.',
    'features.search.title': 'Busca e descoberta',
    'features.search.desc': 'Busca músicas, artistas e playlists, mantém histórico de busca e combina resultados remotos com a biblioteca local.',
    'features.player.title': 'Reprodução fluida',
    'features.player.desc': 'Inclui play/pause, anterior, próxima, seek, repeat, miniplayer e uma visão imersiva para controlar cada faixa com clareza.',
    'features.playlists.title': 'Playlists, favoritos e histórico',
    'features.playlists.desc': 'Permite criar playlists, marcar músicas como favoritas e recuperar reproduções recentes a partir de armazenamento local persistente.',
    'features.lyrics.title': 'Letras e metadados visuais',
    'features.lyrics.desc': 'Integra capas, artistas, títulos e letras; quando há dados sincronizados, a visão de letras pode acompanhar a reprodução.',
    'features.design.title': 'Design Vitrea imersivo',
    'features.design.desc': 'Interface escura com glassmorphism, gradientes e microdetalhes visuais em início, biblioteca, player e ajustes.',
    'features.settings.title': 'Ajustes úteis de experiência',
    'features.settings.desc': 'Oferece temporizador, equalizador do sistema, tema visual, escaneamento manual, filtro de notas de voz e restauração da última sessão.',
    'features.android.title': 'Android em evolução',
    'features.android.desc': 'FridaMusic é focado primeiro em Android e continua crescendo: já possui uma base funcional sólida enquanto módulos e telas seguem sendo refinados.',
    'interface.kicker': 'Interface',
    'interface.title': 'Um olhar para FridaMusic',
    'interface.subtitle': 'Explore a experiência do app em suas proporções originais com uma transição de cortina.',
    'interface.carousel': 'Galeria da interface do FridaMusic',
    'interface.previous': 'Ver imagem anterior',
    'interface.next': 'Ver próxima imagem',
    'interface.hint': 'Deslize, use as setas ou escolha uma vista para explorar a galeria.',
    'interface.slide1.title': 'Toda a sua música, sem limites',
    'interface.slide1.desc': 'O FridaMusic reúne descoberta e reprodução em uma única experiência visual.',
    'interface.slide1.alt': 'Apresentação do FridaMusic com três celulares e a mensagem Toda a sua música sem limites',
    'interface.slide2.title': 'Home com estilo',
    'interface.slide2.desc': 'Recomendações para cada momento ajudam a encontrar o ritmo perfeito desde o início.',
    'interface.slide2.alt': 'Tela Home do FridaMusic com recomendações musicais por atividade',
    'interface.slide3.title': 'Navegação flutuante moderna',
    'interface.slide3.desc': 'O miniplayer e os principais destinos permanecem visíveis e ao alcance.',
    'interface.slide3.alt': 'Detalhe do miniplayer e da navegação flutuante do FridaMusic',
    'interface.slide4.title': 'Tudo em um só lugar',
    'interface.slide4.desc': 'Player, letras e fila de reprodução integrados em uma única vista.',
    'interface.slide4.alt': 'Três vistas do player do FridaMusic com capa, letras e fila',
    'interface.slide5.title': 'Controles e letras sincronizadas',
    'interface.slide5.desc': 'Controle cada música e acompanhe a letra sem perder o ritmo.',
    'interface.slide5.alt': 'Player do FridaMusic ao lado de uma vista de letras sincronizadas',
    'interface.slide6.title': 'Baixe o FridaMusic',
    'interface.slide6.desc': 'Instale o app grátis ou visite o repositório oficial do projeto.',
    'interface.slide6.alt': 'Cartaz de download gratuito do FridaMusic com acessos ao Google Play e GitHub',
    'downloads.kicker': 'Downloads',
    'downloads.title': 'Instale FridaMusic',
    'downloads.copy': 'Escolha a edição oficial para Android ou Desktop, ou consulte o código-fonte do projeto.',
    'downloads.platform': 'Plataforma',
    'downloads.android': 'Android',
    'downloads.desktop': 'FridaMusic Desktop',
    'downloads.available': 'Disponível',
    'downloads.openSource': 'Open Source',
    'downloads.requirements': 'Requisito',
    'downloads.requirementsValue': 'Android API 24+',
    'downloads.distribution': 'Distribuição',
    'downloads.distributionValue': 'Google Play',
    'downloads.platforms': 'Plataformas',
    'downloads.windows': 'Windows',
    'downloads.macos': 'macOS',
    'downloads.linux': 'Linux',
    'downloads.googlePlay': 'Google Play',
    'downloads.androidReleases': 'GitHub Releases',
    'downloads.versionLabel': 'Versão atual',
    'downloads.loading': 'Buscando versão...',
    'downloads.readyWithApk': 'APK disponível.',
    'downloads.readyWithoutApk': 'Esta versão não inclui APK.',
    'downloads.empty': 'Ainda sem releases públicas.',
    'downloads.error': 'O GitHub não respondeu. Abra Releases para baixar.',
    'downloads.downloadApk': 'Baixar APK',
    'downloads.unavailable': 'APK indisponível',
    'downloads.releases': 'Ver releases',
    'downloads.changelog': 'Ver changelog',
    'downloads.previous': 'Versões anteriores',
    'downloads.desktopLoading': 'Buscando versão Rust...',
    'downloads.desktopReady': 'Versão Rust disponível.',
    'downloads.desktopEmpty': 'Ainda sem releases Rust públicas.',
    'downloads.desktopError': 'O GitHub não respondeu. Abra Releases para baixar.',
    'downloads.downloadDesktop': 'Baixar FridaMusic Desktop',
    'downloads.downloadWindows': 'Baixar para Windows',
    'downloads.downloadMacos': 'Baixar para macOS',
    'downloads.downloadLinux': 'Baixar para Linux',
    'downloads.latestRelease': 'Ver release mais recente',
    'downloads.viewAllVersions': 'Ver todas as versões',
    'downloads.sourceCode': 'Código-fonte',
    'downloads.github': 'GitHub',
    'downloads.sourceCopy': 'Explore o projeto, revise o código e acompanhe seu desenvolvimento público no GitHub.',
    'downloads.viewSource': 'Ver código no GitHub',
    'beta.kicker': 'Programa de testes',
    'beta.title': 'Acesso beta fechado',
    'beta.copy': 'Solicite acesso antecipado ao FridaMusic e ajude a testar as próximas versões antes do lançamento público.',
    'beta.bannerAlt': 'Programa beta fechado do FridaMusic',
    'beta.status': 'Inscrição mediante solicitação',
    'beta.infoTitle': 'Como solicitar acesso',
    'beta.infoCopy': 'O acesso é gerenciado pelo formulário oficial exibido nesta mesma seção.',
    'beta.step1Title': 'Preencha seus dados',
    'beta.step1Copy': 'Use o e-mail da conta do Google Play com a qual você participará.',
    'beta.step2Title': 'Envie a solicitação',
    'beta.step2Copy': 'Verifique se as informações estão corretas antes de enviar.',
    'beta.step3Title': 'Aguarde a confirmação',
    'beta.step3Copy': 'A equipe revisará a solicitação e informará os próximos passos se o seu acesso for habilitado.',
    'beta.action': 'Preencher formulário',
    'beta.note': 'O envio do formulário não ativa o acesso imediatamente nem garante uma vaga.',
    'beta.formKicker': 'Solicitação de acesso',
    'beta.formTitle': 'Formulário da beta fechada',
    'beta.formCopy': 'Preencha a solicitação aqui para concluir o processo sem sair do FridaMusic.',
    'beta.formFrameTitle': 'Formulário de acesso à beta fechada do FridaMusic',
    'support.kicker': 'Suporte',
    'support.title': 'Ajuda e acompanhamento',
    'support.copy': 'Precisa de ajuda? Envie um e-mail ou abra uma issue no GitHub. Informe a versão, o dispositivo e o que aconteceu.',
    'support.emailTitle': 'Suporte direto',
    'support.emailCopy': 'Use o e-mail oficial já publicado na landing para dúvidas de suporte.',
    'support.emailAction': 'Enviar e-mail',
    'support.issuesTitle': 'Incidências',
    'support.issuesCopy': 'Reporte problemas ou melhorias no quadro público de issues do repositório.',
    'support.issuesAction': 'Abrir issues',
    'support.privacyTitle': 'Política de privacidade',
    'support.privacyCopy': 'Consulte como o FridaMusic acessa, armazena e transmite dados com base no comportamento verificável do projeto.',
    'support.privacyAction': 'Consultar política',
    'team.title': 'Equipe',
    'team.roleCeo': 'CEO DEV',
    'team.roleCoFounder': 'Co-fundador Dev',
    'team.accountantTitle': 'Contador e técnico de sistemas',
    'team.softwareTitle': 'Engenheiro de software',
    'team.profile': 'Ver perfil',
    'footer.copy': '© 2026 Frida Labs MX. Feito com paixão por design.',
  },
};

Object.keys(translations).forEach((language) => {
  Object.assign(translations[language], window.v3Translations?.[language] || {});
});

const localeMap = {
  es: 'es-MX',
  en: 'en-US',
  pt: 'pt-BR',
};

let currentLanguage = localStorage.getItem('fridaMusicLanguage') || 'es';
let releaseState = {
  status: 'loading',
  version: '',
  publishedAt: '',
  htmlUrl: RELEASES_URL,
  assetUrl: '',
};
let desktopReleaseState = {
  status: 'loading',
  version: '',
  publishedAt: '',
  htmlUrl: DESKTOP_RELEASES_URL,
  assets: [],
};
let selectedDesktopPlatform = detectDesktopPlatform();
let interfaceSlideIndex = 0;
let interfaceAnimationTimer = 0;

const interfaceSlides = [
  {
    src: 'capturas%20web/interfaz/1.png',
    orientation: 'landscape',
    titleKey: 'interface.slide1.title',
    descriptionKey: 'interface.slide1.desc',
    altKey: 'interface.slide1.alt',
  },
  {
    src: 'capturas%20web/interfaz/2.png',
    orientation: 'landscape',
    titleKey: 'interface.slide2.title',
    descriptionKey: 'interface.slide2.desc',
    altKey: 'interface.slide2.alt',
  },
  {
    src: 'capturas%20web/interfaz/3.png',
    orientation: 'landscape',
    titleKey: 'interface.slide3.title',
    descriptionKey: 'interface.slide3.desc',
    altKey: 'interface.slide3.alt',
  },
  {
    src: 'capturas%20web/interfaz/4.png',
    orientation: 'landscape',
    titleKey: 'interface.slide4.title',
    descriptionKey: 'interface.slide4.desc',
    altKey: 'interface.slide4.alt',
  },
  {
    src: 'capturas%20web/interfaz/5.png',
    orientation: 'landscape',
    titleKey: 'interface.slide5.title',
    descriptionKey: 'interface.slide5.desc',
    altKey: 'interface.slide5.alt',
  },
  {
    src: 'capturas%20web/interfaz/DESCARGA%20AHORA%202.png',
    orientation: 'portrait',
    titleKey: 'interface.slide6.title',
    descriptionKey: 'interface.slide6.desc',
    altKey: 'interface.slide6.alt',
  },
];

function translate(key) {
  return translations[currentLanguage]?.[key] ?? translations.es[key] ?? key;
}

function applyTranslations(language) {
  currentLanguage = translations[language] ? language : 'es';
  document.documentElement.lang = currentLanguage;
  localStorage.setItem('fridaMusicLanguage', currentLanguage);

  document.querySelectorAll('[data-i18n]').forEach((element) => {
    element.textContent = translate(element.dataset.i18n);
  });

  document.querySelectorAll('[data-i18n-content]').forEach((element) => {
    element.setAttribute('content', translate(element.dataset.i18nContent));
  });

  document.querySelectorAll('[data-i18n-aria-label]').forEach((element) => {
    element.setAttribute('aria-label', translate(element.dataset.i18nAriaLabel));
  });

  document.querySelectorAll('[data-i18n-alt]').forEach((element) => {
    element.setAttribute('alt', translate(element.dataset.i18nAlt));
  });

  document.querySelectorAll('[data-i18n-title]').forEach((element) => {
    element.setAttribute('title', translate(element.dataset.i18nTitle));
  });

  document.querySelectorAll('.language-option').forEach((button) => {
    button.setAttribute('aria-pressed', String(button.dataset.lang === currentLanguage));
  });

  renderInterfaceSlide(interfaceSlideIndex, { animate: false });
  renderAllGalleries();
  renderReleaseState();
  renderDesktopReleaseState();
}

function renderInterfaceSlide(index, options = {}) {
  const carousel = document.querySelector('[data-interface-carousel]');
  const viewport = carousel?.querySelector('[data-interface-viewport]');
  const image = carousel?.querySelector('[data-interface-image]');
  const activeTitle = carousel?.querySelector('[data-interface-title]');
  const activeDescription = carousel?.querySelector('[data-interface-description]');
  const currentValue = carousel?.querySelector('[data-interface-current]');

  if (!carousel || !viewport || !image || !activeTitle || !activeDescription || !currentValue) {
    return;
  }

  const normalizedIndex = (index + interfaceSlides.length) % interfaceSlides.length;
  const direction = options.direction ?? (normalizedIndex >= interfaceSlideIndex ? 1 : -1);
  const slide = interfaceSlides[normalizedIndex];
  interfaceSlideIndex = normalizedIndex;
  carousel.dataset.interfaceOrientation = slide.orientation;

  window.clearTimeout(interfaceAnimationTimer);
  viewport.classList.remove('is-revealing-forward', 'is-revealing-backward');

  image.src = slide.src;
  image.dataset.i18nAlt = slide.altKey;
  image.alt = translate(slide.altKey);
  activeTitle.dataset.i18n = slide.titleKey;
  activeTitle.textContent = translate(slide.titleKey);
  activeDescription.dataset.i18n = slide.descriptionKey;
  activeDescription.textContent = translate(slide.descriptionKey);
  currentValue.textContent = String(normalizedIndex + 1).padStart(2, '0');

  carousel.querySelectorAll('[data-interface-index]').forEach((control) => {
    const isActive = Number.parseInt(control.dataset.interfaceIndex, 10) === normalizedIndex;
    control.classList.toggle('is-active', isActive);
    control.setAttribute('aria-current', isActive ? 'true' : 'false');
  });

  [normalizedIndex - 1, normalizedIndex + 1].forEach((neighborIndex) => {
    const neighbor = interfaceSlides[(neighborIndex + interfaceSlides.length) % interfaceSlides.length];
    const preloadImage = new Image();
    preloadImage.src = neighbor.src;
  });

  if (options.animate === false) {
    return;
  }

  void viewport.offsetWidth;
  viewport.classList.add(direction < 0 ? 'is-revealing-backward' : 'is-revealing-forward');
  interfaceAnimationTimer = window.setTimeout(() => {
    viewport.classList.remove('is-revealing-forward', 'is-revealing-backward');
  }, 720);
}

function moveInterfaceSlide(step) {
  renderInterfaceSlide(interfaceSlideIndex + step, { direction: step < 0 ? -1 : 1 });
}

function setupInterfaceCarousel() {
  const carousel = document.querySelector('[data-interface-carousel]');
  const viewport = carousel?.querySelector('[data-interface-viewport]');
  const previousButton = carousel?.querySelector('[data-interface-previous]');
  const nextButton = carousel?.querySelector('[data-interface-next]');

  if (!carousel || !viewport || !previousButton || !nextButton) {
    return;
  }

  previousButton.addEventListener('click', () => moveInterfaceSlide(-1));
  nextButton.addEventListener('click', () => moveInterfaceSlide(1));

  carousel.querySelectorAll('[data-interface-index]').forEach((control) => {
    control.addEventListener('click', () => {
      const requestedIndex = Number.parseInt(control.dataset.interfaceIndex, 10);
      if (!Number.isNaN(requestedIndex) && requestedIndex !== interfaceSlideIndex) {
        renderInterfaceSlide(requestedIndex, {
          direction: requestedIndex < interfaceSlideIndex ? -1 : 1,
        });
      }
    });
  });

  carousel.addEventListener('keydown', (event) => {
    if (event.key === 'ArrowLeft') {
      event.preventDefault();
      moveInterfaceSlide(-1);
    } else if (event.key === 'ArrowRight') {
      event.preventDefault();
      moveInterfaceSlide(1);
    } else if (event.key === 'Home') {
      event.preventDefault();
      renderInterfaceSlide(0, { direction: -1 });
    } else if (event.key === 'End') {
      event.preventDefault();
      renderInterfaceSlide(interfaceSlides.length - 1, { direction: 1 });
    }
  });

  let touchStartX = null;
  viewport.addEventListener('touchstart', (event) => {
    touchStartX = event.changedTouches[0]?.clientX ?? null;
  }, { passive: true });
  viewport.addEventListener('touchend', (event) => {
    if (touchStartX === null) {
      return;
    }

    const touchEndX = event.changedTouches[0]?.clientX ?? touchStartX;
    const distance = touchEndX - touchStartX;
    touchStartX = null;

    if (Math.abs(distance) >= 48) {
      moveInterfaceSlide(distance > 0 ? -1 : 1);
    }
  }, { passive: true });

  renderInterfaceSlide(0, { animate: false });
}

const showcaseGalleries = {
  android: [
    'android-home.png', 'android-discovery.png', 'android-library.png',
    'android-playlists.png', 'android-search.png', 'android-player.png',
    'android-artists.png', 'android-lyrics.png', 'android-navigation.png',
    'android-quality.png',
  ].map((file, index) => ({ file, textIndex: index + 1, width: 1080, height: 1920 })),
  desktop: [
    { file: 'desktop-home.png', textIndex: 11, width: 1448, height: 903 },
    { file: 'desktop-player.png', textIndex: 12, width: 1448, height: 903 },
    { file: 'desktop-welcome.png', textIndex: 13, width: 1550, height: 1000 },
    { file: 'desktop-audio-lab.png', textIndex: 14, width: 1550, height: 1000 },
  ],
};
const showcaseIndex = { android: 0, desktop: 0 };
let lightboxGallery = null;
let lightboxTrigger = null;

function showcaseSrc(slide) {
  return `/assets/showcase/${slide.file}`;
}

function renderGallery(name) {
  const root = document.querySelector(`[data-gallery="${name}"]`);
  if (!root) return;
  const slides = showcaseGalleries[name];
  const index = showcaseIndex[name];
  const slide = slides[index];
  const image = root.querySelector('[data-gallery-image]');
  const nextImage = showcaseSrc(slide);
  if (image.getAttribute('src') !== nextImage) {
    root.classList.add('is-image-loading');
    image.classList.remove('gallery-swap');
    void image.offsetWidth;
    image.classList.add('gallery-swap');
    image.src = nextImage;
    if (image.complete && image.naturalWidth) root.classList.remove('is-image-loading');
  }
  image.width = slide.width;
  image.height = slide.height;
  image.alt = translate(`v3.gallery${slide.textIndex}`);
  root.querySelector('[data-gallery-title]').textContent = translate(`v3.gallery${slide.textIndex}`);
  root.querySelector('[data-gallery-description]').textContent = translate(`v3.galleryDesc${slide.textIndex}`);
  root.querySelector('[data-gallery-counter]').textContent = `${String(index + 1).padStart(2, '0')} / ${String(slides.length).padStart(2, '0')}`;
  root.querySelectorAll('[data-gallery-thumb]').forEach((button, thumbIndex) => {
    button.setAttribute('aria-pressed', String(index === thumbIndex));
    button.setAttribute('aria-current', String(index === thumbIndex));
    button.setAttribute('aria-label', `${translate(`v3.gallery${slides[thumbIndex].textIndex}`)} · ${thumbIndex + 1}/${slides.length}`);
    button.querySelector('img').alt = '';
    button.querySelector('.port-thumb-label').textContent = translate(`v3.gallery${slides[thumbIndex].textIndex}`);
  });
  if (lightboxGallery === name) {
    const dialog = document.querySelector('[data-lightbox]');
    const enlarged = dialog.querySelector('[data-lightbox-image]');
    enlarged.src = showcaseSrc(slide);
    enlarged.alt = translate(`v3.gallery${slide.textIndex}`);
    dialog.querySelector('[data-lightbox-caption]').textContent = `${translate(`v3.gallery${slide.textIndex}`)} · ${index + 1}/${slides.length}`;
  }
}

function renderAllGalleries() {
  Object.keys(showcaseGalleries).forEach(renderGallery);
}

function moveGallery(name, step) {
  showcaseIndex[name] = (showcaseIndex[name] + step + showcaseGalleries[name].length) % showcaseGalleries[name].length;
  renderGallery(name);
}

function setupShowcaseGalleries() {
  document.querySelectorAll('[data-gallery]').forEach((root) => {
    const name = root.dataset.gallery;
    const slides = showcaseGalleries[name];
    if (!slides) return;
    const stageImage = root.querySelector('[data-gallery-image]');
    stageImage.addEventListener('load', () => root.classList.remove('is-image-loading'));
    stageImage.addEventListener('error', () => root.classList.remove('is-image-loading'));
    if (!stageImage.complete) root.classList.add('is-image-loading');
    const thumbs = root.querySelector('[data-gallery-thumbs]');
    slides.forEach((slide, index) => {
      const button = document.createElement('button');
      button.type = 'button';
      button.className = 'v3-gallery-thumb';
      button.dataset.galleryThumb = String(index);
      const image = document.createElement('img');
      image.src = showcaseSrc(slide);
      image.width = slide.width;
      image.height = slide.height;
      image.loading = 'lazy';
      image.decoding = 'async';
      image.alt = '';
      button.append(image);
      const title = document.createElement('span');
      title.className = 'port-thumb-label';
      button.append(title);
      button.addEventListener('click', () => { showcaseIndex[name] = index; renderGallery(name); });
      thumbs.append(button);
    });
    root.querySelector('[data-gallery-prev]').addEventListener('click', () => moveGallery(name, -1));
    root.querySelector('[data-gallery-next]').addEventListener('click', () => moveGallery(name, 1));
    root.querySelector('[data-gallery-open]').addEventListener('click', (event) => {
      lightboxGallery = name;
      lightboxTrigger = event.currentTarget;
      renderGallery(name);
      document.querySelector('[data-lightbox]').showModal();
    });
    root.addEventListener('keydown', (event) => {
      if (event.key === 'ArrowLeft' || event.key === 'ArrowRight') {
        event.preventDefault();
        moveGallery(name, event.key === 'ArrowLeft' ? -1 : 1);
      }
    });
    let touchStart = null;
    root.querySelector('.v3-gallery-stage').addEventListener('touchstart', (event) => {
      touchStart = event.changedTouches[0].clientX;
    }, { passive: true });
    root.querySelector('.v3-gallery-stage').addEventListener('touchend', (event) => {
      if (touchStart === null) return;
      const delta = event.changedTouches[0].clientX - touchStart;
      if (Math.abs(delta) > 48) moveGallery(name, delta > 0 ? -1 : 1);
      touchStart = null;
    }, { passive: true });
  });
  const dialog = document.querySelector('[data-lightbox]');
  if (!dialog) return;
  dialog.querySelector('[data-lightbox-close]').addEventListener('click', () => dialog.close());
  dialog.querySelector('[data-lightbox-prev]').addEventListener('click', () => moveGallery(lightboxGallery, -1));
  dialog.querySelector('[data-lightbox-next]').addEventListener('click', () => moveGallery(lightboxGallery, 1));
  dialog.addEventListener('click', (event) => { if (event.target === dialog) dialog.close(); });
  dialog.addEventListener('keydown', (event) => {
    if (event.key === 'ArrowLeft' || event.key === 'ArrowRight') {
      event.preventDefault();
      moveGallery(lightboxGallery, event.key === 'ArrowLeft' ? -1 : 1);
    }
  });
  dialog.addEventListener('close', () => {
    lightboxGallery = null;
    lightboxTrigger?.focus();
    lightboxTrigger = null;
  });
}

function renderReleaseState() {
  const versionValue = document.querySelector('[data-release-version]');
  const statusValue = document.querySelector('[data-release-status]');
  const releaseLink = document.querySelector('[data-release-link]');
  const changelogLink = document.querySelector('[data-changelog-link]');
  const previousLink = document.querySelector('[data-previous-link]');
  const releaseDate = document.querySelector('[data-release-date]');

  if (!versionValue || !statusValue || !releaseLink || !changelogLink || !previousLink || !releaseDate) {
    return;
  }
  versionValue.closest('.v3-download-android')?.setAttribute('data-release-state', releaseState.status);

  releaseLink.href = releaseState.htmlUrl || RELEASES_URL;
  changelogLink.href = CHANGELOG_URL;
  previousLink.href = RELEASES_URL;
  const apkLink = document.querySelector('[data-android-apk-link]');
  if (apkLink) {
    apkLink.hidden = !(releaseState.status === 'ready' && releaseState.assetUrl);
    if (!apkLink.hidden) apkLink.href = releaseState.assetUrl;
  }

  if (releaseState.status === 'ready') {
    versionValue.textContent = releaseState.version;
    releaseDate.textContent = releaseState.publishedAt
      ? new Intl.DateTimeFormat(localeMap[currentLanguage], {
        day: '2-digit',
        month: 'short',
        year: 'numeric',
      }).format(new Date(releaseState.publishedAt))
      : '—';

    if (releaseState.assetUrl) {
      statusValue.textContent = translate('downloads.readyWithApk');
    } else {
      statusValue.textContent = translate('downloads.readyWithoutApk');
    }

    return;
  }

  versionValue.textContent = '—';
  releaseDate.textContent = '—';

  if (releaseState.status === 'empty') {
    statusValue.textContent = translate('downloads.empty');
    return;
  }

  if (releaseState.status === 'error') {
    statusValue.textContent = translate('downloads.error');
    return;
  }

  statusValue.textContent = translate('downloads.loading');
}

function detectDesktopPlatform() {
  const detectedPlatform = [
    navigator.userAgentData?.platform,
    navigator.platform,
    navigator.userAgent,
  ].filter(Boolean).join(' ').toLowerCase();
  const isMobile = /android|iphone|ipad|ipod|mobile/.test(detectedPlatform);

  if (/windows|win32|win64/.test(detectedPlatform)) {
    return 'windows';
  }

  if (!isMobile && /macintosh|mac os|macintel|darwin/.test(detectedPlatform)) {
    return 'macos';
  }

  if (!isMobile && /linux|x11/.test(detectedPlatform)) {
    return 'linux';
  }

  return null;
}

function classifyDesktopAsset(asset) {
  const file = asset.name || '';
  const name = file.toLowerCase();
  const extension = name.match(/\.(exe|msi|msix|zip|dmg|pkg|deb|rpm|appimage|tar\.gz|pkg\.tar\.zst)$/i)?.[1];
  if (!extension || !asset.browser_download_url) return null;
  let platform = null;
  if (/windows|win32|win64|\.exe$|\.msi$|\.msix$/.test(name)) platform = 'windows';
  else if (/macos|darwin|osx|\.dmg$|\.pkg$/.test(name)) platform = 'macos';
  else if (/linux|\.deb$|\.rpm$|\.appimage$|\.tar\.gz$|\.pkg\.tar\.zst$/.test(name)) platform = 'linux';
  if (!platform) return null;
  const architecture = /universal/.test(name) ? 'Universal'
    : /arm64|aarch64/.test(name) ? 'ARM64'
      : /x86_64|x64|amd64/.test(name) ? 'x64'
        : /x86|i386|i686/.test(name) ? 'x86' : null;
  return { file, url: asset.browser_download_url, platform, architecture, format: extension.toUpperCase() };
}

function renderDesktopAssets() {
  const list = document.querySelector('[data-desktop-assets]');
  if (!list) return;
  list.replaceChildren();
  document.querySelectorAll('[data-desktop-platform]').forEach((button) => {
    button.setAttribute('aria-pressed', String(button.dataset.desktopPlatform === selectedDesktopPlatform));
  });
  if (desktopReleaseState.status !== 'ready') {
    if (desktopReleaseState.status === 'loading') {
      const skeleton = document.createElement('div');
      skeleton.className = 'port-skeleton-stack';
      skeleton.setAttribute('aria-hidden', 'true');
      for (let index = 0; index < 2; index += 1) {
        const row = document.createElement('div');
        row.className = 'port-skeleton-row';
        row.append(document.createElement('span'), document.createElement('span'));
        skeleton.append(row);
      }
      list.append(skeleton);
      return;
    }
    const statusKey = desktopReleaseState.status === 'error' ? 'v3.assetError'
      : desktopReleaseState.status === 'empty' ? 'v3.assetEmpty' : 'v3.assetLoading';
    list.textContent = translate(statusKey);
    return;
  }
  if (!selectedDesktopPlatform) {
    list.textContent = translate('v3.assetChoose');
    return;
  }
  const assets = desktopReleaseState.assets.map(classifyDesktopAsset)
    .filter((asset) => asset?.platform === selectedDesktopPlatform);
  if (!assets.length) {
    list.textContent = translate('v3.assetEmpty');
    return;
  }
  assets.forEach((asset) => {
    const row = document.createElement('div');
    row.className = 'v3-asset-row';
    const info = document.createElement('div');
    const title = document.createElement('strong');
    title.textContent = asset.file;
    const detail = document.createElement('span');
    detail.textContent = `${asset.format} · ${asset.architecture || translate('v3.archUnknown')}`;
    info.append(title, detail);
    const link = document.createElement('a');
    link.href = asset.url;
    link.target = '_blank';
    link.rel = 'noopener';
    link.textContent = translate('v3.assetDownload');
    link.setAttribute('aria-label', `${translate('v3.assetDownload')} ${asset.file}`);
    row.append(info, link);
    list.append(row);
  });
}

function setupDesktopPlatformPicker() {
  document.querySelectorAll('[data-desktop-platform]').forEach((button) => {
    button.addEventListener('click', () => {
      selectedDesktopPlatform = button.dataset.desktopPlatform;
      renderDesktopAssets();
    });
  });
}

function renderDesktopReleaseState() {
  const versionValue = document.querySelector('[data-desktop-release-version]');
  const statusValue = document.querySelector('[data-desktop-release-status]');
  const releaseLink = document.querySelector('[data-desktop-release-link]');
  const allReleasesLink = document.querySelector('[data-desktop-all-releases-link]');
  const downloadButton = document.querySelector('[data-desktop-download-button]');
  const releaseDate = document.querySelector('[data-desktop-release-date]');

  if (!versionValue || !statusValue || !releaseLink || !allReleasesLink || !downloadButton || !releaseDate) {
    return;
  }
  versionValue.closest('.v3-download-desktop')?.setAttribute('data-release-state', desktopReleaseState.status);

  downloadButton.href = DESKTOP_RELEASES_URL;
  downloadButton.textContent = translate('v3.releaseFallback');
  allReleasesLink.href = DESKTOP_RELEASES_URL;
  releaseLink.href = desktopReleaseState.htmlUrl || DESKTOP_RELEASES_URL;
  renderDesktopAssets();

  if (desktopReleaseState.status === 'ready') {
    versionValue.textContent = desktopReleaseState.version;
    releaseDate.textContent = desktopReleaseState.publishedAt
      ? new Intl.DateTimeFormat(localeMap[currentLanguage], {
        day: '2-digit',
        month: 'short',
        year: 'numeric',
      }).format(new Date(desktopReleaseState.publishedAt))
      : '—';
    statusValue.textContent = desktopReleaseState.prerelease
      ? translate('v3.desktopPrerelease') : translate('downloads.desktopReady');
    return;
  }

  versionValue.textContent = '—';
  releaseDate.textContent = '—';

  if (desktopReleaseState.status === 'empty') {
    statusValue.textContent = translate('downloads.desktopEmpty');
    return;
  }

  if (desktopReleaseState.status === 'error') {
    statusValue.textContent = translate('downloads.desktopError');
    return;
  }

  statusValue.textContent = translate('downloads.desktopLoading');
}

async function loadLatestRelease() {
  releaseState = { ...releaseState, status: 'loading' };
  renderReleaseState();

  try {
    const response = await fetch(RELEASE_ENDPOINT, {
      headers: { Accept: 'application/vnd.github+json' },
    });

    if (!response.ok) {
      throw new Error(`GitHub responded with ${response.status}`);
    }

    const releases = await response.json();
    const release = Array.isArray(releases)
      ? releases.find((candidate) => !candidate.draft && /-release-apk$/i.test(candidate.tag_name || ''))
      : null;

    if (!release) {
      releaseState = { ...releaseState, status: 'empty' };
      renderReleaseState();
      return;
    }

    const apkAsset = Array.isArray(release.assets)
      ? release.assets.find((asset) => /\.apk$/i.test(asset.name || ''))
      : null;

    releaseState = {
      status: 'ready',
      version: release.tag_name || '',
      publishedAt: release.published_at || release.created_at || '',
      htmlUrl: release.html_url || RELEASES_URL,
      assetUrl: apkAsset?.browser_download_url || '',
    };
  } catch (error) {
    releaseState = { ...releaseState, status: 'error' };
  }

  renderReleaseState();
}

async function loadLatestDesktopRelease() {
  desktopReleaseState = { ...desktopReleaseState, status: 'loading' };
  renderDesktopReleaseState();

  try {
    const response = await fetch(DESKTOP_RELEASE_ENDPOINT, {
      headers: { Accept: 'application/vnd.github+json' },
    });

    if (!response.ok) {
      throw new Error(`GitHub responded with ${response.status}`);
    }

    const releases = await response.json();
    const rustReleases = Array.isArray(releases)
      ? releases.filter((candidate) => !candidate.draft && /^rust-v\d+(?:\.\d+){1,3}(?:[-+].*)?$/i.test(candidate.tag_name || ''))
      : [];
    rustReleases.sort((a, b) => {
      const left = (a.tag_name.match(/^rust-v(\d+(?:\.\d+){1,3})/i)?.[1] || '').split('.').map(Number);
      const right = (b.tag_name.match(/^rust-v(\d+(?:\.\d+){1,3})/i)?.[1] || '').split('.').map(Number);
      for (let index = 0; index < 4; index += 1) {
        const difference = (right[index] || 0) - (left[index] || 0);
        if (difference) return difference;
      }
      return Number(a.prerelease) - Number(b.prerelease);
    });
    const release = rustReleases[0];

    if (!release) {
      desktopReleaseState = { ...desktopReleaseState, status: 'empty' };
      renderDesktopReleaseState();
      return;
    }

    desktopReleaseState = {
      status: 'ready',
      version: release.tag_name || release.name || '',
      publishedAt: release.published_at || release.created_at || '',
      htmlUrl: release.html_url || DESKTOP_RELEASES_URL,
      prerelease: Boolean(release.prerelease),
      assets: Array.isArray(release.assets) ? release.assets : [],
    };
  } catch (error) {
    desktopReleaseState = { ...desktopReleaseState, status: 'error' };
  }

  renderDesktopReleaseState();
}

function setupNavbar() {
  const siteHeader = document.querySelector('.site-header');
  const navToggle = document.querySelector('.nav-toggle');
  const navLinks = document.querySelector('.nav-links');

  if (!siteHeader || !navToggle || !navLinks) {
    return;
  }

  let scrollFrame = 0;
  let isCompact = null;
  const updateNavbarSize = () => {
    const shouldCompact = isCompact === null
      ? window.scrollY > 50
      : window.scrollY > (isCompact ? 24 : 64);

    if (shouldCompact !== isCompact) {
      isCompact = shouldCompact;
      siteHeader.classList.toggle('is-compact', isCompact);
    }

    scrollFrame = 0;
  };

  window.addEventListener('scroll', () => {
    if (!scrollFrame) {
      scrollFrame = window.requestAnimationFrame(updateNavbarSize);
    }
  }, { passive: true });

  updateNavbarSize();

  navToggle.addEventListener('click', () => {
    const isOpen = navToggle.getAttribute('aria-expanded') === 'true';
    navToggle.setAttribute('aria-expanded', String(!isOpen));
    navLinks.classList.toggle('is-open', !isOpen);
  });

  navLinks.querySelectorAll('a').forEach((link) => {
    link.addEventListener('click', () => {
      navToggle.setAttribute('aria-expanded', 'false');
      navLinks.classList.remove('is-open');
    });
  });
}

function setupActiveSection() {
  if (window.gsap && window.ScrollTrigger && !window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
  const sectionLinks = Array.from(document.querySelectorAll('.nav-link[href^="#"]'));
  const sections = sectionLinks
    .map((link) => document.querySelector(link.hash))
    .filter(Boolean);

  if (!sections.length) {
    return;
  }

  const observer = new IntersectionObserver((entries) => {
    entries.forEach((entry) => {
      if (!entry.isIntersecting) {
        return;
      }

      sectionLinks.forEach((link) => {
        link.classList.toggle('is-active', link.hash === `#${entry.target.id}`);
      });
    });
  }, {
    rootMargin: '-35% 0px -55%',
    threshold: 0.01,
  });

  sections.forEach((section) => observer.observe(section));
}

function setupLanguageSwitcher() {
  document.querySelectorAll('.language-option').forEach((button) => {
    button.addEventListener('click', () => applyTranslations(button.dataset.lang));
  });
}

function setupBackgroundCanvas() {
  const canvas = document.getElementById('bg-canvas');
  const context = canvas?.getContext('2d');

  if (!canvas || !context) {
    return;
  }

  let frame = 0;
  let particles = [];
  let width = 0;
  let height = 0;
  let orbs = [];
  const colors = ['#7c4dff', '#e040fb', '#40c4ff', '#1a0850', '#0a2060'];

  const createOrb = () => ({
    x: Math.random() * width,
    y: Math.random() * height,
    r: 70 + Math.random() * 190,
    dx: (Math.random() - 0.5) * 1.35,
    dy: (Math.random() - 0.5) * 1.2,
    color: colors[Math.floor(Math.random() * colors.length)],
    alpha: 0.05 + Math.random() * 0.1,
    pulse: Math.random() * Math.PI * 2,
    pspeed: 0.02 + Math.random() * 0.03,
    drift: Math.random() * Math.PI * 2,
  });

  const resize = () => {
    width = canvas.width = window.innerWidth;
    height = canvas.height = window.innerHeight;
    orbs = Array.from({ length: 24 }, createOrb);
    particles = [];
  };

  const rgb = (hex) => {
    const r = Number.parseInt(hex.slice(1, 3), 16);
    const g = Number.parseInt(hex.slice(3, 5), 16);
    const b = Number.parseInt(hex.slice(5, 7), 16);
    return `${r},${g},${b}`;
  };

  const draw = () => {
    context.clearRect(0, 0, width, height);
    context.fillStyle = 'rgba(5,3,18,.98)';
    context.fillRect(0, 0, width, height);

    orbs.forEach((orb) => {
      orb.pulse += orb.pspeed;
      orb.drift += 0.004;
      const pulse = 1 + Math.sin(orb.pulse) * 0.12;
      const gradient = context.createRadialGradient(orb.x, orb.y, 0, orb.x, orb.y, orb.r * pulse);
      gradient.addColorStop(0, `rgba(${rgb(orb.color)},${orb.alpha})`);
      gradient.addColorStop(1, `rgba(${rgb(orb.color)},0)`);
      context.beginPath();
      context.arc(orb.x, orb.y, orb.r * pulse, 0, Math.PI * 2);
      context.fillStyle = gradient;
      context.fill();
      orb.dx += Math.cos(orb.drift) * 0.0035;
      orb.dy += Math.sin(orb.drift) * 0.0035;
      orb.dx = Math.max(-1.7, Math.min(1.7, orb.dx));
      orb.dy = Math.max(-1.7, Math.min(1.7, orb.dy));
      orb.x += orb.dx;
      orb.y += orb.dy;
      if (orb.x < -orb.r) orb.x = width + orb.r;
      if (orb.x > width + orb.r) orb.x = -orb.r;
      if (orb.y < -orb.r) orb.y = height + orb.r;
      if (orb.y > height + orb.r) orb.y = -orb.r;
    });

    particles.push({
      x: Math.random() * width,
      y: Math.random() * height,
      vx: (Math.random() - 0.5) * 2.8,
      vy: (Math.random() - 0.5) * 2.8,
      life: 28 + Math.random() * 26,
      color: colors[Math.floor(Math.random() * colors.length)],
    });

    particles = particles.filter((particle) => particle.life > 0);
    particles.forEach((particle) => {
      particle.x += particle.vx;
      particle.y += particle.vy;
      particle.life -= 1;
      const alpha = Math.max(0, particle.life / 54);
      context.beginPath();
      context.arc(particle.x, particle.y, 1.1 + (1 - alpha) * 1.4, 0, Math.PI * 2);
      context.fillStyle = `${particle.color}${Math.floor(alpha * 255).toString(16).padStart(2, '0')}`;
      context.fill();
    });

    frame += 1;
    window.requestAnimationFrame(draw);
  };

  resize();
  draw();
  window.addEventListener('resize', resize);
}

function preserveExistingRestrictions() {
  document.addEventListener('contextmenu', (event) => event.preventDefault());
  document.addEventListener('keydown', (event) => {
    const key = event.key?.toLowerCase() || '';
    if (
      event.key === 'F12'
      || (event.ctrlKey && event.shiftKey && (key === 'i' || key === 'j'))
      || (event.ctrlKey && !event.shiftKey && key === 'u')
    ) {
      event.preventDefault();
      event.stopPropagation();
    }
  });
}

document.addEventListener('DOMContentLoaded', () => {
  setupNavbar();
  setupActiveSection();
  setupLanguageSwitcher();
  setupInterfaceCarousel();
  setupShowcaseGalleries();
  setupDesktopPlatformPicker();
  setupBackgroundCanvas();
  preserveExistingRestrictions();
  applyTranslations(currentLanguage);
  loadLatestRelease();
  loadLatestDesktopRelease();
});
