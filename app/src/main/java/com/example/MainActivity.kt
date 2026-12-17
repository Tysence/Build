package com.example

import android.app.ActivityManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import android.net.Uri
import com.example.data.backup.OpenBackupDocumentContract
import com.example.data.local.NotePhotoStorage
import com.example.guard.GuardAccessibilityService
import com.example.security.BiometricAuthHelper
import com.example.security.PendingAuthPurpose
import com.example.ui.ExternalPickerRequest
import com.example.ui.IsleApp
import com.example.ui.IsleViewModel
import com.example.widget.BuildWidgetType
import com.example.widget.WidgetIntentHelper
import com.example.widget.WidgetPreviewPublisher
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

class MainActivity : FragmentActivity() {

    private val viewModel: IsleViewModel by viewModels()
    private lateinit var biometricPrompt: BiometricPrompt
    private var focusLockTaskRequested: Boolean = false
    private var pendingNoteCaptureUri: Uri? = null
    private var pendingNoteCapturePath: String? = null
    private var pendingWidgetBgType: BuildWidgetType? = null
    private var systemStateReceiverRegistered: Boolean = false

    private val systemStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    viewModel.onSystemScreenOrTimeChanged(
                        screenInteractive = false,
                        isTimeOrTimezoneChange = false
                    )
                }
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT -> {
                    viewModel.onSystemScreenOrTimeChanged(
                        screenInteractive = true,
                        isTimeOrTimezoneChange = false
                    )
                }
                Intent.ACTION_DATE_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_TIME_CHANGED -> {
                    viewModel.onSystemScreenOrTimeChanged(
                        screenInteractive = true,
                        isTimeOrTimezoneChange = true
                    )
                }
            }
        }
    }

    // Registered as Activity properties so results are never dropped when App Lock re-locks in onStop().
    private val pickProfilePhotoLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.saveProfilePhoto(uri)
        }
    }

    private val fallbackProfilePhotoLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            viewModel.saveProfilePhoto(uri)
        }
    }

    private val pickNotePhotoLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.attachNotePhotoFromUri(uri)
        }
    }

    private val fallbackNotePhotoLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            viewModel.attachNotePhotoFromUri(uri)
        }
    }

    private val captureNotePhotoLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingNoteCaptureUri
        val path = pendingNoteCapturePath
        pendingNoteCaptureUri = null
        pendingNoteCapturePath = null
        if (success && uri != null) {
            viewModel.attachNotePhotoFromUri(uri)
        } else if (!path.isNullOrBlank()) {
            runCatching { File(path).delete() }
        }
    }

    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackupToUri(uri)
        }
    }

    private val importBackupLauncher = registerForActivityResult(
        OpenBackupDocumentContract()
    ) { uri ->
        if (uri != null) {
            viewModel.importBackupFromUri(uri)
        }
    }

    private val pickWidgetBgLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val type = pendingWidgetBgType
        pendingWidgetBgType = null
        if (uri != null && type != null) {
            viewModel.saveWidgetBackgroundFromUri(type, uri)
        }
    }

    private val fallbackWidgetBgLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        val type = pendingWidgetBgType
        pendingWidgetBgType = null
        if (uri != null && type != null) {
            viewModel.saveWidgetBackgroundFromUri(type, uri)
        }
    }

    private val pickFocusBgLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.saveFocusBackgroundFromUri(uri)
        }
    }

    private val fallbackFocusBgLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            viewModel.saveFocusBackgroundFromUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getString(KEY_PENDING_NOTE_CAPTURE_URI)?.let { raw ->
            pendingNoteCaptureUri = runCatching { Uri.parse(raw) }.getOrNull()
        }
        pendingNoteCapturePath = savedInstanceState?.getString(KEY_PENDING_NOTE_CAPTURE_PATH)
        savedInstanceState?.getString(KEY_PENDING_WIDGET_BG_TYPE)?.let { raw ->
            pendingWidgetBgType = runCatching { BuildWidgetType.valueOf(raw) }.getOrNull()
        }
        enableEdgeToEdge()
        handleWidgetIntentIfNeeded(intent)
        WidgetPreviewPublisher.publishGeneratedPreviewsOnce(applicationContext)

        // Apply FLAG_SECURE synchronously before the first frame if App Lock is enabled.
        applyWindowPrivacy(viewModel.appLockState.value.shouldSecureWindow)

        // Instantiate BiometricPrompt in onCreate so active system prompts reconnect across
        // configuration changes (e.g. screen rotation) without losing authentication callbacks.
        biometricPrompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val purpose = viewModel.appLockController.onAuthenticationSucceeded()
                    if (purpose == PendingAuthPurpose.STOP_FOCUS_SESSION) {
                        viewModel.stopFocusSessionAfterAuth()
                    }
                }

                override fun onAuthenticationFailed() {
                    viewModel.appLockController.onAuthenticationFailedAttempt()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    val wasStopFocus = viewModel.appLockState.value.pendingPurpose == PendingAuthPurpose.STOP_FOCUS_SESSION
                    viewModel.appLockController.onAuthenticationError(errorCode)
                    if (wasStopFocus) {
                        val localized = createActiveLocaleContext()
                        Toast.makeText(
                            localized,
                            localized.getString(R.string.focus_stop_cancelled_toast),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        )

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.appLockState.collect { lockState ->
                    applyWindowPrivacy(lockState.shouldSecureWindow)
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.pickerRequests.collect { request ->
                    launchExternalPicker(request)
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                viewModel.isFocusSessionLocked.collect { active ->
                    applyFocusSessionLock(active)
                }
            }
        }

        setContent {
            IsleApp(
                viewModel = viewModel,
                onOpenUsageSettings = {
                    runCatching { startActivity(viewModel.getUsageAccessIntent()) }
                },
                onOpenAccessibilitySettings = {
                    runCatching { startActivity(viewModel.getAccessibilitySettingsIntent()) }
                },
                onOpenColorCorrectionSettings = {
                    runCatching { startActivity(viewModel.getColorCorrectionSettingsIntent()) }
                },
                onRequestUnlock = {
                    launchBiometricPrompt(
                        purpose = PendingAuthPurpose.UNLOCK_APP,
                        isAutoPrompt = false
                    )
                },
                onRequestToggleAppLock = { desiredEnabled ->
                    handleToggleAppLock(desiredEnabled)
                },
                onRequestStopFocusSession = {
                    handleStopFocusSession()
                },
                onLockedBack = {
                    moveTaskToBack(true)
                }
            )
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingNoteCaptureUri?.let { outState.putString(KEY_PENDING_NOTE_CAPTURE_URI, it.toString()) }
        pendingNoteCapturePath?.let { outState.putString(KEY_PENDING_NOTE_CAPTURE_PATH, it) }
        pendingWidgetBgType?.let { outState.putString(KEY_PENDING_WIDGET_BG_TYPE, it.name) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWidgetIntentIfNeeded(intent)
    }

    private fun handleWidgetIntentIfNeeded(intent: Intent?) {
        val destination = intent?.getStringExtra(WidgetIntentHelper.EXTRA_WIDGET_DESTINATION) ?: return
        intent.removeExtra(WidgetIntentHelper.EXTRA_WIDGET_DESTINATION)
        viewModel.handleWidgetDestination(destination)
    }

    override fun onStart() {
        super.onStart()
        if (!systemStateReceiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_DATE_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_TIME_CHANGED)
            }
            runCatching {
                ContextCompat.registerReceiver(
                    this,
                    systemStateReceiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                systemStateReceiverRegistered = true
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val policy = BiometricAuthHelper.checkPolicy(this)
        viewModel.appLockController.updateAvailability(policy.availability)

        // Re-check Usage Access & Accessibility permissions, start live polling/ticking, and force-refresh today's snapshot.
        viewModel.onAppResumed()

        applyFocusSessionLock(viewModel.isFocusSessionActiveNow())

        // Launch Android's native BiometricPrompt once per lock cycle after the window attaches.
        val isFocusBounce = intent?.getBooleanExtra(EXTRA_FOCUS_BOUNCE, false) == true &&
            viewModel.isFocusSessionActiveNow()
        if (isFocusBounce) {
            intent?.removeExtra(EXTRA_FOCUS_BOUNCE)
        }
        if (!isFocusBounce && viewModel.appLockController.shouldAutoPromptOnForeground()) {
            window.decorView.post {
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                    viewModel.appLockController.shouldAutoPromptOnForeground()
                ) {
                    launchBiometricPrompt(
                        purpose = PendingAuthPurpose.UNLOCK_APP,
                        isAutoPrompt = true
                    )
                }
            }
        }
    }

    override fun onPause() {
        viewModel.onAppPaused()
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus &&
            viewModel.isFocusSessionActiveNow() &&
            !viewModel.appLockState.value.isPromptInFlight
        ) {
            // Immediately scan interactive windows in case Smart Sidebar or a floating/small
            // window opened on top of Build during an active Focus Session.
            GuardAccessibilityService.requestFocusWindowCheck()
        }
    }

    @Suppress("DEPRECATION")
    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean) {
        super.onMultiWindowModeChanged(isInMultiWindowMode)
        if (isInMultiWindowMode && viewModel.isFocusSessionActiveNow()) {
            GuardAccessibilityService.requestFocusWindowCheck()
        }
    }

    override fun onStop() {
        if (systemStateReceiverRegistered) {
            runCatching { unregisterReceiver(systemStateReceiver) }
            systemStateReceiverRegistered = false
        }
        super.onStop()
        viewModel.syncLauncherIconNow()
        viewModel.appLockController.onBackgrounded(
            isChangingConfigurations = isChangingConfigurations,
            suppressLockForFocusBounce = viewModel.isFocusSessionActiveNow()
        )
    }

    private fun applyFocusSessionLock(active: Boolean) {
        if (active) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val alreadyPinned = am != null && am.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE
            if (!alreadyPinned && !focusLockTaskRequested) {
                focusLockTaskRequested = true
                runCatching { startLockTask() }.onFailure { focusLockTaskRequested = false }
            }
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val isPinned = am != null && am.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE
            if (focusLockTaskRequested || isPinned) {
                focusLockTaskRequested = false
                runCatching { stopLockTask() }
            }
        }
    }

    private fun handleToggleAppLock(desiredEnabled: Boolean) {
        val current = viewModel.appLockState.value
        if (current.isEnabled == desiredEnabled || current.isPromptInFlight) return

        val policy = BiometricAuthHelper.checkPolicy(this)
        viewModel.appLockController.updateAvailability(policy.availability)

        if (desiredEnabled) {
            if (!policy.canAuthenticate) {
                viewModel.appLockController.onPromptUnavailable(
                    availability = policy.availability,
                    purpose = PendingAuthPurpose.ENABLE_APP_LOCK
                )
                return
            }
            launchBiometricPrompt(
                purpose = PendingAuthPurpose.ENABLE_APP_LOCK,
                isAutoPrompt = false
            )
        } else {
            if (!policy.canAuthenticate) {
                // Already unlocked inside Settings and OS credentials were removed: allow disabling cleanly.
                viewModel.appLockController.disableWhenDeviceAuthUnavailableAndUnlocked()
                return
            }
            launchBiometricPrompt(
                purpose = PendingAuthPurpose.DISABLE_APP_LOCK,
                isAutoPrompt = false
            )
        }
    }

    private fun handleStopFocusSession() {
        if (!viewModel.isFocusSessionActiveNow()) return
        if (viewModel.appLockState.value.isPromptInFlight) return

        val policy = BiometricAuthHelper.checkPolicy(this)
        viewModel.appLockController.updateAvailability(policy.availability)
        if (!policy.canAuthenticate) {
            viewModel.requestFocusStopNoLockDialog()
            return
        }
        launchBiometricPrompt(
            purpose = PendingAuthPurpose.STOP_FOCUS_SESSION,
            isAutoPrompt = false
        )
    }

    private fun launchBiometricPrompt(
        purpose: PendingAuthPurpose,
        isAutoPrompt: Boolean
    ) {
        if (viewModel.appLockState.value.isPromptInFlight) return

        val policy = BiometricAuthHelper.checkPolicy(this)
        viewModel.appLockController.updateAvailability(policy.availability)
        if (!policy.canAuthenticate) {
            viewModel.appLockController.onPromptUnavailable(policy.availability, purpose)
            return
        }

        val localizedContext = createActiveLocaleContext()
        val (titleRes, subtitleRes) = when (purpose) {
            PendingAuthPurpose.UNLOCK_APP -> {
                R.string.app_lock_prompt_unlock_title to R.string.app_lock_prompt_unlock_subtitle
            }
            PendingAuthPurpose.ENABLE_APP_LOCK -> {
                R.string.app_lock_prompt_enable_title to R.string.app_lock_prompt_enable_subtitle
            }
            PendingAuthPurpose.DISABLE_APP_LOCK -> {
                R.string.app_lock_prompt_disable_title to R.string.app_lock_prompt_disable_subtitle
            }
            PendingAuthPurpose.STOP_FOCUS_SESSION -> {
                R.string.focus_stop_auth_title to R.string.focus_stop_auth_subtitle
            }
            PendingAuthPurpose.NONE -> return
        }

        val promptInfo = BiometricAuthHelper.buildPromptInfo(
            title = localizedContext.getString(titleRes),
            subtitle = localizedContext.getString(subtitleRes),
            allowedAuthenticators = policy.allowedAuthenticators
        )

        viewModel.appLockController.onPromptStarted(purpose = purpose, isAutoPrompt = isAutoPrompt)
        runCatching {
            biometricPrompt.authenticate(promptInfo)
        }.onFailure {
            viewModel.appLockController.onAuthenticationError(BiometricPrompt.ERROR_UNABLE_TO_PROCESS)
        }
    }

    private fun createActiveLocaleContext(): Context {
        val tag = viewModel.uiState.value.prefs.languageMode.localeTag ?: return this
        val locale = Locale.forLanguageTag(tag)
        val config = Configuration(resources.configuration).apply { setLocale(locale) }
        return createConfigurationContext(config)
    }

    private fun launchExternalPicker(request: ExternalPickerRequest) {
        when (request) {
            ExternalPickerRequest.PickProfilePhoto -> {
                try {
                    pickProfilePhotoLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                } catch (_: ActivityNotFoundException) {
                    try {
                        fallbackProfilePhotoLauncher.launch("image/*")
                    } catch (_: ActivityNotFoundException) {
                        viewModel.onPickerUnavailable(request)
                    }
                }
            }

            ExternalPickerRequest.PickNotePhoto -> {
                try {
                    pickNotePhotoLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                } catch (_: ActivityNotFoundException) {
                    try {
                        fallbackNotePhotoLauncher.launch("image/*")
                    } catch (_: ActivityNotFoundException) {
                        viewModel.onPickerUnavailable(request)
                    }
                }
            }

            ExternalPickerRequest.CaptureNotePhoto -> {
                val target = NotePhotoStorage.createCameraCaptureTarget(this)
                if (target == null) {
                    viewModel.onPickerUnavailable(request)
                    return
                }
                val (file, uri) = target
                pendingNoteCaptureFile(file, uri)
                try {
                    captureNotePhotoLauncher.launch(uri)
                } catch (_: ActivityNotFoundException) {
                    pendingNoteCaptureUri = null
                    pendingNoteCapturePath = null
                    runCatching { file.delete() }
                    viewModel.onPickerUnavailable(request)
                }
            }

            is ExternalPickerRequest.PickWidgetBackground -> {
                pendingWidgetBgType = request.widgetType
                try {
                    pickWidgetBgLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                } catch (_: ActivityNotFoundException) {
                    try {
                        fallbackWidgetBgLauncher.launch("image/*")
                    } catch (_: ActivityNotFoundException) {
                        pendingWidgetBgType = null
                        viewModel.onPickerUnavailable(request)
                    }
                }
            }

            ExternalPickerRequest.PickFocusBackground -> {
                try {
                    pickFocusBgLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                } catch (_: ActivityNotFoundException) {
                    try {
                        fallbackFocusBgLauncher.launch("image/*")
                    } catch (_: ActivityNotFoundException) {
                        viewModel.onPickerUnavailable(request)
                    }
                }
            }

            is ExternalPickerRequest.ExportBackup -> {
                try {
                    exportBackupLauncher.launch(request.suggestedFileName)
                } catch (_: ActivityNotFoundException) {
                    viewModel.onPickerUnavailable(request)
                }
            }

            ExternalPickerRequest.ImportBackup -> {
                try {
                    importBackupLauncher.launch(arrayOf("*/*"))
                } catch (_: ActivityNotFoundException) {
                    viewModel.onPickerUnavailable(request)
                }
            }
        }
    }

    private fun pendingNoteCaptureFile(file: File, uri: Uri) {
        pendingNoteCapturePath = file.absolutePath
        pendingNoteCaptureUri = uri
    }

    private fun applyWindowPrivacy(secure: Boolean) {
        if (secure) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(!secure)
        }
    }

    companion object {
        const val EXTRA_FOCUS_BOUNCE = "extra_focus_bounce"
        private const val KEY_PENDING_NOTE_CAPTURE_URI = "pending_note_capture_uri"
        private const val KEY_PENDING_NOTE_CAPTURE_PATH = "pending_note_capture_path"
        private const val KEY_PENDING_WIDGET_BG_TYPE = "pending_widget_bg_type"
    }
}
