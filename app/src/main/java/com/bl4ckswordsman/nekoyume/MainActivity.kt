package com.bl4ckswordsman.nekoyume

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bl4ckswordsman.nekoyume.ui.mixer.SoundMixerScreen
import com.bl4ckswordsman.nekoyume.ui.mixer.SoundMixerViewModel
import com.bl4ckswordsman.nekoyume.ui.theme.NekoyumeTheme
import dagger.hilt.android.AndroidEntryPoint

/**
 * Main Activity hosting the Nekoyume Material 3 Expressive Sound Mixer experience.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val viewModel: SoundMixerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NekoyumeTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val context = LocalContext.current

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { isGranted ->
                    viewModel.onNotificationPermissionResult(isGranted)
                }

                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) == PackageManager.PERMISSION_GRANTED
                        viewModel.onNotificationPermissionChecked(granted)
                    }
                }

                SoundMixerScreen(
                    uiState = uiState,
                    onToggleTrack = { trackId ->
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            !uiState.serviceState.hasNotificationPermission
                        ) {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        viewModel.onToggleTrack(trackId)
                    },
                    onTrackVolumeChange = viewModel::onTrackVolumeChange,
                    onTrackMuteToggle = viewModel::onTrackMuteToggle,
                    onMasterVolumeChange = viewModel::onMasterVolumeChange,
                    onPlayPauseClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            !uiState.serviceState.hasNotificationPermission
                        ) {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        viewModel.onPlayPauseClick()
                    },
                    onStopClick = viewModel::onStopClick,
                    onRetryCatalog = viewModel::loadCatalog,
                    onDismissPermissionWarning = viewModel::onDismissNotificationWarning
                )
            }
        }
    }
}
