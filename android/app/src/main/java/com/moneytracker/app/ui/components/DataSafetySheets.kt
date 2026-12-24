package com.moneytracker.app.ui.components

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.moneytracker.app.data.model.BackupRestoreResult
import com.moneytracker.app.data.model.BackupValidationResult
import com.moneytracker.app.data.model.Category
import com.moneytracker.app.data.model.ParsedStatementRow
import com.moneytracker.app.data.model.PaymentMethod
import com.moneytracker.app.data.model.StatementCsvParseResult
import com.moneytracker.app.data.remote.SupabaseClient
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.ui.theme.MonoStyle
import com.moneytracker.app.ui.theme.ObsidianColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private const val MAX_RECEIPT_LABEL = "5 MB"

@Composable
fun ReceiptAttachmentSection(
    receiptPath: String?,
    onUploadReceipt: ((bytes: ByteArray, mimeType: String, onResult: (String?, String?) -> Unit) -> Unit)?,
    onDownloadReceipt: ((path: String, onResult: (ByteArray?, String?) -> Unit) -> Unit)?,
    onDeleteReceipt: ((path: String, onDone: ((Boolean) -> Unit)?) -> Unit)?,
    onPathChanged: (newPath: String?, cleared: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var localBytes by remember(receiptPath) { mutableStateOf<ByteArray?>(null) }
    var previewBitmap by remember(receiptPath) { mutableStateOf<ImageBitmap?>(null) }
    var isUploading by remember { mutableStateOf(false) }
    var isLoadingPreview by remember(receiptPath) { mutableStateOf(false) }
    var receiptError by remember { mutableStateOf<String?>(null) }
    var showFullPreview by remember { mutableStateOf(false) }

    // Download existing receipt bytes if we have a path and haven't decoded a bitmap yet
    LaunchedEffect(receiptPath) {
        if (receiptPath.isNullOrBlank()) {
            previewBitmap = null
            localBytes = null
            isLoadingPreview = false
            return@LaunchedEffect
        }
        if (localBytes != null) {
            val cached = localBytes
            val decoded = withContext(Dispatchers.IO) {
                cached?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
            }
            previewBitmap = decoded
            return@LaunchedEffect
        }
        val downloader = onDownloadReceipt ?: return@LaunchedEffect
        isLoadingPreview = true
        receiptError = null
        downloader(receiptPath) { bytes, err ->
            if (bytes != null && bytes.isNotEmpty()) {
                scope.launch {
                    val decoded = withContext(Dispatchers.IO) {
                        runCatching {
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                        }.getOrNull()
                    }
                    localBytes = bytes
                    previewBitmap = decoded
                    isLoadingPreview = false
                    if (decoded == null) {
                        receiptError = "Could not decode receipt image."
                    }
                }
            } else {
                isLoadingPreview = false
                if (!err.isNullOrBlank()) {
                    receiptError = err
                }
            }
        }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null || onUploadReceipt == null) return@rememberLauncherForActivityResult
        receiptError = null
        isUploading = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val rawMime = context.contentResolver.getType(uri)?.trim()?.lowercase(Locale.US)
                    val mime = when {
                        rawMime == null || rawMime.isBlank() -> "image/jpeg"
                        rawMime == "image/jpg" -> "image/jpeg"
                        else -> rawMime
                    }
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("Could not read selected image.")
                    mime to bytes
                }
            }
            result.onFailure { err ->
                isUploading = false
                receiptError = err.message ?: "Failed to read image."
            }.onSuccess { (mime, bytes) ->
                when {
                    bytes.isEmpty() -> {
                        isUploading = false
                        receiptError = "Selected image file is empty."
                    }
                    bytes.size > SupabaseClient.MAX_RECEIPT_BYTES -> {
                        isUploading = false
                        receiptError = "Image exceeds $MAX_RECEIPT_LABEL limit."
                    }
                    mime !in SupabaseClient.ALLOWED_RECEIPT_MIME -> {
                        isUploading = false
                        receiptError = "Unsupported image type ($mime). Use JPEG, PNG, WebP, or HEIC."
                    }
                    else -> {
                        onUploadReceipt(bytes, mime) { uploadedPath, uploadErr ->
                            isUploading = false
                            if (!uploadedPath.isNullOrBlank()) {
                                localBytes = bytes
                                receiptError = null
                                onPathChanged(uploadedPath, false)
                                scope.launch {
                                    val decoded = withContext(Dispatchers.IO) {
                                        runCatching {
                                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                                        }.getOrNull()
                                    }
                                    previewBitmap = decoded
                                }
                            } else {
                                receiptError = uploadErr ?: "Failed to upload receipt."
                            }
                        }
                    }
                }
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ObsidianColors.JadeMuted,
        border = BorderStroke(
            1.dp,
            if (!receiptPath.isNullOrBlank()) {
                ObsidianColors.EmeraldPrimary.copy(alpha = 0.4f)
            } else {
                ObsidianColors.Hairline
            }
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Image,
                        contentDescription = null,
                        tint = if (!receiptPath.isNullOrBlank()) {
                            ObsidianColors.EmeraldBright
                        } else {
                            ObsidianColors.TextSecondary
                        },
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = "Receipt Photo",
                            style = MaterialTheme.typography.titleSmall,
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1
                        )
                        Text(
                            text = if (!receiptPath.isNullOrBlank()) {
                                "Attached · Tap preview to zoom"
                            } else {
                                "Optional · Max $MAX_RECEIPT_LABEL"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = ObsidianColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (isUploading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = ObsidianColors.EmeraldPrimary
                    )
                } else if (receiptPath.isNullOrBlank() && onUploadReceipt != null) {
                    OutlinedButton(
                        onClick = { imagePickerLauncher.launch("image/*") },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.12f),
                            contentColor = ObsidianColors.EmeraldBright
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AddPhotoAlternate,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Attach", maxLines = 1)
                    }
                } else if (!receiptPath.isNullOrBlank()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (onUploadReceipt != null) {
                            TextButton(
                                onClick = { imagePickerLauncher.launch("image/*") },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text("Replace", color = ObsidianColors.EmeraldBright)
                            }
                        }
                        IconButton(
                            onClick = {
                                val pathToRemove = receiptPath
                                onDeleteReceipt?.invoke(pathToRemove, null)
                                localBytes = null
                                previewBitmap = null
                                receiptError = null
                                onPathChanged(null, true)
                            },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Remove receipt",
                                tint = ObsidianColors.Danger,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            if (!receiptPath.isNullOrBlank()) {
                when {
                    isLoadingPreview -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = ObsidianColors.EmeraldPrimary
                            )
                            Text(
                                text = "Loading receipt preview...",
                                style = MaterialTheme.typography.labelSmall,
                                color = ObsidianColors.TextSecondary
                            )
                        }
                    }
                    previewBitmap != null -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(132.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(ObsidianColors.ObsidianCanvas)
                                .clickable { showFullPreview = true }
                        ) {
                            Image(
                                bitmap = previewBitmap!!,
                                contentDescription = "Receipt preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = ObsidianColors.ObsidianCanvas.copy(alpha = 0.78f),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(8.dp)
                            ) {
                                Text(
                                    text = "Tap to view",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ObsidianColors.TextPrimary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (!receiptError.isNullOrBlank()) {
                Text(
                    text = receiptError.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = ObsidianColors.Danger
                )
            }
        }
    }

    if (showFullPreview && previewBitmap != null) {
        Dialog(
            onDismissRequest = { showFullPreview = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.94f))
                    .clickable { showFullPreview = false }
            ) {
                Image(
                    bitmap = previewBitmap!!,
                    contentDescription = "Receipt full preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                )
                IconButton(
                    onClick = { showFullPreview = false },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                        .size(48.dp)
                        .background(
                            color = ObsidianColors.JadeElevated.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(999.dp)
                        )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close preview",
                        tint = ObsidianColors.TextPrimary
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BackupRestoreSheet(
    restoreInProgress: Boolean,
    restoreResult: BackupRestoreResult?,
    onExecuteRestore: (rawJson: String, mode: String, onResult: (BackupRestoreResult) -> Unit) -> Unit,
    onClearRestoreResult: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var rawJson by remember { mutableStateOf<String?>(null) }
    var fileLabel by remember { mutableStateOf<String?>(null) }
    var validation by remember { mutableStateOf<BackupValidationResult?>(null) }
    var restoreMode by remember { mutableStateOf("merge") } // "merge" | "replace"
    var confirmText by remember { mutableStateOf("") }
    var readError by remember { mutableStateOf<String?>(null) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        readError = null
        onClearRestoreResult()
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                        it.readText()
                    } ?: throw IllegalStateException("Could not read selected file.")
                }
            }
            loaded.onFailure { err ->
                rawJson = null
                validation = null
                fileLabel = null
                readError = err.message ?: "Failed to read backup file."
            }.onSuccess { text ->
                rawJson = text
                fileLabel = uri.lastPathSegment?.substringAfterLast('/') ?: "backup.json"
                validation = FinanceMath.validateBackupJson(text)
                confirmText = ""
            }
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = ObsidianColors.Danger,
        unfocusedBorderColor = ObsidianColors.Hairline,
        focusedTextColor = ObsidianColors.TextPrimary,
        unfocusedTextColor = ObsidianColors.TextPrimary,
        focusedLabelColor = ObsidianColors.Danger,
        unfocusedLabelColor = ObsidianColors.TextSecondary,
        cursorColor = ObsidianColors.Danger
    )

    ModalBottomSheet(
        onDismissRequest = {
            if (!restoreInProgress) {
                onClearRestoreResult()
                onDismiss()
            }
        },
        sheetState = sheetState,
        containerColor = ObsidianColors.JadeElevated,
        contentColor = ObsidianColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Backup,
                        contentDescription = null,
                        tint = ObsidianColors.SkyBlue,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Restore Backup",
                        style = MaterialTheme.typography.titleLarge,
                        color = ObsidianColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = {
                        if (!restoreInProgress) {
                            onClearRestoreResult()
                            onDismiss()
                        }
                    },
                    enabled = !restoreInProgress,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = ObsidianColors.TextSecondary
                    )
                }
            }

            OutlinedButton(
                onClick = { filePicker.launch("*/*") },
                enabled = !restoreInProgress,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, ObsidianColors.SkyBlue.copy(alpha = 0.55f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = ObsidianColors.SkyBlue.copy(alpha = 0.1f),
                    contentColor = ObsidianColors.SkyBlue
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.FileUpload,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (fileLabel != null) "Change File ($fileLabel)" else "Choose JSON Backup File",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!readError.isNullOrBlank()) {
                Text(
                    text = readError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianColors.Danger
                )
            }

            validation?.let { v ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (v.isValid) {
                        ObsidianColors.EmeraldPrimary.copy(alpha = 0.1f)
                    } else {
                        ObsidianColors.Danger.copy(alpha = 0.1f)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (v.isValid) {
                            ObsidianColors.EmeraldPrimary.copy(alpha = 0.4f)
                        } else {
                            ObsidianColors.Danger.copy(alpha = 0.4f)
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (v.isValid) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = if (v.isValid) ObsidianColors.EmeraldBright else ObsidianColors.Danger,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (v.isValid) "Valid Backup" else "Invalid Backup",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (v.isValid) ObsidianColors.EmeraldBright else ObsidianColors.Danger
                            )
                        }
                        val meta = buildList {
                            v.schemaVersion?.takeIf { it.isNotBlank() }?.let { add("Schema $it") }
                            v.appVersion?.takeIf { it.isNotBlank() }?.let { add("v$it") }
                            v.exportedAt?.takeIf { it.isNotBlank() }?.let { add(it.take(10)) }
                        }
                        if (meta.isNotEmpty()) {
                            Text(
                                text = meta.joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                color = ObsidianColors.TextSecondary
                            )
                        }
                        if (v.counts.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                v.counts.forEach { (key, count) ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = ObsidianColors.JadeSurface,
                                        border = BorderStroke(1.dp, ObsidianColors.Hairline)
                                    ) {
                                        Text(
                                            text = "$key: $count",
                                            style = MonoStyle.copy(fontSize = 11.sp),
                                            color = ObsidianColors.TextPrimary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                        v.errors.forEach { err ->
                            Text(
                                text = "Error: $err",
                                style = MaterialTheme.typography.bodySmall,
                                color = ObsidianColors.Danger
                            )
                        }
                        v.warnings.forEach { warn ->
                            Text(
                                text = "Warning: $warn",
                                style = MaterialTheme.typography.bodySmall,
                                color = ObsidianColors.Warning
                            )
                        }
                    }
                }
            }

            if (validation?.isValid == true) {
                Text(
                    text = "Restore Mode",
                    style = MaterialTheme.typography.labelLarge,
                    color = ObsidianColors.TextSecondary
                )
                ObsidianSegmentedPill(
                    options = listOf(
                        "merge" to "Merge (Safe)",
                        "replace" to "Replace All"
                    ),
                    selected = restoreMode,
                    onSelect = {
                        restoreMode = it
                        confirmText = ""
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (restoreMode == "replace") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianColors.Danger.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, ObsidianColors.Danger.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = ObsidianColors.Danger,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Replaces all existing cloud records with this backup.",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = ObsidianColors.Danger
                                )
                            }
                            OutlinedTextField(
                                value = confirmText,
                                onValueChange = { confirmText = it },
                                label = { Text("Type RESTORE to confirm") },
                                singleLine = true,
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                } else {
                    Text(
                        text = "Inserts missing records and skips existing IDs without deleting current data.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.TextSecondary
                    )
                }
            }

            if (restoreInProgress) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = if (restoreMode == "replace") ObsidianColors.Danger else ObsidianColors.EmeraldPrimary,
                    trackColor = ObsidianColors.JadeSurface
                )
            }

            restoreResult?.let { res ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (res.ok) {
                        ObsidianColors.EmeraldPrimary.copy(alpha = 0.12f)
                    } else {
                        ObsidianColors.Danger.copy(alpha = 0.12f)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (res.ok) ObsidianColors.EmeraldPrimary.copy(alpha = 0.45f)
                        else ObsidianColors.Danger.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (res.ok) "Restore Complete" else "Restore Failed",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (res.ok) ObsidianColors.EmeraldBright else ObsidianColors.Danger
                        )
                        val totalInserted = res.insertedCounts.values.sum()
                        val totalSkipped = res.skippedCounts.values.sum()
                        Text(
                            text = "Inserted: $totalInserted · Skipped: $totalSkipped",
                            style = MonoStyle.copy(fontSize = 12.sp),
                            color = ObsidianColors.TextPrimary
                        )
                        res.errors.forEach { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = ObsidianColors.Danger
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onClearRestoreResult()
                        onDismiss()
                    },
                    enabled = !restoreInProgress,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ObsidianColors.Hairline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ObsidianColors.TextSecondary),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Close", maxLines = 1)
                }

                val canExecute = !restoreInProgress &&
                    rawJson != null &&
                    validation?.isValid == true &&
                    (restoreMode != "replace" || confirmText.trim() == "RESTORE")

                if (restoreMode == "replace") {
                    Button(
                        onClick = {
                            val json = rawJson ?: return@Button
                            onExecuteRestore(json, restoreMode) {}
                        },
                        enabled = canExecute,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ObsidianColors.Danger,
                            contentColor = Color.White,
                            disabledContainerColor = ObsidianColors.Danger.copy(alpha = 0.25f),
                            disabledContentColor = Color.White.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier
                            .weight(1.4f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text(
                            text = if (restoreInProgress) "Restoring..." else "Replace All Data",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                } else {
                    EmeraldPrimaryButton(
                        text = if (restoreInProgress) "Restoring..." else "Merge Backup",
                        enabled = canExecute,
                        onClick = {
                            val json = rawJson ?: return@EmeraldPrimaryButton
                            onExecuteRestore(json, restoreMode) {}
                        },
                        modifier = Modifier.weight(1.4f)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CsvImportSheet(
    categories: List<Category>,
    paymentMethods: List<PaymentMethod>,
    importInProgress: Boolean,
    onParseAndDetect: (rawCsv: String, onResult: (StatementCsvParseResult, List<ParsedStatementRow>) -> Unit) -> Unit,
    onImportRows: (
        rows: List<ParsedStatementRow>,
        defaultCategoryId: String?,
        defaultPaymentMethodId: String?,
        onResult: (Int, String?) -> Unit
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var rawCsv by remember { mutableStateOf("") }
    var fileLabel by remember { mutableStateOf<String?>(null) }
    var parseErrors by remember { mutableStateOf<List<String>>(emptyList()) }
    var previewRows by remember { mutableStateOf<List<ParsedStatementRow>>(emptyList()) }
    var selectedIndices by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var defaultCategoryId by remember(categories) { mutableStateOf(categories.firstOrNull()?.id) }
    var defaultPaymentMethodId by remember(paymentMethods) { mutableStateOf(paymentMethods.firstOrNull()?.id) }
    var importMessage by remember { mutableStateOf<String?>(null) }
    var importError by remember { mutableStateOf<String?>(null) }
    var isParsing by remember { mutableStateOf(false) }

    fun triggerParse(text: String) {
        if (text.isBlank()) {
            parseErrors = listOf("Paste CSV text or pick a CSV file first.")
            previewRows = emptyList()
            selectedIndices = emptySet()
            return
        }
        isParsing = true
        importMessage = null
        importError = null
        onParseAndDetect(text) { result, detected ->
            isParsing = false
            parseErrors = result.errors
            previewRows = detected
            selectedIndices = detected
                .filter { it.error == null && !it.isDuplicate }
                .map { it.rowIndex }
                .toSet()
        }
    }

    val csvPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                        it.readText()
                    } ?: throw IllegalStateException("Could not read CSV file.")
                }
            }
            loaded.onFailure { err ->
                parseErrors = listOf(err.message ?: "Failed to read CSV file.")
            }.onSuccess { text ->
                rawCsv = text
                fileLabel = uri.lastPathSegment?.substringAfterLast('/') ?: "statement.csv"
                triggerParse(text)
            }
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = ObsidianColors.EmeraldPrimary,
        unfocusedBorderColor = ObsidianColors.Hairline,
        focusedTextColor = ObsidianColors.TextPrimary,
        unfocusedTextColor = ObsidianColors.TextPrimary,
        focusedLabelColor = ObsidianColors.EmeraldPrimary,
        unfocusedLabelColor = ObsidianColors.TextSecondary,
        cursorColor = ObsidianColors.EmeraldPrimary
    )

    val duplicateCount = remember(previewRows) { previewRows.count { it.isDuplicate } }
    val errorRowCount = remember(previewRows) { previewRows.count { it.error != null } }
    val validRows = remember(previewRows) { previewRows.filter { it.error == null } }
    val selectedRows = remember(previewRows, selectedIndices) {
        previewRows.filter { it.error == null && selectedIndices.contains(it.rowIndex) }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!importInProgress) onDismiss() },
        sheetState = sheetState,
        containerColor = ObsidianColors.JadeElevated,
        contentColor = ObsidianColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TableChart,
                        contentDescription = null,
                        tint = ObsidianColors.EmeraldPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Import Statement CSV",
                        style = MaterialTheme.typography.titleLarge,
                        color = ObsidianColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = { if (!importInProgress) onDismiss() },
                    enabled = !importInProgress,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = ObsidianColors.TextSecondary
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { csvPicker.launch("*/*") },
                    enabled = !importInProgress,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.1f),
                        contentColor = ObsidianColors.EmeraldBright
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FileUpload,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = fileLabel ?: "Pick CSV File",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = { triggerParse(rawCsv) },
                    enabled = !importInProgress && !isParsing && rawCsv.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ObsidianColors.HairlineHover),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ObsidianColors.TextPrimary),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(if (isParsing) "Parsing..." else "Parse CSV", maxLines = 1)
                }
            }

            OutlinedTextField(
                value = rawCsv,
                onValueChange = { rawCsv = it },
                label = { Text("Or paste CSV rows") },
                placeholder = { Text("date,description,amount\n2026-12-20,Coffee,180") },
                minLines = 3,
                maxLines = 5,
                textStyle = MonoStyle.copy(fontSize = 12.sp, color = ObsidianColors.TextPrimary),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            if (categories.isNotEmpty()) {
                Text(
                    text = "Default Category",
                    style = MaterialTheme.typography.labelMedium,
                    color = ObsidianColors.TextSecondary
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(categories, key = { "csv-cat-${it.id}" }) { cat ->
                        val selected = defaultCategoryId == cat.id
                        FilterChip(
                            selected = selected,
                            onClick = { defaultCategoryId = cat.id },
                            label = { Text(cat.name, maxLines = 1) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ObsidianColors.JadeSurface,
                                labelColor = ObsidianColors.TextSecondary,
                                selectedContainerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.2f),
                                selectedLabelColor = ObsidianColors.EmeraldBright
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = ObsidianColors.Hairline,
                                selectedBorderColor = ObsidianColors.EmeraldPrimary
                            )
                        )
                    }
                }
            }

            if (paymentMethods.isNotEmpty()) {
                Text(
                    text = "Default Payment Method",
                    style = MaterialTheme.typography.labelMedium,
                    color = ObsidianColors.TextSecondary
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(paymentMethods, key = { "csv-pm-${it.id}" }) { pm ->
                        val selected = defaultPaymentMethodId == pm.id
                        FilterChip(
                            selected = selected,
                            onClick = { defaultPaymentMethodId = pm.id },
                            label = { Text(pm.label, maxLines = 1) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ObsidianColors.JadeSurface,
                                labelColor = ObsidianColors.TextSecondary,
                                selectedContainerColor = ObsidianColors.ElectricViolet.copy(alpha = 0.2f),
                                selectedLabelColor = ObsidianColors.TextPrimary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = ObsidianColors.Hairline,
                                selectedBorderColor = ObsidianColors.ElectricViolet
                            )
                        )
                    }
                }
            }

            if (parseErrors.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ObsidianColors.Danger.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, ObsidianColors.Danger.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        parseErrors.forEach { err ->
                            Text(err, style = MaterialTheme.typography.bodySmall, color = ObsidianColors.Danger)
                        }
                    }
                }
            }

            if (previewRows.isNotEmpty()) {
                HorizontalDivider(color = ObsidianColors.Hairline)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${previewRows.size} row(s) · ${selectedRows.size} selected · $duplicateCount dup · $errorRowCount err",
                        style = MaterialTheme.typography.labelSmall,
                        color = ObsidianColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            selectedIndices = if (selectedIndices.size == validRows.size) {
                                emptySet()
                            } else {
                                validRows.map { it.rowIndex }.toSet()
                            }
                        }
                    ) {
                        Text(
                            text = if (selectedIndices.size == validRows.size) "None" else "All Valid",
                            color = ObsidianColors.EmeraldBright
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianColors.ObsidianCanvas),
                    contentPadding = PaddingValues(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(previewRows, key = { it.rowIndex }) { row ->
                        val isChecked = selectedIndices.contains(row.rowIndex)
                        val isIncome = row.type.equals("income", ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = when {
                                row.error != null -> ObsidianColors.Danger.copy(alpha = 0.08f)
                                row.isDuplicate -> ObsidianColors.Warning.copy(alpha = 0.08f)
                                else -> ObsidianColors.JadeSurface
                            },
                            border = BorderStroke(1.dp, ObsidianColors.Hairline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = row.error == null) {
                                    selectedIndices = if (isChecked) {
                                        selectedIndices - row.rowIndex
                                    } else {
                                        selectedIndices + row.rowIndex
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked && row.error == null,
                                    enabled = row.error == null,
                                    onCheckedChange = { checked ->
                                        selectedIndices = if (checked) {
                                            selectedIndices + row.rowIndex
                                        } else {
                                            selectedIndices - row.rowIndex
                                        }
                                    },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = ObsidianColors.EmeraldPrimary,
                                        checkmarkColor = ObsidianColors.TextOnAccent,
                                        uncheckedColor = ObsidianColors.TextSecondary
                                    )
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = row.description.ifBlank { "(No description)" },
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                        color = ObsidianColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = row.date.ifBlank { "No date" },
                                            style = MonoStyle.copy(fontSize = 10.sp),
                                            color = ObsidianColors.TextMuted
                                        )
                                        if (isIncome) {
                                            Text(
                                                text = "INCOME",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ObsidianColors.EmeraldBright
                                            )
                                        }
                                        if (row.isDuplicate) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = ObsidianColors.Warning.copy(alpha = 0.2f)
                                            ) {
                                                Text(
                                                    text = "Duplicate",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = ObsidianColors.Warning,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    if (!row.error.isNullOrBlank()) {
                                        Text(
                                            text = row.error,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ObsidianColors.Danger,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = FinanceMath.formatPhpCurrency(row.amount),
                                    style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                                    color = if (isIncome) ObsidianColors.EmeraldBright else ObsidianColors.TextPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            if (importInProgress) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = ObsidianColors.EmeraldPrimary,
                    trackColor = ObsidianColors.JadeSurface
                )
            }

            if (!importMessage.isNullOrBlank()) {
                Text(
                    text = importMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = ObsidianColors.EmeraldBright
                )
            }
            if (!importError.isNullOrBlank()) {
                Text(
                    text = importError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianColors.Danger
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !importInProgress,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ObsidianColors.Hairline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ObsidianColors.TextSecondary),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Close", maxLines = 1)
                }

                EmeraldPrimaryButton(
                    text = if (importInProgress) "Importing..." else "Import ${selectedRows.size}",
                    enabled = !importInProgress && selectedRows.isNotEmpty(),
                    onClick = {
                        importMessage = null
                        importError = null
                        onImportRows(selectedRows, defaultCategoryId, defaultPaymentMethodId) { count, err ->
                            if (err != null) {
                                importError = err
                            } else {
                                importMessage = "Imported $count row(s) successfully."
                                selectedIndices = emptySet()
                            }
                        }
                    },
                    modifier = Modifier.weight(1.4f)
                )
            }
        }
    }
}
