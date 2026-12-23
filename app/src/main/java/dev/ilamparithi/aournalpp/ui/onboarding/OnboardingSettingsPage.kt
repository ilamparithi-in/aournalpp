package dev.ilamparithi.aournalpp.ui.onboarding

import android.content.Context
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.data.AppPreferences
import dev.ilamparithi.aournalpp.data.X11Preferences
import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment

@Suppress("DEPRECATION")
@Composable
fun OnboardingSettingsPage(
    context: Context,
    isMicPermissionGranted: Boolean = false,
    onRequestMicPermission: () -> Unit = {},
    onContinue: () -> Unit
) {
    val aournalPrefs = remember { AppPreferences.getGeneral(context) }
    val x11Prefs = remember { X11Preferences.getPrefs(context) }
    val runtimePrefs = remember { dev.ilamparithi.aournalpp.runtime.AppPreferences(context) }

    // 1. Intelligent Session Recovery
    var intelligentRecovery by remember {
        mutableStateOf(aournalPrefs.getBoolean("pref_intelligent_emergency_recovery", true))
    }

    // 2. Fullscreen Canvas
    var fullscreenCanvas by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_FULLSCREEN, false))
    }

    // 3. Reduce Animations
    var reduceAnimations by remember {
        mutableStateOf(aournalPrefs.getBoolean(LinuxEnvironment.PREF_KEY_REDUCE_ANIMATIONS, false))
    }

    // 4. Audio Recording Opt-in
    var audioOptIn by remember {
        mutableStateOf(runtimePrefs.isAudioOptIn() || isMicPermissionGranted)
    }
    LaunchedEffect(isMicPermissionGranted) {
        if (isMicPermissionGranted) {
            audioOptIn = true
            runtimePrefs.setAudioOptIn(true)
        }
    }

    // 3. Screen Idle Timeout
    var idleTimeout by remember {
        mutableStateOf(x11Prefs.getString(X11Preferences.KEY_SCREEN_IDLE_TIMEOUT, "system") ?: "system")
    }
    var showTimeoutMenu by remember { mutableStateOf(false) }

    val timeoutOptions = listOf(
        "system" to androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.timeout_system),
        "never" to androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.timeout_never),
        "1" to androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.timeout_1m),
        "5" to androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.timeout_5m),
        "15" to androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.timeout_15m)
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 16.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.onboarding_settings_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.onboarding_settings_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(18.dp))

        // Settings Group Card
        OutlinedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.outlinedCardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Column(modifier = Modifier.padding(vertical = 2.dp)) {
                // Setting 1: Intelligent Session Recovery
                ListItem(
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Default.Restore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    headlineContent = {
                        Text(
                            text = androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.pref_session_recovery_title),
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    supportingContent = {
                        Text(androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.pref_session_recovery_desc))
                    },
                    trailingContent = {
                        Switch(
                            checked = intelligentRecovery,
                            onCheckedChange = {
                                intelligentRecovery = it
                                aournalPrefs.edit().putBoolean("pref_intelligent_emergency_recovery", it).apply()
                                dev.ilamparithi.aournalpp.data.AppPreferences.notifyChanged(context, "pref_intelligent_emergency_recovery")
                            }
                        )
                    }
                )

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                // Setting 2: Fullscreen Canvas
                ListItem(
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Default.Fullscreen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    headlineContent = {
                        Text(
                            text = androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.pref_fullscreen_title),
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    supportingContent = {
                        Text(androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.pref_fullscreen_desc))
                    },
                    trailingContent = {
                        Switch(
                            checked = fullscreenCanvas,
                            onCheckedChange = {
                                fullscreenCanvas = it
                                x11Prefs.edit().putBoolean(X11Preferences.KEY_FULLSCREEN, it).apply()
                                X11Preferences.notifyChanged(context, X11Preferences.KEY_FULLSCREEN)
                            }
                        )
                    }
                )

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                // Setting 3: Screen Idle Timeout
                ListItem(
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Default.Timer,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    headlineContent = {
                        Text(
                            text = androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.pref_idle_timeout_title),
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    supportingContent = {
                        Text(androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.pref_idle_timeout_desc))
                    },
                    trailingContent = {
                        Box {
                            val defaultTimeoutLabel = androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.timeout_system)
                            OutlinedButton(
                                onClick = { showTimeoutMenu = true },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    text = timeoutOptions.firstOrNull { it.first == idleTimeout }?.second
                                        ?: defaultTimeoutLabel,
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Icon(
                                    imageVector = Icons.Default.ArrowDropDown,
                                    contentDescription = null
                                )
                            }

                            dev.ilamparithi.aournalpp.ui.common.AppDropdownMenu(
                                expanded = showTimeoutMenu,
                                onDismissRequest = { showTimeoutMenu = false }
                            ) {
                                timeoutOptions.forEach { (key, label) ->
                                    dev.ilamparithi.aournalpp.ui.common.AppDropdownMenuItem(
                                        text = { Text(label) },
                                        selected = idleTimeout == key,
                                        onClick = {
                                            idleTimeout = key
                                            x11Prefs.edit().putString(X11Preferences.KEY_SCREEN_IDLE_TIMEOUT, key).apply()
                                            X11Preferences.notifyChanged(context, X11Preferences.KEY_SCREEN_IDLE_TIMEOUT)
                                            showTimeoutMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                )

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                // Setting 4: Reduce Animations
                ListItem(
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    headlineContent = {
                        Text(
                            text = androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.pref_reduce_anim_title),
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    supportingContent = {
                        Text(androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.pref_reduce_anim_desc))
                    },
                    trailingContent = {
                        Switch(
                            checked = reduceAnimations,
                            onCheckedChange = {
                                reduceAnimations = it
                                aournalPrefs.edit().putBoolean(LinuxEnvironment.PREF_KEY_REDUCE_ANIMATIONS, it).apply()
                                dev.ilamparithi.aournalpp.data.AppPreferences.notifyChanged(context, LinuxEnvironment.PREF_KEY_REDUCE_ANIMATIONS)
                            }
                        )
                    }
                )

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                // Setting 5: Audio Recording Opt-In
                ListItem(
                    leadingContent = {
                        Icon(
                            imageVector = if (isMicPermissionGranted) Icons.Default.Mic else Icons.Default.MicOff,
                            contentDescription = null,
                            tint = if (audioOptIn && !isMicPermissionGranted) {
                                MaterialTheme.colorScheme.tertiary
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        )
                    },
                    headlineContent = {
                        Text(
                            text = androidx.compose.ui.res.stringResource(R.string.onboarding_audio_title),
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    supportingContent = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = when {
                                    isMicPermissionGranted -> androidx.compose.ui.res.stringResource(R.string.onboarding_audio_granted_desc)
                                    audioOptIn -> androidx.compose.ui.res.stringResource(R.string.onboarding_audio_permission_needed)
                                    else -> androidx.compose.ui.res.stringResource(R.string.onboarding_audio_desc)
                                }
                            )
                            if (audioOptIn && !isMicPermissionGranted) {
                                FilledTonalButton(
                                    onClick = onRequestMicPermission,
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Mic,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = androidx.compose.ui.res.stringResource(R.string.action_grant_mic_permission),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    },
                    trailingContent = {
                        Switch(
                            checked = audioOptIn,
                            onCheckedChange = { enabled ->
                                audioOptIn = enabled
                                runtimePrefs.setAudioOptIn(enabled)
                                dev.ilamparithi.aournalpp.runtime.LinuxEnvironment(context)
                                    .applyAudioSettingsToXournalXml(audioEnabled = enabled)
                                if (enabled && !isMicPermissionGranted) {
                                    onRequestMicPermission()
                                }
                            }
                        )
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.onboarding_more_settings_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            onClick = onContinue,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary
            )
        ) {
            Text(
                text = androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.action_continue),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

