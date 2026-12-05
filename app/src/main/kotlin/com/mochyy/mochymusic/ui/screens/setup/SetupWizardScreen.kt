package com.mochyy.mochymusic.ui.screens.setup

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.DisableBlurKey
import com.mochyy.mochymusic.importer.account.AccountImportState
import com.mochyy.mochymusic.importer.account.AccountService
import com.mochyy.mochymusic.ui.component.SheetHandleRow
import com.mochyy.mochymusic.ui.component.backdropClick
import com.mochyy.mochymusic.ui.screens.settings.importsync.CaptureWebContent
import com.mochyy.mochymusic.ui.screens.settings.importsync.YouTubeLoginWebContent
import com.mochyy.mochymusic.ui.screens.settings.importsync.clearWebSession
import com.mochyy.mochymusic.ui.screens.settings.importsync.onSignInTick
import com.mochyy.mochymusic.ui.screens.setup.onboarding.AppTermsVersion
import com.mochyy.mochymusic.ui.screens.setup.onboarding.BeforeThatPage
import com.mochyy.mochymusic.ui.screens.setup.onboarding.BehindScale
import com.mochyy.mochymusic.ui.screens.setup.onboarding.BlurCapability
import com.mochyy.mochymusic.ui.screens.setup.onboarding.BlurWarningPage
import com.mochyy.mochymusic.ui.screens.setup.onboarding.BrowserSpring
import com.mochyy.mochymusic.ui.screens.setup.onboarding.CardInfo
import com.mochyy.mochymusic.ui.screens.setup.onboarding.CurtainSpan
import com.mochyy.mochymusic.ui.screens.setup.onboarding.CurtainTravel
import com.mochyy.mochymusic.ui.screens.setup.onboarding.DoneStep
import com.mochyy.mochymusic.ui.screens.setup.onboarding.EssentialsPage
import com.mochyy.mochymusic.ui.screens.setup.onboarding.HelloCardStep
import com.mochyy.mochymusic.ui.screens.setup.onboarding.ImportAskPage
import com.mochyy.mochymusic.ui.screens.setup.onboarding.ModulePackPage
import com.mochyy.mochymusic.ui.screens.setup.onboarding.Onb
import com.mochyy.mochymusic.ui.screens.setup.onboarding.OnboardingBrowserSheet
import com.mochyy.mochymusic.ui.screens.setup.onboarding.ProfilePage
import com.mochyy.mochymusic.ui.screens.setup.onboarding.ProviderListPage
import com.mochyy.mochymusic.ui.screens.setup.onboarding.ProviderSetupPage
import com.mochyy.mochymusic.ui.screens.setup.onboarding.RestoringPage
import com.mochyy.mochymusic.ui.screens.setup.onboarding.SyncOptionsPage
import com.mochyy.mochymusic.ui.screens.setup.onboarding.TermsPage
import com.mochyy.mochymusic.ui.screens.setup.onboarding.TutorialPage
import com.mochyy.mochymusic.ui.screens.setup.onboarding.WelcomeBackPage
import com.mochyy.mochymusic.ui.screens.setup.onboarding.WhatToSyncPage
import com.mochyy.mochymusic.ui.screens.setup.onboarding.WipeCurtain
import com.mochyy.mochymusic.ui.screens.setup.onboarding.rememberOnboardingCloud
import com.mochyy.mochymusic.ui.utils.AppMotion
import com.mochyy.mochymusic.ui.utils.HighRefreshWhile
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.viewmodels.EssentialsViewModel
import com.mochyy.mochymusic.viewmodels.OnboardingViewModel
import com.mochyy.mochymusic.viewmodels.TransferStep
import com.mochyy.mochymusic.viewmodels.TransferViewModel
import com.mochyy.mochymusic.viewmodels.YouTubeSyncChoices
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private enum class Step {
    Welcome, Terms, BeforeThat,
    ImportAsk, Providers, ProviderSetup, WhatToSync, SyncOptions,
    WelcomeBack, Restoring,
    Profile, Hello, BlurWarning,
    ModulePack, Essentials, TutorialEditor, TutorialGestures, TutorialMenu,
    Done,
}

