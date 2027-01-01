package lb.kiral.qayd

import android.net.ConnectivityManager
import android.net.Network
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import lb.kiral.qayd.data.Store
import lb.kiral.qayd.ui.AppBackground
import lb.kiral.qayd.ui.CustomerScreen
import lb.kiral.qayd.ui.HomeShell
import lb.kiral.qayd.ui.SplashScreen
import lb.kiral.qayd.ui.StatementScreen
import lb.kiral.qayd.ui.EntryFormScreen
import lb.kiral.qayd.ui.LoginScreen
import lb.kiral.qayd.ui.ProductFormScreen
import lb.kiral.qayd.ui.ProductsScreen
import lb.kiral.qayd.ui.ReceiptScreen
import lb.kiral.qayd.ui.RemindersScreen
import lb.kiral.qayd.ui.SalesScreen
import lb.kiral.qayd.ui.TillScreen
import lb.kiral.qayd.ui.Motion
import lb.kiral.qayd.ui.QaydTheme
import lb.kiral.qayd.ui.ToastLine

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val state = QaydState(Store(filesDir))
        state.load()
        // Every way the app comes back to life syncs the same way: opening it, coming back to the
        // front, and the network coming back. The store is on screen at once either way.
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                state.autoSync()
                state.startPolling()
            }

            override fun onStop(owner: LifecycleOwner) {
                state.stopPolling()
            }
        })
        runCatching {
            getSystemService(ConnectivityManager::class.java)
                ?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        state.autoSync()
                    }
                })
        }
        setContent { QaydApp(state, splash = true) }
    }
}

/**
 * The whole app: one route at a time, the file behind it, and the update check that runs on every
 * open so a newer build is offered without him going back to GitHub.
 */
@Composable
fun QaydApp(
    state: QaydState,
    checkForUpdates: Boolean = true,
    splash: Boolean = false,
    requireSession: Boolean = true
) {
    var splashDone by remember { mutableStateOf(!splash) }
    QaydTheme(state.theme) {
        BackHandler(enabled = state.route !is Route.Home) { state.back() }

        if (checkForUpdates) {
            LaunchedEffect(Unit) { state.refreshUpdate() }
        }
        // Every screen he opens asks the server what is new, through the same sync as everything
        // else. The shell tests run without a server, so this rides the same flag as the update check.
        LaunchedEffect(state.route, state.signedIn) {
            if (checkForUpdates && state.signedIn) state.autoSync()
        }
        // The front door. On a fresh install, and on any launch with no stored session, the way in
        // is the whole screen: the shop behind it is not built at all, so nothing of it can be
        // tapped, read out by a screen reader, or reached by a back gesture.
        val gated = requireSession && splashDone && !state.signedIn

        AppBackground {
            if (gated) {
                LoginScreen(state, dismissible = false)
            } else {
                AnimatedContent(
                    targetState = state.route,
                    transitionSpec = { screenTransition(initialState.depth, targetState.depth) },
                    label = "screen"
                ) { route ->
                    when (route) {
                        is Route.Home -> HomeShell(state)
                        is Route.Customer -> CustomerScreen(state, route.id)
                        is Route.Form -> EntryFormScreen(state, route)
                        is Route.Statement -> StatementScreen(state, route.customerId)
                        is Route.Products -> ProductsScreen(state)
                        is Route.ProductForm -> ProductFormScreen(state, route.id)
                        is Route.Till -> TillScreen(state)
                        is Route.Sales -> SalesScreen(state)
                        is Route.Reminders -> RemindersScreen(state)
                        is Route.Receipt -> ReceiptScreen(state, route.id)
                    }
                }

                ToastLine(
                    message = state.message,
                    onGone = { state.message = null },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(top = 70.dp, start = 16.dp, end = 16.dp)
                )

                if (state.showLogin) {
                    LoginScreen(state)
                }
            }

            // The ledger page opens over the app, which is already built underneath: nothing waits
            // on the network or on the file, and the splash leaves on its own.
            if (!splashDone) {
                SplashScreen(onDone = { splashDone = true })
            }
        }
    }
}

/** Deeper screens come in from the start edge and leave towards it; going back reverses the motion. */
private fun screenTransition(fromDepth: Int, toDepth: Int): ContentTransform {
    val spring = spring<IntOffset>(stiffness = 420f, dampingRatio = 0.88f)
    val forward = toDepth >= fromDepth
    return if (forward) {
        (slideInHorizontally(animationSpec = spring) { -it / 5 } + fadeIn(animationSpec = Motion.enter)) togetherWith
            (fadeOut(animationSpec = Motion.exit) + slideOutHorizontally(animationSpec = spring) { it / 9 })
    } else {
        (slideInHorizontally(animationSpec = spring) { it / 5 } + fadeIn(animationSpec = Motion.enter)) togetherWith
            (fadeOut(animationSpec = Motion.exit) + slideOutHorizontally(animationSpec = spring) { -it / 9 })
    }
}
