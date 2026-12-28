package kittoku.osc.activity

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.ui.res.stringResource
import androidx.preference.PreferenceManager
import kittoku.osc.R
import kittoku.osc.preference.OscPrefKey
import kittoku.osc.ui.screen.AppsScreen
import kittoku.osc.ui.screen.LogViewerScreen
import kittoku.osc.ui.screen.ProfilesScreen
import kittoku.osc.ui.state.rememberOscPreferenceStore
import kittoku.osc.ui.theme.OpenSstpTheme
import java.io.BufferedOutputStream

internal const val BLANK_ACTIVITY_TYPE_PROFILES = 0
internal const val BLANK_ACTIVITY_TYPE_APPS = 1
internal const val BLANK_ACTIVITY_TYPE_SAVE_CERT = 2
internal const val BLANK_ACTIVITY_TYPE_LOG_VIEWER = 3

internal const val EXTRA_KEY_TYPE = "TYPE"
internal const val EXTRA_KEY_CERT = "CERT"
internal const val EXTRA_KEY_FILENAME = "FILENAME"

class BlankActivity : AppCompatActivity() {
    private val saveCertLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.also { uri ->
                val certBytes = intent.getByteArrayExtra(EXTRA_KEY_CERT)
                if (certBytes != null) {
                    try {
                        contentResolver.openOutputStream(uri, "w")?.use { output ->
                            BufferedOutputStream(output).use { buffered ->
                                buffered.write(certBytes)
                                buffered.flush()
                            }
                        }
                        Toast.makeText(this, getString(R.string.msg_cert_saved), Toast.LENGTH_SHORT).show()
                    } catch (_: Exception) {
                        Toast.makeText(this, getString(R.string.msg_cert_save_failed), Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        finish()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val type = intent.extras?.getInt(EXTRA_KEY_TYPE, -1) ?: -1
        if (type == -1) {
            finish()
            return
        }

        if (type == BLANK_ACTIVITY_TYPE_SAVE_CERT) {
            if (savedInstanceState == null) {
                Intent(Intent.ACTION_CREATE_DOCUMENT).also {
                    it.addCategory(Intent.CATEGORY_OPENABLE)
                    it.setType("application/x-x509-ca-cert")
                    it.putExtra(Intent.EXTRA_TITLE, intent.getStringExtra(EXTRA_KEY_FILENAME))
                    saveCertLauncher.launch(it)
                }
            }
            return
        }

        enableEdgeToEdge()
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)

        setContent {
            OpenSstpTheme {
                val store = rememberOscPreferenceStore(prefs)
                when (type) {
                    BLANK_ACTIVITY_TYPE_APPS -> {
                        AppsScreen(
                            state = store.uiState,
                            onUpdateString = { key, value -> store.setString(key, value) },
                            onUpdateBoolean = { key, value -> store.setBoolean(key, value) },
                            onUpdateSelectedApps = { selected ->
                                store.setStringSet(OscPrefKey.ROUTE_SELECTED_APPS, selected)
                            },
                            onNavigateBack = { finish() },
                        )
                    }

                    BLANK_ACTIVITY_TYPE_LOG_VIEWER -> {
                        LogViewerScreen(
                            onNavigateBack = { finish() },
                        )
                    }

                    BLANK_ACTIVITY_TYPE_PROFILES -> {
                        Scaffold(
                            topBar = {
                                TopAppBar(
                                    title = { Text(stringResource(R.string.nav_profiles)) },
                                    navigationIcon = {
                                        IconButton(onClick = { finish() }) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                                contentDescription = stringResource(R.string.cd_back),
                                            )
                                        }
                                    },
                                )
                            },
                        ) { innerPadding ->
                            ProfilesScreen(
                                state = store.uiState,
                                onRequestSaveProfile = { finish() },
                                onRequestImportProfile = { finish() },
                                onRequestExportProfile = { finish() },
                                onLoadProfile = { entry ->
                                    if (store.loadProfile(entry)) {
                                        Toast.makeText(
                                            this,
                                            getString(R.string.msg_profile_loaded_toast),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                        setResult(Activity.RESULT_OK)
                                        finish()
                                    } else {
                                        Toast.makeText(
                                            this,
                                            getString(R.string.msg_invalid_profile),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                },
                                onDeleteProfile = { entry ->
                                    store.deleteProfile(entry.key)
                                    Toast.makeText(
                                        this,
                                        getString(R.string.msg_profile_deleted_toast),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                },
                                contentPadding = innerPadding,
                            )
                        }
                    }

                    else -> throw NotImplementedError(intent.toString())
                }
            }
        }
    }
}
