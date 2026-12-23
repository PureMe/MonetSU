package com.monetcarlos.monetsu.manager

import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Bundle
import android.os.CancellationSignal
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.monetcarlos.monetsu.manager.R

internal class IdentityProtection(private val activity: LocalizedActivity) {
    private var prompt: CancellationSignal? = null

    fun run(required: Boolean = enabled(), action: () -> Unit) {
        if (!required) {
            action()
            return
        }
        if (prompt != null || activity.isFinishing || activity.isDestroyed) return

        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (activity.getSystemService(BiometricManager::class.java).canAuthenticate(authenticators) !=
            BiometricManager.BIOMETRIC_SUCCESS
        ) {
            Toast.makeText(activity, R.string.ms_identity_unavailable, Toast.LENGTH_LONG).show()
            return
        }
        val pending = CancellationSignal()
        prompt = pending
        BiometricPrompt.Builder(activity)
            .setTitle(activity.getString(R.string.ms_identity_required))
            .setAllowedAuthenticators(authenticators)
            .setConfirmationRequired(true)
            .build()
            .authenticate(pending, activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (prompt !== pending) return
                    prompt = null
                    if (!activity.isFinishing && !activity.isDestroyed) action()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (prompt === pending) prompt = null
                }
            })
    }

    fun dispose() {
        val pending = prompt
        prompt = null
        pending?.cancel()
    }

    companion object {
        private const val KEY = "require_identity_for_actions"
        fun enabled(): Boolean = MonetSUSettings.getPreferences().getBoolean(KEY, false)
        fun setEnabled(enabled: Boolean) {
            MonetSUSettings.getPreferences().edit().putBoolean(KEY, enabled).apply()
        }
    }
}

class SecurityActivity : SubpageActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showSubpage {
            ShakeGuide(lifecycle, R.string.ms_security, R.string.ms_identity_hint)
            var enabled by remember { mutableStateOf(IdentityProtection.enabled()) }
            Page(stringResource(R.string.ms_security), ::returnToParent) {
                Block {
                    Row(Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Label(stringResource(R.string.ms_identity_required), 17, weight = FontWeight.Medium)
                            Label(stringResource(R.string.ms_identity_hint), 13, muted())
                        }
                        Switch(enabled, stringResource(R.string.ms_identity_required), optimistic = false) { value ->
                            identity.run(required = true) {
                                IdentityProtection.setEnabled(value)
                                enabled = value
                            }
                        }
                    }
                }
            }
        }
    }
}
