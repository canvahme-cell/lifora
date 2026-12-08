package com.lifora.core.recordui

import com.lifora.core.designsystem.component.ActionIcon

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.designsystem.component.GlassButton
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.SectionHeader
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.records.Attachment
import com.lifora.core.ui.ConfirmDialog
import com.lifora.core.ui.EntityRef
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.LocalEntityOpener
import com.lifora.core.ui.kindStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Files, links and history for one item, shown at the bottom of every detail screen.
 * [encrypt] keeps files encrypted on disk (used by the Vault).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun RecordExtras(
    type: String,
    id: String,
    modifier: Modifier = Modifier,
    encrypt: Boolean = false,
    showLinks: Boolean = true,
    onSaveFirst: (() -> Unit)? = null,
    /** Called when a scanned document shows an expiry date (Documents use it for the reminder). */
    onExpiryFound: ((Long) -> Unit)? = null,
    viewModel: RecordExtrasViewModel = hiltViewModel(key = "extras-$type-$id"),
) {
    if (id.isEmpty()) {
        if (onSaveFirst != null) {
            SectionHeader(stringResource(R.string.extras_files))
            GlassButton(stringResource(R.string.extras_save_first), onSaveFirst, modifier = modifier.fillMaxWidth())
        }
        return
    }
    LaunchedEffect(type, id) { viewModel.bind(type, id) }
    val files by viewModel.files.collectAsStateWithLifecycle()
    val linked by viewModel.linked.collectAsStateWithLifecycle()
    val versions by viewModel.versions.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val open = LocalEntityOpener.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<Attachment?>(null) }
    var deleting by remember { mutableStateOf<Attachment?>(null) }
    var drawing by rememberSaveable { mutableStateOf(false) }
    var sketching by remember { mutableStateOf<Attachment?>(null) }
    val scanner = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult.fromActivityResultIntent(res.data)?.let { r ->
            r.pdf?.uri?.let { pdf -> viewModel.importScan(pdf, r.pages?.firstOrNull()?.imageUri, encrypt) }
        }
    }
    val expiry by viewModel.foundExpiry.collectAsStateWithLifecycle()
    LaunchedEffect(expiry) {
        expiry?.let { d -> onExpiryFound?.invoke(d.atTime(9, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()) }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) cameraUri?.let { viewModel.import(it, encrypt) } }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { viewModel.import(it, encrypt) } }
    val document = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { viewModel.import(it, encrypt) } }

    Column(modifier.fillMaxWidth()) {
        SectionHeader(stringResource(R.string.extras_files))
        // Sketches show large, ready to open on the board again; other files as tiles.
        val sketches = files.filter { it.isSketch() }
        sketches.forEach { a ->
            SketchPreview(a, viewModel, onEdit = { sketching = a }, onDelete = { deleting = a })
        }
        val others = files.filterNot { it.isSketch() }
        if (others.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
                items(others, key = { it.id }) { a ->
                    FileTile(a, viewModel, onOpen = {
                        if (a.mime.startsWith("image/")) {
                            viewing = a
                        } else {
                            scope.launch {
                                viewModel.shareable(a.id)?.let { (uri, mime) ->
                                    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    try {
                                        viewModel.beforeExternalApp()
                                        context.startActivity(intent)
                                    } catch (_: ActivityNotFoundException) {
                                    }
                                }
                            }
                        }
                    }, onDelete = { deleting = a })
                }
            }
        }
        // Wraps onto a second line on narrow phones so every action stays visible.
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallAction(Icons.Outlined.Draw, stringResource(R.string.extras_draw)) { drawing = true }
            SmallAction(Icons.Outlined.PhotoCamera, stringResource(R.string.extras_camera)) {
                viewModel.beforeExternalApp()
                val uri = viewModel.cameraUri()
                cameraUri = uri
                runCatching { camera.launch(uri) }
            }
            SmallAction(Icons.Outlined.Image, stringResource(R.string.extras_gallery)) {
                viewModel.beforeExternalApp()
                runCatching { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            }
            SmallAction(Icons.Outlined.AttachFile, stringResource(R.string.extras_file)) {
                viewModel.beforeExternalApp()
                runCatching { document.launch(arrayOf("*/*")) }
            }
            SmallAction(Icons.Outlined.DocumentScanner, stringResource(R.string.extras_scan)) {
                // Google's document scanner: finds the page edges, straightens it, makes a PDF. Runs on the phone.
                val activity = context as? android.app.Activity ?: return@SmallAction
                viewModel.beforeExternalApp()
                val opts = com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.Builder()
                    .setGalleryImportAllowed(true).setPageLimit(10)
                    .setResultFormats(
                        com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.RESULT_FORMAT_JPEG,
                        com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.RESULT_FORMAT_PDF,
                    )
                    .setScannerMode(com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.SCANNER_MODE_FULL).build()
                com.google.mlkit.vision.documentscanner.GmsDocumentScanning.getClient(opts).getStartScanIntent(activity)
                    .addOnSuccessListener { sender -> scanner.launch(androidx.activity.result.IntentSenderRequest.Builder(sender).build()) }
            }
        }
        if (drawing) {
            SketchBoard(onDismiss = { drawing = false }, onSave = { png ->
                drawing = false
                val file = java.io.File(context.cacheDir, "sketch-${System.currentTimeMillis()}.png").apply { writeBytes(png) }
                viewModel.import(Uri.fromFile(file), encrypt)
            })
        }
        message?.let {
            Text(stringResource(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            LaunchedEffect(it) {
                kotlinx.coroutines.delay(4000)
                viewModel.clearMessage()
            }
        }

        if (showLinks) {
            SectionHeader(stringResource(R.string.extras_links))
            linked.forEach { d ->
                val style = kindStyle(d.type, d.kind)
                GlassCard(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    onClick = { open(EntityRef(d.type, d.id, d.kind)) },
                    contentPadding = PaddingValues(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GradientIcon(style.icon, style.colors, size = 36.dp, iconSize = 18.dp, shape = RoundedCornerShape(11.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(d.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val sub = listOfNotNull(stringResource(style.label), d.subtitle, d.amountMinor?.let { f.money(it, d.currency ?: "BDT") }).joinToString(" · ")
                            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        ActionIcon(Icons.Outlined.LinkOff, stringResource(R.string.extras_unlink), { viewModel.unlink(d.type, d.id) })
                    }
                }
            }
            GlassButton(stringResource(R.string.extras_link_add), { picking = true }, modifier = Modifier.fillMaxWidth())
        }

        if (versions.isNotEmpty()) {
            SectionHeader(stringResource(R.string.extras_history))
            GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)) {
                versions.take(10).forEach { v ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(f.dateTime(v.createdAt), style = MaterialTheme.typography.labelMedium)
                            Text((v.title + " · " + v.body).take(70), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        TextButton(onClick = { viewModel.restore(v) }) { Text(stringResource(R.string.extras_restore)) }
                    }
                }
            }
        }
    }

    sketching?.let { a ->
        SketchEditor(a, viewModel, onSave = { png ->
            val file = java.io.File(context.cacheDir, "sketch-${System.currentTimeMillis()}.png").apply { writeBytes(png) }
            viewModel.import(Uri.fromFile(file), encrypt)
            viewModel.deleteFile(a.id)
            sketching = null
        }, onDismiss = { sketching = null })
    }
    if (picking) LinkPicker(viewModel, exclude = id, onDismiss = { picking = false })
    viewing?.let { a ->
        ImageViewer(a, viewModel, onEdit = { png ->
            val file = java.io.File(context.cacheDir, "sketch-${System.currentTimeMillis()}.png").apply { writeBytes(png) }
            viewModel.import(Uri.fromFile(file), encrypt)
            viewModel.deleteFile(a.id)
            viewing = null
        }, onNew = { png ->
            val file = java.io.File(context.cacheDir, "sketch-${System.currentTimeMillis()}.png").apply { writeBytes(png) }
            viewModel.import(Uri.fromFile(file), encrypt)
            viewing = null
        }) { viewing = null }
    }
    deleting?.let { a ->
        ConfirmDialog(stringResource(R.string.extras_delete_file), a.name, stringResource(R.string.extras_delete), { viewModel.deleteFile(a.id) }, { deleting = null })
    }
}

internal fun Attachment.isSketch(): Boolean = mime.startsWith("image/") && (name.startsWith("sketch-") || name.startsWith("doodle-"))

/** A sketch shown full width; tap to open it on the board. */
@Composable
private fun SketchPreview(a: Attachment, vm: RecordExtrasViewModel, onEdit: () -> Unit, onDelete: () -> Unit) {
    val img = rememberThumb(a, vm, max = 900)
    GlassCard(Modifier.fillMaxWidth().padding(bottom = 8.dp), onClick = onEdit, contentPadding = PaddingValues(8.dp)) {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(androidx.compose.ui.graphics.Color.White)) {
            if (img != null) Image(img, a.name, Modifier.fillMaxWidth().heightIn(max = 420.dp), contentScale = ContentScale.Fit)
            else Box(Modifier.fillMaxWidth().height(160.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Draw, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.sk_edit), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
            ActionIcon(Icons.Outlined.Close, stringResource(R.string.extras_delete), onDelete)
        }
    }
}

/** Opens a saved sketch on the board (a plain picture opens as the background of a new sketch). */
@Composable
private fun SketchEditor(a: Attachment, vm: RecordExtrasViewModel, onSave: (ByteArray) -> Unit, onDismiss: () -> Unit) {
    val doc by produceState<SketchDoc?>(null, a.id) {
        value = withContext(Dispatchers.IO) { vm.bytes(a.id)?.let { SketchCodec.extract(it) }?.let { SketchCodec.fromJson(it) } } ?: SketchDoc(0f, 0f)
    }
    val d = doc ?: return
    SketchBoard(d.takeIf { it.w > 0f }, onDismiss = onDismiss, onSave = onSave)
}

@Composable
private fun SmallAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    GlassCard(onClick = onClick, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), shape = RoundedCornerShape(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun rememberThumb(a: Attachment, vm: RecordExtrasViewModel, max: Int = 360): ImageBitmap? {
    val bmp by produceState<ImageBitmap?>(null, a.id) {
        if (!a.mime.startsWith("image/")) return@produceState
        value = withContext(Dispatchers.IO) {
            val bytes = vm.bytes(a.id) ?: return@withContext null
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
            var s = 1
            while (o.outWidth / s > max * 2 || o.outHeight / s > max * 2) s *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = s })?.asImageBitmap()
        }
    }
    return bmp
}

