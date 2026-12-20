package com.sepideh.lilo.password.presentation

import com.sepideh.lilo.password.domain.crypto.UnlockResult
import com.sepideh.lilo.password.domain.crypto.PasswordUnlockRequest
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import android.hardware.biometrics.BiometricPrompt
import android.hardware.biometrics.BiometricManager
import android.os.Build
import android.os.CancellationSignal
import android.security.keystore.KeyProperties
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import com.sepideh.lilo.password.data.AndroidVaultCrypto
import com.sepideh.lilo.password.domain.crypto.VaultCrypto
import lilo.composeapp.generated.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

private fun Context.activity(): Activity = when (this) { is Activity -> this; is ContextWrapper -> baseContext.activity(); else -> error("No activity") }

@Composable
actual fun rememberPasswordUnlocker(onResult: (UnlockResult) -> Unit): (PasswordUnlockRequest) -> Unit {
    val activity = LocalContext.current.activity()
    val crypto = koinInject<VaultCrypto>() as AndroidVaultCrypto
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val callback by rememberUpdatedState(onResult)
    val title = stringResource(Res.string.password_unlock_title)
    val reason = stringResource(Res.string.password_unlock_reason)
    val cancel = stringResource(Res.string.cancel_button)
    var signal by remember { mutableStateOf<CancellationSignal?>(null) }
    var pending by remember { mutableStateOf<AndroidVaultCrypto.UnlockOperation?>(null) }
    var credentialRequest by remember { mutableStateOf<AndroidVaultCrypto.UnlockKey?>(null) }
    var unlockJob by remember { mutableStateOf<Job?>(null) }

    fun completeTimedUnlock(confirmed: Boolean, request: AndroidVaultCrypto.UnlockKey?) {
        unlockJob = scope.launch {
            deliverCredentialUnlockResult(
                lifecycle = lifecycle,
                confirmed = confirmed,
                request = request,
                unlock = { confirmedRequest ->
                    try {
                        // Timed operations start only after explicit authentication and foreground return.
                        val operation = confirmedRequest.prepareOperation()
                        crypto.completeUnlock(operation)
                        UnlockResult.SUCCESS
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        unlockFailure(error)
                    }
                },
                onResult = { callback(it) },
            )
        }
    }

    val credential = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (unlockJob?.isActive != true) {
            val request = credentialRequest
            credentialRequest = null
            completeTimedUnlock(result.resultCode == Activity.RESULT_OK, request)
        }
    }
    DisposableEffect(lifecycle) {
        onDispose {
            unlockJob?.cancel()
            credentialRequest = null
            val cancellation = signal
            signal = null
            cancellation?.cancel()
            pending?.input?.fill(0)
            pending = null
        }
    }
    fun showPrompt(request: AndroidVaultCrypto.UnlockKey) {
        val keyguard = activity.getSystemService(KeyguardManager::class.java)
        val policy = request.policy
        val timed = policy.userAuthenticationValidityDurationSeconds > 0
        // Pre-Android 11 keys retain their credential policy after an OS upgrade.
        val useCredentialConfirmation = Build.VERSION.SDK_INT < 30 ||
            (timed && policy.userAuthenticationType == KeyProperties.AUTH_DEVICE_CREDENTIAL)
        if (useCredentialConfirmation) {
            val intent = keyguard.createConfirmDeviceCredentialIntent(title, reason)
            if (intent != null) {
                credentialRequest = request
                credential.launch(intent)
            } else callback(UnlockResult.UNAVAILABLE)
            return
        }

        // KeyProperties and BiometricManager use different flag values.
        val authenticationTypes = policy.userAuthenticationType
        var authenticators = 0
        if (authenticationTypes and KeyProperties.AUTH_BIOMETRIC_STRONG != 0) {
            authenticators = authenticators or BiometricManager.Authenticators.BIOMETRIC_STRONG
        }
        if (authenticationTypes and KeyProperties.AUTH_DEVICE_CREDENTIAL != 0) {
            authenticators = authenticators or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        }
        val operation = if (timed) null else request.prepareOperation()
        pending = operation
        val cancellation = CancellationSignal()
        signal = cancellation
        val authenticationCallback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                if (signal !== cancellation) return
                signal = null; pending = null
                if (operation == null) {
                    completeTimedUnlock(confirmed = true, request = request)
                    return
                }
                try {
                    if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) { operation.input.fill(0); callback(UnlockResult.CANCELLED); return }
                    check(result.cryptoObject?.cipher === operation.cipher)
                    crypto.completeUnlock(operation); callback(UnlockResult.SUCCESS)
                } catch (e: Exception) { operation.input.fill(0); callback(unlockFailure(e)) }
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (signal !== cancellation) return
                android.util.Log.w("LiloPasswordAuth", "Authentication error code: $errorCode")
                signal = null; pending = null; operation?.input?.fill(0)
                callback(if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED || errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED) UnlockResult.CANCELLED else UnlockResult.FAILED)
            }
        }
        val builder = BiometricPrompt.Builder(activity).setTitle(title).setSubtitle(reason)
            .setAllowedAuthenticators(authenticators)
        if (authenticationTypes and KeyProperties.AUTH_DEVICE_CREDENTIAL == 0) {
            builder.setNegativeButton(cancel, activity.mainExecutor) { _, _ ->
                authenticationCallback.onAuthenticationError(BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED, "")
            }
        }
        val prompt = builder.build()
        // The Keystore window is not an app session. Hidden reveal/copy always prompts,
        // even if the timed key is already authorized. Only per-use keys use CryptoObject.
        if (operation == null) prompt.authenticate(cancellation, activity.mainExecutor, authenticationCallback)
        else prompt.authenticate(BiometricPrompt.CryptoObject(operation.cipher), cancellation, activity.mainExecutor, authenticationCallback)
    }

    return unlock@{ request ->
        if (signal != null || credentialRequest != null || unlockJob?.isActive == true) return@unlock
        crypto.lock()
        val generation = crypto.generation
        unlockJob = scope.launch {
            try {
                val resolved = crypto.resolveUnlock(request)
                // Catalog lookup suspends. Disposal or a background lock wins over launching a late prompt.
                if (crypto.generation != generation || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                    callback(UnlockResult.CANCELLED)
                } else showPrompt(resolved)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                credentialRequest = null
                pending?.input?.fill(0)
                pending = null
                signal = null
                callback(unlockFailure(error))
            }
        }
    }
}

@Composable
actual fun PasswordSessionEffect() {
    val crypto = koinInject<VaultCrypto>()
    val activityLifecycle = (LocalContext.current.activity() as androidx.lifecycle.LifecycleOwner).lifecycle
    DisposableEffect(activityLifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) crypto.lock() }
        activityLifecycle.addObserver(observer)
        onDispose { activityLifecycle.removeObserver(observer) }
    }
}

private fun unlockFailure(error: Exception): UnlockResult {
    android.util.Log.w("LiloPasswordAuth", error.javaClass.simpleName)
    return when (error) {
    is android.security.keystore.KeyPermanentlyInvalidatedException,
    is com.sepideh.lilo.password.domain.crypto.VaultKeyUnavailableException -> UnlockResult.KEY_UNAVAILABLE
    is com.sepideh.lilo.password.domain.crypto.DeviceLockRequiredException -> UnlockResult.UNAVAILABLE
    else -> UnlockResult.FAILED
}
}
