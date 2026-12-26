package com.proboo.app.focus

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlarmOn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.proboo.app.MainActivity
import com.proboo.app.ui.MainModel
import com.proboo.app.ui.Panel
import com.proboo.app.ui.ProTheme
import com.proboo.app.ui.aurora
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** A system-delivered timer alarm only. Never started by a background worker. */
@AndroidEntryPoint
class FocusAlarmActivity : ComponentActivity() {
    @Inject lateinit var repo: FocusRepository
    private var requested by mutableLongStateOf(-1L)
    private var unlocked by mutableStateOf(false)
    private val guard by lazy { requireNotNull(getSystemService(KeyguardManager::class.java)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requested = intent.data?.lastPathSegment?.toLongOrNull() ?: -1L
        if (requested < 1L) { finish(); return }
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContent {
            ProTheme("Dark") {
                val id = requested
                var session by remember(id) { mutableStateOf<FocusSession?>(null) }
                var ready by remember(id) { mutableStateOf(false) }
                LaunchedEffect(id) {
                    repo.restore { runOnUiThread { ready = true } }
                }
                LaunchedEffect(id, ready) {
                    if (ready) combine(repo.current, repo.alerts.visible) { row, visible ->
                        row?.takeIf { it.readyForAlarm(id) && visible == id }
                    }.collect { valid ->
                        session = valid
                        if (valid == null) finish()
                    }
                }
                val close = { repo.silence(id); finish() }
                BackHandler(onBack = close)
                session?.let { row ->
                    AlarmReview(
                        repo = repo, session = row, unlocked = unlocked,
                        dismiss = close,
                        unlock = {
                            guard.requestDismissKeyguard(this@FocusAlarmActivity,
                                object : KeyguardManager.KeyguardDismissCallback() {
                                    override fun onDismissSucceeded() {
                                        unlocked = !guard.isDeviceLocked && !guard.isKeyguardLocked
                                    }
                                })
                        },
                        completed = { finish() }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        requested = intent.data?.lastPathSegment?.toLongOrNull() ?: -1L
    }

    override fun onResume() {
        super.onResume()
        unlocked = !guard.isDeviceLocked && !guard.isKeyguardLocked
    }

    override fun onPause() {
        unlocked = false
        super.onPause()
    }
}

/** Foreground fallback when Android displays a heads-up notification instead of a full-screen intent. */
@Composable
fun FocusCompletion(vm: MainModel) {
    val repo = vm.focus
    val id by repo.alerts.visible.collectAsStateWithLifecycle()
    val session by repo.current.collectAsStateWithLifecycle(null)
    var foreground by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        foreground = true
        onPauseOrDispose { foreground = false }
    }
    val row = session ?: return
    if (!foreground || !row.readyForAlarm(id ?: return)) return
    val dismiss = { repo.silence(row.id) }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(
        dismissOnClickOutside = false, usePlatformDefaultWidth = false,
        securePolicy = SecureFlagPolicy.SecureOn, decorFitsSystemWindows = false
    )) {
        AlarmReview(repo, row, true, dismiss, unlock = null) { credit ->
            vm.message.value = if (credit > 0) "Session complete · $credit reward minutes earned" else "Session saved"
        }
    }
}

private fun Context.openFocus() {
    startActivity(Intent(this, MainActivity::class.java).putExtra("route", "focus")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
}

@Composable
private fun AlarmReview(
    repo: FocusRepository, session: FocusSession, unlocked: Boolean, dismiss: () -> Unit,
    unlock: (() -> Unit)?, completed: (Int) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var result by rememberSaveable(session.id) { mutableStateOf("") }
    var saving by remember(session.id) { mutableStateOf(false) }
    var error by remember(session.id) { mutableStateOf("") }
    val workProof = session.pkg != null
    val mayFinish = unlocked || (!workProof && session.taskId == null)
    val isBreak = session.kind == "Break"
    val guard = remember(context) { context.getSystemService(KeyguardManager::class.java) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().aurora().safeDrawingPadding().imePadding(),
            contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) {
                    Icon(Icons.Rounded.AlarmOn, null, tint = MaterialTheme.colorScheme.primary)
                    Text("ProBoo  ·  Timer", style = MaterialTheme.typography.titleMedium)
                }
                Text(if (isBreak) "Break complete" else "Focus complete",
                    style = MaterialTheme.typography.headlineLarge)
                Text("${session.elapsed / FocusMath.MIN} min", style = MaterialTheme.typography.displayMedium,
                    color = MaterialTheme.colorScheme.primary)
                Panel {
                    Hint("Started ${timestamp(session.started)}")
                    if (unlocked && !isBreak) {
                        Text(session.objective, style = MaterialTheme.typography.titleMedium)
                        Hint(listOfNotNull(session.label.takeIf { it.isNotBlank() },
                            "${session.interruptions} interruptions").joinToString("  ·  "))
                        if (session.taskId != null) Hint("This saves your focus session. Review the linked task in Tasks.")
                        OutlinedTextField(value = result, onValueChange = { result = it.take(500) },
                            modifier = Modifier.fillMaxWidth(), maxLines = 4, shape = MaterialTheme.shapes.medium,
                            label = { Text(if (workProof) "What did you finish?" else "Outcome (optional)") })
                    } else if (isBreak) {
                        Text("Ready for your next task?", style = MaterialTheme.typography.titleMedium)
                    } else {
                        Hint("Unlock to review your work and enter an outcome.")
                    }
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                if (mayFinish) {
                    Button(onClick = {
                        if (!saving) {
                            saving = true
                            scope.launch {
                                try {
                                    if ((workProof || session.taskId != null) && guard?.isDeviceLocked != false) {
                                        error = "Unlock your phone to confirm this session."
                                    } else {
                                        completed(repo.finish(session.id, result, true))
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    error = "Could not save. Check your storage and try again."
                                } finally {
                                    saving = false
                                }
                            }
                        }
                    }, enabled = !saving && (!workProof || result.isNotBlank()),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
                        Text(if (workProof) "Confirm outcome" else "Mark complete")
                    }
                }
                if (!unlocked && unlock != null) {
                    OutlinedButton(onClick = unlock, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                        Text("Unlock to review")
                    }
                } else if (unlocked) {
                    OutlinedButton(onClick = {
                        if (runCatching { context.openFocus() }.isSuccess) dismiss()
                        else error = "Open ProBoo from your app drawer to review this session."
                    }, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) { Text("Open Focus") }
                }
                TextButton(onClick = dismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Silence and review later")
                }
            }
        }
    }
}