@Composable
private fun FileTile(a: Attachment, vm: RecordExtrasViewModel, onOpen: () -> Unit, onDelete: () -> Unit) {
    val thumb = rememberThumb(a, vm)
    Box(Modifier.size(108.dp).clip(RoundedCornerShape(18.dp)).background(LiforaThemeExtras.colors.glassFill).clickable(onClick = onOpen)) {
        if (thumb != null) {
            Image(thumb, a.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Outlined.Description, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                Text(a.name, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(Modifier.align(Alignment.TopEnd)) {
            com.lifora.core.designsystem.component.WithTooltip(stringResource(R.string.extras_delete)) {
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Box(Modifier.size(22.dp).clip(RoundedCornerShape(11.dp)).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Close, stringResource(R.string.extras_delete), modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ImageViewer(a: Attachment, vm: RecordExtrasViewModel, onEdit: (ByteArray) -> Unit, onNew: (ByteArray) -> Unit, onDismiss: () -> Unit) {
    val img = rememberThumb(a, vm, max = 1400)
    // A sketch made here keeps its drawing inside the picture, so it can be opened on the board again.
    val doc by produceState<SketchDoc?>(null, a.id) {
        if (a.mime != "image/png") return@produceState
        value = withContext(Dispatchers.IO) { vm.bytes(a.id)?.let { SketchCodec.extract(it) }?.let { SketchCodec.fromJson(it) } }
    }
    var editing by remember { mutableStateOf(false) }
    var onPhoto by remember { mutableStateOf<SketchDoc?>(null) }
    val scope = rememberCoroutineScope()
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
            if (img != null) Image(img, a.name, Modifier.fillMaxWidth(), contentScale = ContentScale.Fit)
            // Share this picture (a decrypted copy, for the app the user picks).
            val context = androidx.compose.ui.platform.LocalContext.current
            ActionIcon(
                Icons.Outlined.Share, stringResource(R.string.extras_share_image),
                {
                    scope.launch {
                        vm.shareable(a.id)?.let { (uri, mime) ->
                            val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            vm.beforeExternalApp()
                            runCatching { context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }
                    }
                },
                modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp),
                tint = androidx.compose.ui.graphics.Color.White,
            )
            if (doc != null) {
                GlassButton(stringResource(R.string.sk_edit), { editing = true }, modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp))
            } else if (img != null) {
                // Mark up a photo (a map, a room, a receipt): the drawing is saved as a new sketch, the photo stays.
                GlassButton(stringResource(R.string.sk_on_photo), {
                    scope.launch { onPhoto = withContext(Dispatchers.Default) { vm.bytes(a.id)?.let { SketchCodec.onPhoto(it) } } }
                }, modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp))
            }
        }
    }
    if (editing) doc?.let { d -> SketchBoard(d, onDismiss = { editing = false }, onSave = { png -> editing = false; onEdit(png) }) }
    onPhoto?.let { d -> SketchBoard(d, onDismiss = { onPhoto = null }, onSave = { png -> onPhoto = null; onNew(png) }) }
}

/** Search everything and link the picked item. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LinkPicker(vm: RecordExtrasViewModel, exclude: String, onDismiss: () -> Unit) {
    val results by vm.results.collectAsStateWithLifecycle()
    var q by rememberSaveable { mutableStateOf("") }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = LiforaThemeExtras.colors.glassFillStrong,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    ) {
        Column(Modifier.padding(horizontal = 18.dp).navigationBarsPadding()) {
            Text(stringResource(R.string.extras_link_add), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(10.dp))
            LiforaTextField(q, { q = it; vm.search(it) }, stringResource(R.string.extras_link_search), leading = Icons.Outlined.Search)
            LazyColumn(Modifier.heightIn(max = 480.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                items(results.filter { it.entityId != exclude }, key = { it.entityType + it.entityId }) { h ->
                    val style = kindStyle(h.entityType, h.kind)
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable {
                            vm.link(h.entityType, h.entityId)
                            onDismiss()
                        }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GradientIcon(style.icon, style.colors, size = 34.dp, iconSize = 18.dp, shape = RoundedCornerShape(11.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(h.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(stringResource(style.label), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Outlined.Link, null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}
