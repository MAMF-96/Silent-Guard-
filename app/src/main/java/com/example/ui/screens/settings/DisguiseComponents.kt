package com.example.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.draw.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.example.stealth.IconPack
import com.example.stealth.iconPackLayers
import com.example.stealth.CustomShortcutManager
import com.example.stealth.LauncherAlias

data class InstalledAppItem(
    val name: String,
    val packageName: String,
    val icon: Drawable
)

/** Launchable apps except this one, sorted by name. Never throws. Call off the main thread when possible. */
fun loadInstalledApps(context: Context): List<InstalledAppItem> {
    return try {
        val pm = context.packageManager ?: return emptyList()
        val intent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        val activities = runCatching { pm.queryIntentActivities(intent, 0) }.getOrNull() ?: emptyList()
        activities.mapNotNull { ri ->
            try {
                val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                val label = runCatching { ri.loadLabel(pm)?.toString() }.getOrNull() ?: ""
                val icon = runCatching { ri.loadIcon(pm) }.getOrNull()
                if (pkg != context.packageName && label.isNotBlank() && icon != null) {
                    InstalledAppItem(label, pkg, icon)
                } else null
            } catch (_: Throwable) {
                null
            }
        }.distinctBy { it.packageName }.sortedBy { it.name.lowercase() }
    } catch (_: Throwable) {
        emptyList()
    }
}

fun drawableToBitmap(drawable: Drawable?): Bitmap {
    if (drawable == null) return Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
    return try {
        if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
            drawable.bitmap
        } else {
            val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: 160
            val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: 160
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, canvas.width, canvas.height)
            drawable.draw(canvas)
            bitmap
        }
    } catch (_: Throwable) {
        Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
    }
}

@Composable
internal fun InstalledAppsPickerModal(
    apps: List<InstalledAppItem>?,
    onDismiss: () -> Unit,
    onAppSelected: (InstalledAppItem) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, apps) {
        val all = apps.orEmpty()
        if (query.isBlank()) all else all.filter {
            it.name.contains(query, ignoreCase = true) || it.packageName.contains(query, ignoreCase = true)
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth()
                .heightIn(max = 600.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(scheme.surface)
                .border(1.dp, scheme.outline, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.settings_apps_title, filtered.size),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f).semantics { heading() }
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.settings_close))
                }
            }
            HelpText(stringResource(R.string.settings_apps_desc))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.settings_apps_search)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth().testTag("installed_apps_search_input")
            )
            if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(if (apps == null) R.string.settings_apps_loading else R.string.settings_apps_none),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filtered, key = { it.packageName }) { app ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, scheme.outline, RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button) { onAppSelected(app) }
                                .padding(10.dp)
                                .testTag("app_item_${app.packageName}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            val bitmap = remember(app.packageName) { drawableToBitmap(app.icon) }
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = null,
                                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp))
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                Text(
                                    app.packageName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberSafeDrawablePainter(iconRes: Int): Painter? {
    if (iconRes == 0) return null
    val context = LocalContext.current
    return remember(iconRes) {
        runCatching {
            val bitmap = CustomShortcutManager.getCachedDrawableBitmap(context, iconRes, 192) ?: return@runCatching null
            BitmapPainter(bitmap.asImageBitmap())
        }.getOrNull()
    }
}

/**
 * Alias icon in [pack]; decorative (the label next to it names the profile). Brand packs are
 * drawn as their two adaptive layers (painterResource cannot load adaptive mipmaps), scaled so
 * the visible area matches what a launcher mask shows.
 */
@Composable
internal fun SafeAliasIcon(alias: LauncherAlias?, modifier: Modifier = Modifier, pack: IconPack = IconPack.GENERIC) {
    val scheme = MaterialTheme.colorScheme
    val layers = if (alias != null) iconPackLayers(alias, pack) else null
    if (layers != null) {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(12.dp))
                .border(1.dp, scheme.outline.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(layers.background),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().scale(ADAPTIVE_VISIBLE_SCALE)
            )
            Image(
                painter = painterResource(layers.foreground),
                contentDescription = null,
                modifier = Modifier.fillMaxSize().scale(ADAPTIVE_VISIBLE_SCALE)
            )
        }
        return
    }
    val painter = rememberSafeDrawablePainter(alias?.iconRes ?: 0)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(scheme.surfaceVariant)
            .border(1.dp, scheme.outline, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (painter != null) {
            Image(painter = painter, contentDescription = null, modifier = Modifier.fillMaxSize())
        } else {
            Icon(Icons.Filled.Shield, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(24.dp))
        }
    }
}

/** Adaptive layers are 108dp with ~72dp visible after the launcher mask. */
private const val ADAPTIVE_VISIBLE_SCALE = 1.4f

/** Disguise types shown in the icon-style preview strip. */
private val PreviewAliases = listOf(
    LauncherAlias.CALCULATOR,
    LauncherAlias.NOTES,
    LauncherAlias.WEATHER,
    LauncherAlias.CLOCK,
    LauncherAlias.CALENDAR,
    LauncherAlias.FILES
)

/**
 * Icon style picker: "Automatic — detected: <brand>" plus a manual choice for every pack,
 * and a preview strip of the effective pack.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IconStyleCard(
    preference: String,
    detected: IconPack,
    onSelect: (String) -> Unit
) {
    val manual = IconPack.fromKeyOrNull(preference)
    val effective = manual ?: detected
    val effectiveLabel = stringResource(effective.labelRes)
    SettingsCard(modifier = Modifier.testTag("icon_style_card")) {
        HelpText(stringResource(R.string.settings_icon_style_desc))
        Column(modifier = Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RadioOptionRow(
                title = stringResource(R.string.settings_icon_style_auto_detected, stringResource(detected.labelRes)),
                description = null,
                selected = manual == null,
                onClick = { onSelect(IconPack.AUTO_KEY) },
                testTag = "icon_style_auto"
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                IconPack.entries.forEach { pack ->
                    ChoiceChip(
                        label = stringResource(pack.labelRes),
                        selected = manual == pack,
                        onClick = { onSelect(pack.name) },
                        testTag = "icon_style_${pack.name.lowercase()}"
                    )
                }
            }
        }
        SettingLabel(stringResource(R.string.settings_icon_style_preview, effectiveLabel))
        AnimatedContent(
            targetState = effective,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
            label = "icon_style_preview"
        ) { pack ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics {} // decorative; the label above names the style
                    .testTag("icon_style_preview"),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                PreviewAliases.forEach { alias ->
                    SafeAliasIcon(alias, Modifier.size(40.dp), pack)
                }
            }
        }
        HelpText(stringResource(R.string.settings_icon_style_branded_note))
    }
}

@Composable
internal fun aliasLabel(alias: LauncherAlias): String {
    val context = LocalContext.current
    return remember(alias, context) {
        runCatching { context.getString(alias.labelRes) }.getOrDefault(alias.aliasName)
    }
}
