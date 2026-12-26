package dev.ilamparithi.aournalpp.ui.cloud

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Folder
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import dev.ilamparithi.aournalpp.ui.common.AppAlertDialog
import androidx.compose.material3.Button
import dev.ilamparithi.aournalpp.ui.common.AppDropdownMenuItem
import dev.ilamparithi.aournalpp.ui.common.AppExposedDropdownMenu
import dev.ilamparithi.aournalpp.ui.common.AppMenuDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.ilamparithi.aournalpp.R
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import dev.ilamparithi.aournalpp.backup.model.CustomFolderMapping
import dev.ilamparithi.aournalpp.backup.model.ServiceConfig
import dev.ilamparithi.aournalpp.backup.model.StorageProviderType
import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment
import java.io.File
import java.util.UUID

@Composable
fun CustomMappingDialog(
    services: List<ServiceConfig>,
    initialServiceId: String? = null,
    initialMapping: CustomFolderMapping? = null,
    initialLocalPath: String = "",
    onDismissRequest: () -> Unit,
    onSaveMapping: (serviceId: String, CustomFolderMapping) -> Unit
) {
    val context = LocalContext.current
    val env = remember { LinuxEnvironment(context) }
    val notesDir = remember { env.getNotesDirectory() }

    var selectedServiceId by remember {
        mutableStateOf(initialServiceId ?: initialMapping?.serviceId ?: services.firstOrNull()?.id ?: "")
    }
    var isServiceDropdownExpanded by remember { mutableStateOf(false) }

    var name by remember {
        mutableStateOf(initialMapping?.name ?: if (initialLocalPath.isNotBlank()) File(initialLocalPath).name else "")
    }
    var localPath by remember {
        mutableStateOf(initialMapping?.localFolderPath ?: initialLocalPath.ifBlank { notesDir.absolutePath })
    }
    var remotePath by remember {
        mutableStateOf(initialMapping?.remoteFolderPath ?: if (initialLocalPath.isNotBlank()) File(initialLocalPath).name else "")
    }
    var isEnabled by remember { mutableStateOf(initialMapping?.isEnabled ?: true) }

    var showLocalBrowser by remember { mutableStateOf(false) }
    var showRemoteBrowser by remember { mutableStateOf(false) }

    val currentSelectedService = services.firstOrNull { it.id == selectedServiceId }

    AppAlertDialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.fillMaxWidth(0.92f),
        title = {
            Text(
                text = if (initialMapping == null) "Add Custom Folder Mapping" else "Edit Folder Mapping",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // Mapping Name
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(dev.ilamparithi.aournalpp.R.string.label_mapping_name)) },
                    placeholder = { Text(stringResource(dev.ilamparithi.aournalpp.R.string.hint_mapping_name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        autoCorrectEnabled = true,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                // Target Cloud Service Selector
                if (services.size > 1 && initialMapping == null && initialServiceId == null) {
                    ExposedDropdownMenuBox(
                        expanded = isServiceDropdownExpanded,
                        onExpandedChange = { isServiceDropdownExpanded = !isServiceDropdownExpanded }
                    ) {
                        OutlinedTextField(
                            value = currentSelectedService?.name ?: "Select Cloud Service",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Target Cloud Service") },
                            leadingIcon = { Icon(Icons.Default.Cloud, contentDescription = null) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isServiceDropdownExpanded) },
                            shape = AppMenuDefaults.anchorFieldShape,
                            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                        )
                        AppExposedDropdownMenu(
                            expanded = isServiceDropdownExpanded,
                            onDismissRequest = { isServiceDropdownExpanded = false }
                        ) {
                            services.forEach { srv ->
                                AppDropdownMenuItem(
                                    text = { Text("${srv.name} (${srv.providerType.displayName})") },
                                    selected = selectedServiceId == srv.id,
                                    onClick = {
                                        selectedServiceId = srv.id
                                        isServiceDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Local Folder Selector with Browse Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = localPath,
                        onValueChange = {
                            localPath = it
                            if (name.isBlank() && it.isNotBlank()) {
                                name = File(it).name
                            }
                        },
                        label = { Text("Local Folder Path") },
                        placeholder = { Text(notesDir.absolutePath) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Ascii,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Next
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { showLocalBrowser = true },
                        modifier = Modifier.padding(top = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = stringResource(R.string.cd_browse_local_folder),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                // Remote Destination Folder with Browse Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = remotePath,
                        onValueChange = { remotePath = it },
                        label = { Text("Remote Destination Folder") },
                        placeholder = { Text("Notes/Math") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Ascii,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Done
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { showRemoteBrowser = true },
                        enabled = currentSelectedService != null,
                        modifier = Modifier.padding(top = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = stringResource(R.string.cd_browse_remote_folder),
                            tint = if (currentSelectedService != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        )
                    }
                }

                // Google Drive Scope Note
                if (currentSelectedService?.providerType == StorageProviderType.GOOGLE_DRIVE) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(18.dp)
                                    .padding(top = 1.dp)
                            )
                            Text(
                                text = stringResource(R.string.note_google_drive_scope_custom_mapping),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Enable Mapping", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Switch(
                        checked = isEnabled,
                        onCheckedChange = { isEnabled = it }
                    )
                }
            }
        },
        confirmButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
            Button(
                onClick = {
                    if (selectedServiceId.isNotBlank() && localPath.isNotBlank() && remotePath.isNotBlank()) {
                        val computedName = name.trim().ifBlank { File(localPath.trim()).name }
                        val mapping = CustomFolderMapping(
                            id = initialMapping?.id ?: UUID.randomUUID().toString(),
                            serviceId = selectedServiceId,
                            name = computedName,
                            localFolderPath = localPath.trim(),
                            remoteFolderPath = remotePath.trim(),
                            isEnabled = isEnabled
                        )
                        dismissDialog {
                            onSaveMapping(selectedServiceId, mapping)
                            onDismissRequest()
                        }
                    }
                },
                enabled = selectedServiceId.isNotBlank() && localPath.isNotBlank() && remotePath.isNotBlank()
            ) {
                Text("Save Mapping")
            }
        },
        dismissButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current

            TextButton(onClick = { dismissDialog { onDismissRequest() } }) {
                Text("Cancel")
            }
        }
    )

    // Local Folder Browser Dialog
    if (showLocalBrowser) {
        val cleanRemote = remotePath.trim().trimEnd('/', '\\')
        val remoteFolderName = if (cleanRemote.isNotBlank()) {
            File(cleanRemote).name.ifBlank { cleanRemote }
        } else null
        FolderBrowserDialog(
            mode = FolderBrowserMode.LOCAL,
            title = "Browse Local Notes Folder",
            subtitle = remoteFolderName?.let { "Remote folder: $it" },
            initialPath = localPath,
            rootDirectory = notesDir,
            onFolderSelected = { selected ->
                localPath = selected
                if (name.isBlank() && selected.isNotBlank()) {
                    name = File(selected).name
                }
            },
            onDismissRequest = { showLocalBrowser = false }
        )
    }

    // Remote Folder Browser Dialog
    if (showRemoteBrowser && currentSelectedService != null) {
        val cleanLocal = localPath.trim().trimEnd('/', '\\')
        val localFolderName = if (cleanLocal.isNotBlank()) {
            File(cleanLocal).name.ifBlank { notesDir.name.ifBlank { "Notes" } }
        } else {
            notesDir.name.ifBlank { "Notes" }
        }
        FolderBrowserDialog(
            mode = FolderBrowserMode.REMOTE,
            title = "Browse Remote Cloud Folders",
            subtitle = "Local folder: $localFolderName",
            initialPath = remotePath,
            serviceConfig = currentSelectedService,
            onFolderSelected = { selected -> remotePath = selected },
            onDismissRequest = { showRemoteBrowser = false }
        )
    }
}
