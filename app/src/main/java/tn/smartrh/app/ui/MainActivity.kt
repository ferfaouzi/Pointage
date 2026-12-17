@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package tn.smartrh.app.ui

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import tn.smartrh.app.SmartRhApp
import tn.smartrh.app.ui.components.Accent
import tn.smartrh.app.ui.components.Navy
import tn.smartrh.app.ui.screens.*

class MainActivity : FragmentActivity() {
    private lateinit var state: AppState

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        state = AppState(application as SmartRhApp)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Navy, secondary = Accent, tertiary = Accent)) { Root(state, this) }
        }
    }

    override fun onStop() {
        super.onStop()
        // Verrouillage automatique à la sortie de l'application.
        if (isFinishing) state.logout()
    }

    fun biometricAvailable(): Boolean =
        BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    /** Authentification par la biométrie de l'appareil : aucune donnée biométrique n'est lue ni stockée par l'application. */
    fun authenticate(title: String, onOk: () -> Unit, onError: (String) -> Unit) {
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onOk()
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onError(errString.toString())
        })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(title).setSubtitle("Smart RH Paie 2027")
            .setNegativeButtonText("Annuler").setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG).build())
    }
}

@Composable
fun Root(state: AppState, activity: MainActivity) {
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(state.message) { state.message?.let { snack.showSnackbar(it); state.message = null } }
    BackHandler(enabled = state.user != null && state.stack.size > 1) { state.back() }
    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            if (state.user != null) TopAppBar(
                title = { Text(state.route.title) },
                navigationIcon = {
                    if (state.stack.size > 1) IconButton(onClick = { state.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour", tint = Color.White) }
                },
                actions = {
                    IconButton(onClick = { state.home() }) { Icon(Icons.Filled.Home, "Accueil", tint = Color.White) }
                    IconButton(onClick = { state.logout() }) { Icon(Icons.AutoMirrored.Filled.ExitToApp, "Déconnexion", tint = Color.White) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Navy, titleContentColor = Color.White),
            )
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            when {
                !state.hr.isInitialized() -> SetupScreen(state)
                state.user == null -> LoginScreen(state, activity)
                else -> Column(Modifier.fillMaxSize()) {
                    when (val r = state.route) {
                        Route.Home -> HomeScreen(state)
                        Route.Pointage -> PointageScreen(state, activity)
                        Route.Planning -> PlanningScreen(state)
                        Route.Employees -> EmployeesScreen(state)
                        is Route.EmployeeDetail -> EmployeeDetailScreen(state, r.id)
                        Route.Grid -> GridScreen(state)
                        Route.Rules -> RulesScreen(state)
                        is Route.RuleDetail -> RuleDetailScreen(state, r.code)
                        Route.Leaves -> LeavesScreen(state)
                        Route.Payroll -> PayrollScreen(state)
                        is Route.PayslipDetail -> PayslipDetailScreen(state, r.id)
                        is Route.Compare -> CompareScreen(state, r.a, r.b)
                        Route.Finance -> FinanceScreen(state)
                        Route.Reports -> ReportsScreen(state)
                        Route.Assistant -> AssistantScreen(state)
                        Route.Dashboard -> DashboardScreen(state)
                        Route.Audit -> AuditScreen(state)
                        Route.Settings -> SettingsScreen(state, activity)
                        Route.Users -> UsersScreen(state)
                        Route.Conformity -> ConformityScreen(state)
                        is Route.ConformityResult -> ConformityResultScreen(state, r.refId)
                    }
                }
            }
        }
    }
}
