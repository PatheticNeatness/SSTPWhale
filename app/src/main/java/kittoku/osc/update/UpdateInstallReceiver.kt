package kittoku.osc.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal sealed interface UpdateInstallState {
    data object Idle : UpdateInstallState
    data object Committing : UpdateInstallState
    data object WaitingConfirmation : UpdateInstallState
    data object Succeeded : UpdateInstallState
    data object Cancelled : UpdateInstallState
    data class Failed(val message: String) : UpdateInstallState
}

internal object UpdateInstallBus {
    private val _state = MutableStateFlow<UpdateInstallState>(UpdateInstallState.Idle)
    val state: StateFlow<UpdateInstallState> = _state.asStateFlow()

    fun setState(newState: UpdateInstallState) {
        _state.value = newState
    }

    fun reset() {
        _state.value = UpdateInstallState.Idle
    }
}

internal class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(
            PackageInstaller.EXTRA_STATUS,
            PackageInstaller.STATUS_FAILURE,
        )

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                UpdateInstallBus.setState(UpdateInstallState.WaitingConfirmation)
                val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(confirmIntent) }.onFailure { err ->
                        UpdateInstallBus.setState(
                            UpdateInstallState.Failed(err.message ?: "Unable to open installer prompt"),
                        )
                    }
                } else {
                    UpdateInstallBus.setState(UpdateInstallState.Failed("Missing confirmation intent"))
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                UpdateInstallBus.setState(UpdateInstallState.Succeeded)
            }

            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                UpdateInstallBus.setState(UpdateInstallState.Cancelled)
            }

            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                    ?.takeIf { it.isNotBlank() }
                    ?: "Installer error code $status"
                UpdateInstallBus.setState(UpdateInstallState.Failed(msg))
            }
        }
    }
}
