package app.infra.remote.ui.nav

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.res.stringResource
import app.infra.remote.ui.kit.InputGateWhileAnimating
import app.infra.remote.ui.kit.ignoreJumpedReleases
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import app.infra.remote.LocalServices
import app.infra.remote.R
import app.infra.remote.Services
import app.infra.remote.data.ThemeMode
import app.infra.remote.ir.SendEvent
import app.infra.remote.ui.add.AddDeviceFlow
import app.infra.remote.ui.kit.KeyActions
import app.infra.remote.ui.kit.LocalHaptics
import app.infra.remote.ui.kit.LocalKeyActions
import app.infra.remote.ui.kit.LocalSnackbar
import app.infra.remote.ui.kit.SnackbarHost
import app.infra.remote.ui.kit.SnackbarState
import app.infra.remote.ui.kit.rememberHaptics
import app.infra.remote.ui.manage.ManageScreen
import app.infra.remote.ui.remote.HomeScreen
import app.infra.remote.ui.remote.HomeSession
import app.infra.remote.ui.settings.LicencesScreen
import app.infra.remote.ui.settings.SettingsScreen
import app.infra.remote.ui.settings.SourcesScreen
import app.infra.remote.ui.theme.Infra
import app.infra.remote.ui.theme.InfraTheme
import app.infra.remote.ui.theme.Motion

/** Resolves the theme setting (Auto follows the system, including scheduled night mode). */
@Composable
fun isDarkTheme(services: Services): Boolean = when (services.settings.theme) {
    ThemeMode.AUTO -> isSystemInDarkTheme()
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
}

/**
 * The app root: theme, service locals, the screen stack with the flow-step motion, the snackbar host
 * and the send-error → snackbar wiring.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun InfraRoot(
    services: Services,
    navigator: Navigator,
    session: HomeSession,
    reduceMotion: Boolean,
    onThemeResolved: (dark: Boolean) -> Unit,
) {
    val dark = isDarkTheme(services)
    SideEffect { onThemeResolved(dark) }
    InfraTheme(dark, reduceMotion) {
        val haptics = rememberHaptics { services.settings.haptics }
        val keyActions = remember(services, haptics) { KeyActions(services.send, haptics) }
        val snackbar = remember { SnackbarState() }
        // Resolved in composition, so a locale or configuration change updates them (lint
        // LocalContextGetResourceValueCall).
        val noIrText = stringResource(R.string.snack_no_ir)
        val sendFailedText = stringResource(R.string.snack_send_failed)
        val texts = rememberUpdatedState(noIrText to sendFailedText)
        LaunchedEffect(services) {
            services.send.events.collect { e ->
                when (e) {
                    SendEvent.NoEmitter -> snackbar.show(texts.value.first)
                    is SendEvent.Failed -> {
                        haptics.reject()
                        snackbar.show(texts.value.second)
                    }
                }
            }
        }
        CompositionLocalProvider(
            LocalServices provides services,
            LocalNavigator provides navigator,
            LocalHaptics provides haptics,
            LocalKeyActions provides keyActions,
            LocalSnackbar provides snackbar,
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Infra.colors.bg)
                    .semantics { testTagsAsResourceId = true }
                    .ignoreJumpedReleases(),
            ) {
                BackHandler(enabled = navigator.canPop) { navigator.pop() }
                val dist = with(LocalDensity.current) { 24.dp.roundToPx() }
                AnimatedContent(
                    targetState = navigator.current,
                    transitionSpec = {
                        val pop = navigator.lastWasPop
                        (fadeIn(tween(Motion.step, easing = Motion.emphasizedDecelerate)) +
                            slideInHorizontally(tween(Motion.step, easing = Motion.emphasizedDecelerate)) { if (pop) -dist else dist })
                            .togetherWith(
                                fadeOut(tween(120)) + slideOutHorizontally(tween(120)) { if (pop) dist else -dist },
                            )
                    },
                    label = "screens",
                ) { screen ->
                    Box(Modifier.fillMaxSize().background(Infra.colors.bg)) {
                        ScreenContent(screen, navigator, session, services)
                        // No touch reaches a screen until its transition has settled: remote keys
                        // send on DOWN, so the second tap of a double tap on "Save remote" must not
                        // land on the remote that opens (review 3, R3-A3).
                        InputGateWhileAnimating(this@AnimatedContent)
                    }
                }
                SnackbarHost(snackbar)
            }
        }
    }
}

@Composable
private fun ScreenContent(screen: Screen, nav: Navigator, session: HomeSession, services: Services) {
    when (screen) {
        Screen.Home -> HomeScreen(session)
        is Screen.Add -> {
            LaunchedEffect(Unit) { services.prewarmLibrary() }
            AddDeviceFlow(
                start = screen.start,
                onClose = { nav.pop() },
                onSaved = { id ->
                    services.store.markUsed(id)
                    nav.popToHome()
                    services.send.blink()
                },
            )
        }
        Screen.Manage -> ManageScreen(
            onBack = { nav.pop() },
            onAddDevice = { nav.push(Screen.Add(AddStart.Type)) },
            onRetest = { id -> nav.push(Screen.Add(AddStart.Retest(id))) },
        )
        Screen.Settings -> SettingsScreen(
            onBack = { nav.pop() },
            onOpenSources = { nav.push(Screen.Sources) },
            onOpenLicences = { nav.push(Screen.Licences) },
        )
        Screen.Sources -> SourcesScreen(onBack = { nav.pop() })
        Screen.Licences -> LicencesScreen(onBack = { nav.pop() })
    }
}
