package com.lifora.feature.inbox

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lifora.core.ai.LinkRepository
import com.lifora.core.ai.LinkThumbs
import com.lifora.core.model.records.LinkData
import com.lifora.core.model.records.LinkMeta
import com.lifora.core.model.records.LinkTools
import com.lifora.feature.inbox.player.PlayerHost
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.delay

private fun links(c: Context): LinkRepository? = runCatching { EntryPointAccessors.fromApplication(c.applicationContext, PlayerHost.Access::class.java).links() }.getOrNull()

/** A link's picture (the page's own, or a YouTube video's thumbnail); null while it loads or when there is none. */
@Composable
internal fun rememberLinkPicture(image: String, url: String, maxPx: Int = 360): Bitmap? {
    val context = LocalContext.current
    val sources = remember(image, url) { listOfNotNull(image.ifBlank { null }, LinkThumbs.fallback(url)) }
    val bmp by produceState<Bitmap?>(null, sources) { value = sources.firstNotNullOfOrNull { LinkThumbs.load(context, it, maxPx) } }
    return bmp
}

/** The title and picture of a YouTube or Facebook link that is not saved yet (copied, or typed in the capture sheet). Nothing shows until they are known. */
@Composable
internal fun LinkPreviewCard(url: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var meta by remember(url) { mutableStateOf<LinkMeta?>(null) }
    LaunchedEffect(url) {
        delay(400) // still typing, or scrolling past
        meta = runCatching { links(context)?.preview(url) }.getOrNull()
    }
    AnimatedVisibility(meta != null, modifier) { meta?.let { PreviewRow(it.title, it.description, it.image, url, it.video || LinkTools.isVideo(url)) } }
}

/** A link that was just saved: its title and picture appear here as soon as its page has been read. */
@Composable
internal fun SavedLinkPreview(id: String, before: String) {
    val context = LocalContext.current
    val record by produceState<com.lifora.core.model.records.Record?>(null, id) { runCatching { links(context)?.observe(id)?.collect { value = it } } }
    val d = record?.let { r -> runCatching { r.typed<LinkData>() }.getOrNull() }
    PreviewRow(record?.title ?: before, record?.body.orEmpty(), d?.image.orEmpty(), d?.url.orEmpty(), d?.video == true)
}

@Composable
private fun PreviewRow(title: String, about: String, image: String, url: String, video: Boolean) {
    val picture = rememberLinkPicture(image, url)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(14.dp)).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        picture?.let { b ->
            Box(contentAlignment = Alignment.Center) {
                Image(b.asImageBitmap(), null, Modifier.size(width = 96.dp, height = 56.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                if (video) Icon(Icons.Outlined.PlayCircle, null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (about.isNotBlank()) Text(about, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The link's picture across the page, for a link that does not play here; a tap opens the site. */
@Composable
internal fun LinkPicture(d: LinkData, label: String, onOpen: () -> Unit) {
    val b = rememberLinkPicture(d.image, d.url, maxPx = 900) ?: return
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = label, onClick = onOpen), contentAlignment = Alignment.Center) {
        Image(b.asImageBitmap(), label, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
        if (d.video) Icon(Icons.Outlined.PlayCircle, null, tint = Color.White, modifier = Modifier.size(56.dp))
    }
}
