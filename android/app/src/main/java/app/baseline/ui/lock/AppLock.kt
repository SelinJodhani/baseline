package app.baseline.ui.lock

import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/** Fingerprint / face (weak is fine for an app lock) or the phone's own PIN, pattern or password. */
object AppLock {
    private val authenticators = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    /** Whether the phone has something to unlock with. Without a screen lock there's nothing to check against. */
    fun available(ctx: Context): Boolean {
        val bm = BiometricManager.from(ctx)
        return if (Build.VERSION.SDK_INT >= 30) bm.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
        else ctx.getSystemService(android.app.KeyguardManager::class.java).isDeviceSecure
    }

    fun prompt(activity: FragmentActivity, title: String, onSuccess: () -> Unit) {
        val info = BiometricPrompt.PromptInfo.Builder().setTitle(title).apply {
            if (Build.VERSION.SDK_INT >= 30) setAllowedAuthenticators(authenticators)
            else @Suppress("DEPRECATION") setDeviceCredentialAllowed(true)
        }.build()
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
        })
        prompt.authenticate(info)
    }
}

private tailrec fun Context.activity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is android.content.ContextWrapper -> baseContext.activity()
    else -> null
}

/** Opaque cover over the app until unlocked; asks straight away, with a button for a second try. */
@Composable
fun LockScreen(onUnlocked: () -> Unit) {
    val ctx = LocalContext.current
    val activity = remember(ctx) { ctx.activity() }
    fun ask() { activity?.let { AppLock.prompt(it, "Unlock Baseline", onUnlocked) } ?: onUnlocked() }
    LaunchedEffect(Unit) { ask() }
    Surface(
        Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null) {},
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(16.dp))
            Text("Baseline is locked", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(24.dp))
            Button(onClick = { ask() }) { Text("Unlock") }
        }
    }
}

/** For the settings toggle: turning the lock on needs one successful unlock, so nobody locks themselves out. */
fun confirmLock(ctx: Context, onConfirmed: () -> Unit): Boolean {
    val activity = ctx.activity() ?: return false
    if (!AppLock.available(ctx)) return false
    AppLock.prompt(activity, "Turn on app lock", onConfirmed)
    return true
}