/** pages that play once and move on by themselves, back never returns to them */
private val AutoSteps = setOf(Step.Hello, Step.Done, Step.Restoring)

private val TutorialSteps = listOf(Step.TutorialEditor, Step.TutorialGestures, Step.TutorialMenu)

// eases in and out like a slow breath, so the sweep never jolts and keeps its pace through the middle
private val CurtainEasing = CubicBezierEasing(0.37f, 0f, 0.63f, 1f)

private val ZipTypes = arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")
private val CsvTypes = arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream")

/** the onboarding flow: welcome, terms, new or returning, import or restore, profile card, hello, warnings, an essential pack, the tutorial, done */
@Composable
fun SetupWizardScreen(
    onComplete: (String, Uri?) -> Unit,
    onDrag: (Float) -> Unit,
    onDragRelease: () -> Unit,
    modulePackOnly: Boolean = false,
    onModulePackDone: () -> Unit = {},
) {
    val vm: OnboardingViewModel = hiltViewModel()
    val essentials: EssentialsViewModel = hiltViewModel()
    val scope = rememberCoroutineScope()
    // locked for this sheet presentation so closing the sheet never flips the mode mid-slide
    val packOnly = remember { modulePackOnly }

    // empty until setup knows whether it's carrying on after a restore, so the welcome never flashes first
    val history = remember { mutableStateListOf<Step>() }
    var forward by remember { mutableStateOf(true) }
    // set for the one change the welcome's wipe makes while it covers the page, which needs no slide of its own
    var cutUnderWipe by remember { mutableStateOf(false) }
    val step = history.lastOrNull()

    fun go(next: Step, replaceCurrent: Boolean = false) {
        forward = true
        if (replaceCurrent && history.size > 1) history.removeAt(history.lastIndex)
        history.add(next)
    }

    // ---- profile ----
    var username by rememberSaveable { mutableStateOf("") }
    var profilePicUri by remember { mutableStateOf<Uri?>(null) }
    var selectedUncroppedUri by remember { mutableStateOf<Uri?>(null) }
    var lastPickedUri by remember { mutableStateOf<Uri?>(null) }
    var prefilled by remember { mutableStateOf(false) }
    var isLeavingWelcome by remember { mutableStateOf(false) }
    // after a restore the profile came back with the backup, and the card at the end shows it as it was
    var resumed by remember { mutableStateOf(false) }
    var restoredCard by remember { mutableStateOf<CardInfo?>(null) }

    LaunchedEffect(Unit) {
        vm.reset()
        if (packOnly) {
            history.add(Step.ModulePack)
            return@LaunchedEffect
        }
        if (!vm.resumingAfterRestore()) {
            history.add(Step.Welcome)
            return@LaunchedEffect
        }
        resumed = true
        val profile = vm.restoredProfile()
        username = profile.username
        restoredCard = CardInfo(
            username = profile.username,
            photo = profile.photo,
            cardNumber = profile.cardNumber ?: vm.cardNumber,
            joinedText = vm.joinedText(profile.joinedEpochDay),
        )
        history.add(if (essentials.hasOne()) Step.TutorialEditor else Step.ModulePack)
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
        if (picked != null) {
            lastPickedUri = picked
            selectedUncroppedUri = picked
        }
    }
    fun openPhotoPicker() = photoPicker.launch(
        androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    )

    // ---- a playlist .csv, from tunemymusic and the like ----
    var importError by remember { mutableStateOf<String?>(null) }
    fun importCsv(uri: Uri) {
        scope.launch {
            val error = vm.importBackup(uri)
            importError = error
            if (error == null) go(Step.Profile)
        }
    }
    val csvPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importCsv(uri)
    }

    // ---- a whole backup from a file: the export from the old app or another phone ----
    val context = LocalContext.current
    val transfer: TransferViewModel = hiltViewModel()
    val importStep by transfer.import.collectAsState()
    val transferManifest by transfer.manifest.collectAsState()
    var waitingForPermission by remember { mutableStateOf<Uri?>(null) }
    fun startRestoring(uri: Uri) {
        transfer.importFrom(uri)
        go(Step.Restoring)
    }
    // local songs come back through the phone's music library, so ask first; a no still imports everything else
    val audioPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        waitingForPermission?.let { uri ->
            waitingForPermission = null
            startRestoring(uri)
        }
    }
    // one button for both kinds of file: a playlist .csv imports right away, anything else is checked as a backup zip
    val localPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            if (vm.isCsv(uri)) {
                importCsv(uri)
                return@launch
            }
            transfer.check(uri)
                .onSuccess { manifest ->
                    if (transfer.wantsAudioPermission(manifest)) {
                        waitingForPermission = uri
                        audioPermission.launch(TransferViewModel.AudioPermission)
                    } else {
                        startRestoring(uri)
                    }
                }
                .onFailure { importError = it.message ?: context.getString(R.string.onb_not_a_backup) }
        }
    }
    // a failed import goes back to the choices and says why there
    LaunchedEffect(importStep) {
        when (val now = importStep) {
            // unpacked, and mochy restarts in a moment: setup carries on after it instead of starting over
            TransferStep.Done -> vm.markResumeAfterRestore()
            is TransferStep.Failed -> {
                if (step == Step.Restoring) {
                    forward = false
                    history.removeAt(history.lastIndex)
                }
                importError = now.message
                transfer.clearImport()
            }
            else -> Unit
        }
    }
    val cloud = rememberOnboardingCloud(onRestored = vm::markResumeAfterRestore)

    val session = vm.session
    val stateFlow: StateFlow<AccountImportState?> = remember(session) { session?.state ?: MutableStateFlow(null) }
    val sessionState by stateFlow.collectAsState()
    val readyFlow = remember(session) { session?.ready ?: MutableStateFlow(null) }
    val readyImport by readyFlow.collectAsState()
    var syncChoices by remember { mutableStateOf(YouTubeSyncChoices()) }

    // ---- the browser sheet ----
    val browserPresence = remember { Animatable(0f) }
    var browserShown by remember { mutableStateOf(false) }
    var browserWanted by remember { mutableStateOf(false) }

    fun openBrowser() {
        if (session == null || browserWanted) return
        browserWanted = true
        browserShown = true
        scope.launch { browserPresence.animateTo(1f, BrowserSpring) }
    }

    fun closeBrowser() {
        if (!browserWanted) return
        browserWanted = false
        scope.launch {
            browserPresence.animateTo(0f, BrowserSpring)
            if (!browserWanted) browserShown = false
        }
    }

    fun back() {
        if (history.size <= 1 || step == null || step in AutoSteps) return
        forward = false
        val leaving = history.removeAt(history.lastIndex)
        // leaving the sign-in or its playlists returns to choosing a provider, signed out of this one
        if (leaving == Step.ProviderSetup || leaving == Step.WhatToSync) {
            closeBrowser()
            vm.closeProvider()
        }
    }

    // ---- the wipe from the welcome to the terms ----
    val wipe = remember { Animatable(0f) }
    var wiping by remember { mutableStateOf(false) }
    // the curtain only draws, and android 15+ drops a draw-only sweep to 60hz unless something asks
    HighRefreshWhile { wiping }

    fun leaveWelcome() {
        // a second tap while she's on her way out would skip a page
        if (isLeavingWelcome) return
        isLeavingWelcome = true
        if (!AppMotion.enabled) {
            go(Step.Terms)
            isLeavingWelcome = false
            return
        }
        scope.launch {
            wiping = true
            wipe.snapTo(0f)
            // one unbroken sweep; the curtain is wider than the page, so the terms swap in while it covers everything and it never has to stop
            val sweep = launch { wipe.animateTo(CurtainTravel, tween(780, easing = CurtainEasing)) }
            snapshotFlow { wipe.value >= 1f }.first { it }
            cutUnderWipe = true
            go(Step.Terms)
            isLeavingWelcome = false
            // two frames for the terms to come up under the curtain before its left edge gets there
            withFrameNanos { }
            withFrameNanos { }
            cutUnderWipe = false
            sweep.join()
            wiping = false
        }
    }

    // the provider page opens its browser after a beat, once the user has read what's about to happen
    LaunchedEffect(step, session) {
        if (step != Step.ProviderSetup || session == null) return@LaunchedEffect
        delay(900)
        val state = session.state.value
        if (state is AccountImportState.SigningIn || state is AccountImportState.NeedsYouTubeSignIn) openBrowser()
    }

    // signed in and the library is read: close the browser and show the playlists
    LaunchedEffect(sessionState, step) {
        if (step == Step.ProviderSetup && sessionState is AccountImportState.Choosing) {
            closeBrowser()
            delay(250)
            go(Step.WhatToSync, replaceCurrent = true)
        }
    }

    // the picked playlists are read: the importer takes them from here, onboarding moves on
    LaunchedEffect(readyImport) {
        val parsed = readyImport ?: return@LaunchedEffect
        vm.startImport(parsed)
        session?.consumeReady()
        go(Step.Profile)
    }

    // the account's own name and picture start the profile, once
    LaunchedEffect(step) {
        if (step != Step.Profile || prefilled) return@LaunchedEffect
        prefilled = true
        // a profile made from "Create new profile" already has a name and maybe a picture
        com.mochyy.mochymusic.profiles.Profiles.active()?.let { made ->
            if (username.isBlank() && made.name.isNotBlank()) username = made.name
            if (profilePicUri == null) made.avatarPath?.let { profilePicUri = Uri.fromFile(java.io.File(it)) }
        }
        if (username.isBlank()) vm.accountName()?.let { username = it }
        if (profilePicUri == null) {
            val photo = vm.accountPhoto()
            if (profilePicUri == null && photo != null) profilePicUri = photo
        }
    }

    // ---- settings the last pages flip ----
    val (disableBlur, onDisableBlurChange) = rememberPreference(DisableBlurKey, defaultValue = false)

    val card = restoredCard ?: CardInfo(username = username, photo = profilePicUri, cardNumber = vm.cardNumber, joinedText = stringResource(R.string.profile_joined_at, vm.joinedDateText))

    // someone who already has an essential pack (setup run again, say) goes straight on to the tutorial
    fun afterSettings(replaceCurrent: Boolean = false) {
        scope.launch { go(if (essentials.hasOne()) Step.TutorialEditor else Step.ModulePack, replaceCurrent = replaceCurrent) }
    }

    // after hello: the blur warning only on a phone that struggles with it, then on to the packs
    fun afterHello() {
        if (vm.blur?.verdict == BlurCapability.Verdict.Laggy) go(Step.BlurWarning, replaceCurrent = true) else afterSettings(replaceCurrent = true)
    }

    BackHandler(enabled = !browserWanted) {
        if (selectedUncroppedUri != null) selectedUncroppedUri = null else back()
    }

    PhotoCropperContainer(
        uri = selectedUncroppedUri,
        onDone = { cropped ->
            profilePicUri = cropped
            selectedUncroppedUri = null
        },
        onCancel = { selectedUncroppedUri = null },
        onSelectNewImage = { openPhotoPicker() },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                .background(Onb.Page),
        ) {
            // the page, receding like a covered sheet while the browser is open over it
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = browserPresence.value
                        val s = 1f - (1f - BehindScale) * p
                        scaleX = s
                        scaleY = s
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        if (p > 0f) {
                            shape = RoundedCornerShape(32.dp)
                            clip = true
                        }
                    },
            ) {
                if (step != null) {
                    AnimatedContent(
                        targetState = step,
                        transitionSpec = {
                            val auto = targetState in AutoSteps || initialState in AutoSteps
                            when {
                                cutUnderWipe -> EnterTransition.None togetherWith ExitTransition.None
                                auto -> (fadeIn(tween(420)) + scaleIn(tween(520), initialScale = 0.96f)) togetherWith fadeOut(tween(260))
                                forward -> slideInHorizontally(tween(380)) { it / 3 } + fadeIn(tween(320)) togetherWith
                                    slideOutHorizontally(tween(380)) { -it / 4 } + fadeOut(tween(220))
                                else -> slideInHorizontally(tween(380)) { -it / 3 } + fadeIn(tween(320)) togetherWith
                                    slideOutHorizontally(tween(380)) { it / 4 } + fadeOut(tween(220))
                            }.using(SizeTransform(clip = false))
                        },
                        label = "onboardingStep",
                        modifier = Modifier.fillMaxSize(),
                    ) { current ->
                        when (current) {
                            // the welcome page runs to the top of the sheet under the handle, a tap anywhere on it moves on
                            Step.Welcome -> WelcomeStep(isHiding = isLeavingWelcome, onNext = ::leaveWelcome)

                            Step.Terms -> TermsPage(
                                entrance = { if (wiping) (wipe.value - CurtainSpan).coerceIn(0f, 1f) else 1f },
                                onAgree = {
                                    vm.acceptTerms(AppTermsVersion)
                                    go(Step.BeforeThat)
                                },
                            )

                            Step.BeforeThat -> BeforeThatPage(
                                onNew = { go(Step.ImportAsk) },
                                onReturning = {
                                    importError = null
                                    go(Step.WelcomeBack)
                                },
                            )

                            Step.ImportAsk -> ImportAskPage(
                                onYes = {
                                    importError = null
                                    go(Step.Providers)
                                },
                                onSkip = { go(Step.Profile) },
                            )

                            Step.Providers -> ProviderListPage(
                                title = stringResource(R.string.onb_import_title),
                                subtitle = stringResource(R.string.onb_import_music_subtitle),
                                onPick = { service ->
                                    vm.startProvider(service)
                                    go(Step.ProviderSetup)
                                },
                                onCsv = {
                                    importError = null
                                    csvPicker.launch(CsvTypes)
                                },
                                error = importError,
                                onBack = ::back,
                            )

                            Step.WelcomeBack -> WelcomeBackPage(
                                waiting = cloud.waiting,
                                message = importError ?: cloud.message,
                                isProblem = importError != null || cloud.isProblem,
                                onCloud = { kind ->
                                    importError = null
                                    cloud.pick(kind)
                                },
                                onLocal = {
                                    importError = null
                                    localPicker.launch(ZipTypes + CsvTypes)
                                },
                                onBack = ::back,
                            )

                            Step.Restoring -> RestoringPage(step = importStep, manifest = transferManifest)

                            Step.ProviderSetup -> {
                                val service = session?.service ?: AccountService.SPOTIFY
                                ProviderSetupPage(
                                    service = service,
                                    state = sessionState,
                                    browserOpen = browserWanted,
                                    onOpenBrowser = ::openBrowser,
                                    onRetry = {
                                        clearWebSession(service.webOrigins)
                                        session?.signInAgain()
                                        openBrowser()
                                    },
                                    onBack = ::back,
                                )
                            }

                            Step.WhatToSync -> WhatToSyncPage(
                                service = session?.service ?: AccountService.SPOTIFY,
                                state = sessionState,
                                onToggle = { session?.toggle(it) },
                                onSelectAll = { session?.selectAll() },
                                onSelectNone = { session?.selectNone() },
                                onConfirm = {
                                    // youtube music can also stay in sync, the others just import
                                    if (session?.service == AccountService.YOUTUBE_MUSIC) go(Step.SyncOptions) else session?.readSelected()
                                },
                                onCancelReading = { session?.cancelReading() },
                                onBack = ::back,
                            )

                            Step.SyncOptions -> SyncOptionsPage(
                                choices = syncChoices,
                                onChange = { syncChoices = it },
                                reading = sessionState as? AccountImportState.Reading,
                                onSync = {
                                    // synced playlists come in through sync itself, linked rather than copied
                                    val selected = (sessionState as? AccountImportState.Choosing)?.selected.orEmpty()
                                    vm.startYouTubeSync(selected, likedId = "LM", choices = syncChoices)
                                    go(Step.Profile)
                                },
                                onJustImport = { session?.readSelected() },
                                onBack = { if (sessionState is AccountImportState.Reading) session?.cancelReading() else back() },
                            )

                            Step.Profile -> ProfilePage(
                                username = username,
                                onUsernameChange = { username = it },
                                photo = profilePicUri,
                                onPhotoClick = {
                                    val existing = lastPickedUri
                                    if (existing != null) selectedUncroppedUri = existing else openPhotoPicker()
                                },
                                cardNumber = vm.cardNumber,
                                joinedText = stringResource(R.string.profile_joined_at, vm.joinedDateText),
                                onNext = { if (username.isNotBlank()) go(Step.Hello) },
                            )

                            Step.Hello -> HelloCardStep(
                                card = card,
                                onProbe = vm::onBlurProbe,
                                onFinished = ::afterHello,
                            )

                            Step.BlurWarning -> BlurWarningPage(
                                disableBlur = disableBlur,
                                onDisableBlurChange = onDisableBlurChange,
                                detected = vm.blur?.summary,
                                onContinue = { afterSettings() },
                            )

                            Step.ModulePack -> ModulePackPage(
                                onContinue = {
                                    essentials.load()
                                    go(Step.Essentials)
                                },
                                onSkip = { if (packOnly) onModulePackDone() else go(Step.TutorialEditor) },
                            )

                            Step.Essentials -> EssentialsPage(
                                list = essentials.list,
                                preinstalled = essentials.preinstalled.collectAsState().value,
                                installing = essentials.installing,
                                installed = essentials.installed,
                                problem = essentials.problem?.let { stringResource(it) },
                                onPick = essentials::install,
                                onRetry = essentials::retry,
                                onContinue = { if (packOnly) onModulePackDone() else go(Step.TutorialEditor) },
                                onBack = ::back,
                            )

                            Step.TutorialEditor, Step.TutorialGestures, Step.TutorialMenu -> {
                                val page = TutorialSteps.indexOf(current)
                                val next = TutorialSteps.getOrNull(page + 1) ?: Step.Done
                                TutorialPage(
                                    page = page,
                                    onNext = { go(next) },
                                    onSkip = { go(next) },
                                )
                            }

                            Step.Done -> DoneStep(
                                card = card,
                                onFinished = {
                                    if (resumed) {
                                        // the card, the name and the photo came back with the backup and stay as they were
                                        vm.acceptTerms(AppTermsVersion)
                                        vm.finishResume()
                                        onComplete(username.trim(), null)
                                    } else {
                                        vm.saveCard()
                                        vm.closeProvider()
                                        onComplete(username.trim(), profilePicUri)
                                    }
                                },
                            )
                        }
                    }
                }
            }

            // the curtain between the welcome and the terms, drawn over everything while it sweeps
            if (wiping) WipeCurtain(progress = { wipe.value })

            if (browserShown && session != null) {
                // dims the page behind, and a tap on that strip closes the browser
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = browserPresence.value }
                        .background(Color.Black.copy(alpha = 0.45f))
                        .backdropClick(::closeBrowser),
                )
                OnboardingBrowserSheet(
                    service = session.service,
                    presence = browserPresence,
                    onClose = ::closeBrowser,
                ) { onUrlChange, onLoadingChange, modifier ->
                    if (session.service == AccountService.YOUTUBE_MUSIC) {
                        YouTubeLoginWebContent(
                            onSignedIn = {
                                closeBrowser()
                                session.refreshYouTube()
                            },
                            onExit = ::closeBrowser,
                            onUrlChange = onUrlChange,
                            onLoadingChange = onLoadingChange,
                            modifier = modifier,
                        )
                    } else {
                        CaptureWebContent(
                            startUrl = session.service.loginUrl.orEmpty(),
                            playerOrigins = session.service.playerOrigins,
                            apiHosts = session.service.apiHosts,
                            desktopSite = session.service.desktopSite,
                            onHeader = session::onHeader,
                            onTick = { view -> session.service.onSignInTick(view, session::onApplePageProbe, session::onCookies) },
                            onExit = ::closeBrowser,
                            onUrlChange = onUrlChange,
                            onLoadingChange = onLoadingChange,
                            modifier = modifier,
                        )
                    }
                }
            }

            // the onboarding sheet's own handle; dragging it only rubber-bands the sheet, so its bar never turns into an arrow
            SheetHandleRow(
                bend = { 0f },
                fade = { Onb.Page },
                modifier = Modifier
                    .height(40.dp)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onVerticalDrag = { change, amount ->
                                change.consume()
                                onDrag(amount)
                            },
                            onDragEnd = onDragRelease,
                            onDragCancel = onDragRelease,
                        )
                    },
            )
        }
    }
}
