package com.example.kasir.cloud

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full-width bottom sheet displaying a scannable EMVCo dynamic QRIS locked to [amountRupiah].
 * Includes an inline editor so the owner can replace the sample QRIS with their live store QRIS anytime.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DynamicQrisPaymentSheet(
    amountRupiah: Long,
    orderLabel: String,
    hasActivePrinter: Boolean,
    defaultPrintAfter: Boolean,
    qrisConfigStore: QrisConfigStore,
    onFeedbackToast: (String) -> Unit,
    onConfirmPaid: (printReceipt: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var staticPayload by remember { mutableStateOf(qrisConfigStore.getStaticPayload()) }
    var isDemo by remember { mutableStateOf(qrisConfigStore.isUsingDemoPayload()) }
    var showEditor by remember { mutableStateOf(false) }
    var draftPayload by remember { mutableStateOf(if (isDemo) "" else staticPayload) }
    var payloadError by remember { mutableStateOf<String?>(null) }
    var isDecodingPhoto by remember { mutableStateOf(false) }

    val qrisPhotoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isDecodingPhoto = true
        payloadError = null
        scope.launch {
            val decoded = withContext(Dispatchers.IO) {
                QrisDynamicHelper.decodeQrFromUri(context, uri)
            }
            isDecodingPhoto = false
            when {
                decoded == null -> {
                    payloadError = context.getString(R.string.qris_dialog_pick_photo_not_found)
                }
                !QrisDynamicHelper.isValidStaticQris(decoded) -> {
                    draftPayload = decoded
                    payloadError = context.getString(R.string.qris_dialog_pick_photo_invalid_qris)
                }
                qrisConfigStore.saveStaticPayload(decoded) -> {
                    staticPayload = qrisConfigStore.getStaticPayload()
                    draftPayload = staticPayload
                    isDemo = false
                    payloadError = null
                    showEditor = false
                    val decodedMerchant = QrisDynamicHelper.extractMerchantName(staticPayload)
                    onFeedbackToast(
                        context.getString(R.string.qris_dialog_pick_photo_success, decodedMerchant)
                    )
                }
                else -> {
                    payloadError = context.getString(R.string.qris_dialog_invalid_payload)
                }
            }
        }
    }

    val merchantName = remember(staticPayload) { QrisDynamicHelper.extractMerchantName(staticPayload) }
    val dynamicPayload = remember(staticPayload, amountRupiah) {
        QrisDynamicHelper.toDynamicPayload(staticPayload, amountRupiah)
    }
    val qrBitmap = remember(dynamicPayload) {
        dynamicPayload?.let { QrisDynamicHelper.renderQrBitmap(it, 680) }
    }
    val formattedAmount = remember(amountRupiah) { CloudPosViewModel.formatRupiah(amountRupiah) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QrCode2,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.qris_dialog_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (orderLabel.isNotBlank()) {
                            "$orderLabel · ${stringResource(R.string.qris_dialog_merchant_label, merchantName)}"
                        } else {
                            stringResource(R.string.qris_dialog_merchant_label, merchantName)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Total bill callout
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = stringResource(R.string.qris_dialog_total_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = formattedAmount,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Demo vs Live status pill
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isDemo) {
                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f)
                } else {
                    MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (isDemo) Icons.Rounded.Info else Icons.Rounded.Verified,
                        contentDescription = null,
                        tint = if (isDemo) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        },
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(
                            if (isDemo) R.string.qris_dialog_demo_badge else R.string.qris_dialog_live_badge
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isDemo) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        }
                    )
                }
            }

            // Crisp white-padded scannable QR card
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color.White,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth(0.78f)
                    .aspectRatio(1f)
            ) {
                Box(
                    modifier = Modifier.padding(14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = stringResource(R.string.qris_cd_code, formattedAmount),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .testTag("qris_dynamic_image")
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.qris_dialog_error_render),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // Toggle inline QRIS configuration
            TextButton(
                onClick = {
                    showEditor = !showEditor
                    payloadError = null
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("qris_edit_toggle_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    stringResource(
                        if (showEditor) R.string.qris_dialog_edit_hide else R.string.qris_dialog_edit_toggle
                    )
                )
            }

            AnimatedVisibility(visible = showEditor) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                qrisPhotoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            enabled = !isDecodingPhoto,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("qris_pick_photo_btn")
                        ) {
                            if (isDecodingPhoto) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.qris_dialog_pick_photo_loading))
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.PhotoLibrary,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.qris_dialog_pick_photo))
                            }
                        }
                        Text(
                            text = stringResource(R.string.qris_dialog_pick_photo_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = draftPayload,
                            onValueChange = {
                                draftPayload = it
                                payloadError = null
                            },
                            label = { Text(stringResource(R.string.qris_dialog_payload_label)) },
                            placeholder = { Text(stringResource(R.string.qris_dialog_payload_hint)) },
                            minLines = 2,
                            maxLines = 4,
                            isError = payloadError != null,
                            supportingText = payloadError?.let { err -> { Text(err) } },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("qris_payload_input")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    qrisConfigStore.resetToDemo()
                                    staticPayload = qrisConfigStore.getStaticPayload()
                                    isDemo = true
                                    draftPayload = ""
                                    payloadError = null
                                    showEditor = false
                                    onFeedbackToast(context.getString(R.string.qris_dialog_reset_toast))
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text(stringResource(R.string.qris_dialog_reset_demo), maxLines = 1)
                            }
                            Button(
                                onClick = {
                                    val savedOk = qrisConfigStore.saveStaticPayload(draftPayload)
                                    if (savedOk) {
                                        staticPayload = qrisConfigStore.getStaticPayload()
                                        isDemo = false
                                        payloadError = null
                                        showEditor = false
                                        onFeedbackToast(context.getString(R.string.qris_dialog_saved_toast))
                                    } else {
                                        payloadError = context.getString(R.string.qris_dialog_invalid_payload)
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("qris_save_payload_btn")
                            ) {
                                Text(stringResource(R.string.qris_dialog_save_payload), maxLines = 1)
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            // Primary action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (hasActivePrinter) {
                    OutlinedButton(
                        onClick = { onConfirmPaid(!defaultPrintAfter) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp)
                    ) {
                        if (!defaultPrintAfter) {
                            Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                        } else {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(
                            text = stringResource(
                                if (!defaultPrintAfter) R.string.qris_dialog_confirm_paid_print
                                else R.string.qris_dialog_confirm_paid
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(0.8f)
                            .heightIn(min = 50.dp)
                    ) {
                        Text(stringResource(R.string.qris_dialog_back), maxLines = 1)
                    }
                }

                Button(
                    onClick = { onConfirmPaid(hasActivePrinter && defaultPrintAfter) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.2f)
                        .heightIn(min = 50.dp)
                        .testTag("qris_confirm_paid_btn")
                ) {
                    Icon(
                        imageVector = if (hasActivePrinter && defaultPrintAfter) {
                            Icons.Rounded.Print
                        } else {
                            Icons.Rounded.CheckCircle
                        },
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (hasActivePrinter && defaultPrintAfter) {
                                R.string.qris_dialog_confirm_paid_print
                            } else {
                                R.string.qris_dialog_confirm_paid
                            }
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (hasActivePrinter) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(stringResource(R.string.qris_dialog_back))
                }
            }
        }
    }
}
