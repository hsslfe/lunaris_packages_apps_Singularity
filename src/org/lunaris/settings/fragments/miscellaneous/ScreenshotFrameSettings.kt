// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.fragments.miscellaneous

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import org.lunaris.settings.screenoff.ScreenOffScene
import android.os.Bundle
import android.provider.Settings.Global
import android.provider.Settings.Secure
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import org.lunaris.settings.utils.PreviewBackdrop
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.Fragment
import com.android.internal.util.lunaris.ScreenshotFrames as Frames
import com.android.settings.R
import com.android.settings.core.SubSettingLauncher
import com.android.settings.widget.setSettingsContent
import com.android.settingslib.spa.framework.theme.SettingsTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ScreenshotFrameSettings : Fragment() {
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?) =
        ComposeView(requireContext()).apply {
            requireActivity().setTitle(if (arguments?.getBoolean("advanced") == true)
                R.string.shot_frames_more else R.string.shot_frames_title)
            org.lunaris.settings.utils.PreviewPage.attach(requireActivity(), this)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setSettingsContent {
                SettingsTheme {
                    FramePage(arguments?.getBoolean("advanced") == true, viewLifecycleOwner.lifecycle) {
                        SubSettingLauncher(requireContext())
                            .setDestination(ScreenshotFrameSettings::class.java.name)
                            .setArguments(Bundle().apply { putBoolean("advanced", true) })
                            .setTitleRes(R.string.shot_frames_more)
                            .setSourceMetricsCategory(0)
                            .launch()
                    }
                }
            }
        }
}

private data class Options(
    val enabled: Boolean,
    val id: String,
    val rear: Boolean,
    val hideNotch: Boolean,
    val recordings: Boolean,
    val caption: Boolean,
    val margin: Boolean,
    val background: Int,
)

@Composable
private fun FramePage(advanced: Boolean, lifecycle: androidx.lifecycle.Lifecycle, openMore: () -> Unit) {
    val context = LocalContext.current
    val resolver = context.contentResolver
    var options by remember { mutableStateOf<Options?>(null) }
    var wallpaperRevision by remember { mutableIntStateOf(0) }
    var catalog by remember { mutableStateOf<List<Frames.Frame>?>(null) }
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                if (!advanced) wallpaperRevision++
                fun flag(key: String) = Secure.getInt(resolver, key, 0) == 1
                options = Options(
                    Global.getInt(resolver, Frames.ENABLED, 0) == 1,
                    Secure.getString(resolver, Frames.MODEL) ?: Frames.DEFAULT_ID,
                    flag(Frames.REAR), flag(Frames.HIDE_NOTCH), flag(Frames.RECORDINGS),
                    flag(Frames.LABEL), flag(Frames.MARGIN),
                    Secure.getInt(resolver, Frames.BACKGROUND, 0)
                )
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val current = options ?: return
    fun save(key: String, value: Any, updated: Options) {
        val raw = if (value is Boolean) (if (value) "1" else "0") else value.toString()
        val saved = if (key == Frames.ENABLED) {
            Global.putString(resolver, key, raw)
        } else {
            Secure.putString(resolver, key, raw)
        }
        if (saved) options = updated
        else Toast.makeText(context, R.string.shot_frames_write_error, Toast.LENGTH_SHORT).show()
    }
    val setEnabled: (Boolean) -> Unit = { save(Frames.ENABLED, it, current.copy(enabled = it)) }
    if (advanced) {
        Column(
            Modifier.fillMaxSize().navigationBarsPadding().clipToBounds()
                .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            SectionTitle(R.string.miscellaneous_title)
            FrameSwitch(R.string.shot_frames_rear, current.rear, R.string.shot_frames_rear_info, first = true) {
                save(Frames.REAR, it, current.copy(rear = it))
            }
            FrameSwitch(R.string.shot_frames_hide_notch, current.hideNotch,
                R.string.shot_frames_hide_notch_summary) {
                save(Frames.HIDE_NOTCH, it, current.copy(hideNotch = it))
            }
            FrameSwitch(R.string.shot_frames_recordings, current.recordings,
                R.string.shot_frames_recordings_summary) {
                save(Frames.RECORDINGS, it, current.copy(recordings = it))
            }
            FrameSwitch(R.string.shot_frames_caption, current.caption, R.string.shot_frames_caption_summary) {
                save(Frames.LABEL, it, current.copy(caption = it))
            }
            FrameSwitch(R.string.shot_frames_margin, current.margin, R.string.shot_frames_margin_summary, last = true) {
                save(Frames.MARGIN, it, current.copy(margin = it))
            }
            SectionTitle(R.string.shot_frames_background)
            val backgrounds = listOf(R.string.shot_frames_clear, R.string.shot_frames_black,
                R.string.shot_frames_white)
            backgrounds.forEachIndexed { i, title ->
                Choice(stringResource(title), current.background == i, i, backgrounds.size) {
                    save(Frames.BACKGROUND, i, current.copy(background = i))
                }
            }
        }
        return
    }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                wallpaperRevision++
            }
        }
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_WALLPAPER_CHANGED),
            Context.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    val wallpaper by produceState<Bitmap?>(null, context, wallpaperRevision) {
        value = withContext(Dispatchers.IO) { homeWallpaper(context) }
    }

    LaunchedEffect(Unit) {
        if (catalog == null) {
            catalog = withContext(Dispatchers.IO) {
                try { Frames.catalog() } catch (_: Exception) { emptyList<Frames.Frame>() }
            }
        }
    }
    val all = catalog
    if (all.isNullOrEmpty()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            FrameControls(current.enabled, setEnabled, openMore)
            if (all != null) Text(stringResource(R.string.shot_frames_error))
        }
        return
    }
    val front = remember(all) { all.filterNot { it.id.startsWith("92") }.reversed() }
    val selected = front.find { it.id == current.id } ?: front.first()
    val previewId = if (selected.hasRear() && current.rear) "92" + selected.id.drop(2) else selected.id
    val frame = all.find { it.id == previewId } ?: selected
    var category by rememberSaveable { mutableIntStateOf(0) }
    val categories = listOf(stringResource(R.string.shot_frames_all), "Xiaomi", "Redmi", "POCO", "iPhone")
    val filtered = remember(front, category) {
        if (category == 0) front else front.filter { it.name.contains(categories[category]) }
    }

    BoxWithConstraints(Modifier.fillMaxSize().navigationBarsPadding()) {
        val compact = maxHeight < 540.dp ||
            androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f
        val controlGap = 12.dp
        val chipTouchPadding = 8.dp
        val header: @Composable ColumnScope.() -> Unit = {
            Preview(frame, selected.name, current, wallpaper,
                Modifier.weight(1f).fillMaxWidth().padding(vertical = controlGap))
            FrameControls(current.enabled, setEnabled, openMore)
        }
        val list: @Composable ColumnScope.() -> Unit = {
            // Keep the scroll viewport full width. Inset the content, not the clipping edge.
            BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = controlGap - chipTouchPadding)) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState())
                        .widthIn(min = maxWidth).padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    categories.forEachIndexed { index, title ->
                        val active = category == index
                        val colors = MaterialTheme.colorScheme
                        Box(
                            Modifier.widthIn(min = 48.dp)
                                .selectable(active, role = Role.Tab) { category = index }
                                .padding(vertical = chipTouchPadding),
                            contentAlignment = Alignment.Center,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (active) colors.secondaryContainer
                                    else androidx.compose.ui.graphics.Color.Transparent,
                                contentColor = if (active) colors.onSecondaryContainer
                                    else colors.onSurfaceVariant,
                                border = if (active) null else BorderStroke(1.dp, colors.outlineVariant),
                            ) {
                                Box(Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 32.dp)
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                    contentAlignment = Alignment.Center) {
                                    Text(title, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
            key(category) {
                // Clip outside the spring translation so rows cannot cover the pinned controls.
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    itemsIndexed(filtered, key = { _, item -> item.id }) { index, item ->
                        Choice(item.name, item.id == selected.id, index, filtered.size) {
                            save(Frames.MODEL, item.id, current.copy(id = item.id))
                        }
                    }
                }
            }
        }
        if (compact && maxWidth >= 500.dp) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 16.dp), content = header)
                if (current.enabled) Column(Modifier.weight(1f).fillMaxHeight(), content = list)
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxHeight(if (compact) .62f else .56f).fillMaxWidth().padding(horizontal = 16.dp), content = header)
                if (current.enabled) Column(Modifier.weight(1f).fillMaxWidth(), content = list)
            }
        }
    }
}

private fun homeWallpaper(context: Context): Bitmap? = try {
    ScreenOffScene.build(context, 360, 800,
        context.getColor(android.R.color.system_accent1_600),
        context.getColor(android.R.color.system_neutral1_900))
} catch (_: RuntimeException) {
    null
} catch (_: OutOfMemoryError) {
    null
}

@Composable
private fun Preview(
    frame: Frames.Frame, deviceName: String, options: Options, wallpaper: Bitmap?, modifier: Modifier
) {
    var image by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(frame.id, wallpaper, options.caption, options.margin, options.background, options.hideNotch) {
        image = withContext(Dispatchers.IO) {
            try {
                Frames.preview(frame, options.caption, options.margin, options.background, options.hideNotch,
                    wallpaper)
            } catch (_: Exception) {
                null
            } catch (_: OutOfMemoryError) {
                null
            }
        }
        failed = image == null
    }
    // Draw behind the sample only. Keep the frame bitmap and saved screenshots untouched.
    val context = LocalContext.current
    val previewGap = 8.dp
    Column(modifier.drawWithCache {
        val backdrop = PreviewBackdrop(context)
        backdrop.setBounds(0, 0, size.width.toInt(), size.height.toInt())
        onDrawBehind { drawIntoCanvas { backdrop.draw(it.nativeCanvas) } }
    }.padding(horizontal = 12.dp, vertical = previewGap),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.weight(1f, fill = false).fillMaxWidth(), contentAlignment = Alignment.Center) {
            image?.let { bitmap ->
                Image(bitmap.asImageBitmap(), null,
                    Modifier.aspectRatio(bitmap.width.toFloat() / bitmap.height))
            }
            if (failed) Text(stringResource(R.string.shot_frames_error))
        }
        Text(deviceName, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
            color = androidx.compose.ui.graphics.Color.White,
            modifier = Modifier.padding(top = previewGap))
    }
}

@Composable
private fun SectionTitle(title: Int) {
    Text(stringResource(title), color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.padding(start = 8.dp, top = 24.dp, bottom = 10.dp))
}

@Composable
private fun panel(first: Boolean = true, last: Boolean = true): Modifier {
    val top = if (first) 24.dp else 3.dp
    val bottom = if (last) 24.dp else 3.dp
    val surface = colorResource(if (isSystemInDarkTheme()) android.R.color.system_surface_bright_dark
        else android.R.color.system_surface_bright_light)
    return Modifier.fillMaxWidth().clip(RoundedCornerShape(top, top, bottom, bottom))
        .background(surface)
}

@Composable
private fun PreferenceTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp))
}

@Composable
private fun PreferenceSwitch(checked: Boolean) {
    // Keep the Compose row as the single toggle and accessibility target.
    androidx.compose.ui.viewinterop.AndroidView(
        factory = { context ->
            LayoutInflater.from(context).inflate(
                com.android.settingslib.widget.theme.R.layout.settingslib_expressive_preference_switch,
                null
            ).apply {
                importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                isSaveEnabled = false
            } as com.android.settingslib.widget.SwitchThumbIconSwitch
        },
        update = { it.isChecked = checked }
    )
}

@Composable
private fun FrameControls(enabled: Boolean, change: (Boolean) -> Unit, openMore: () -> Unit) {
    val label = stringResource(R.string.shot_frames_auto)
    Row(panel(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clickable(onClick = openMore)
            .padding(start = 16.dp, end = 10.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                PreferenceTitle(label)
                Text(stringResource(R.string.shot_frames_more),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
        }
        VerticalDivider(Modifier.height(36.dp), color = MaterialTheme.colorScheme.outline)
        Box(Modifier.heightIn(min = 48.dp)
            .toggleable(enabled, role = Role.Switch, onValueChange = change)
            .semantics { contentDescription = label }.padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center) {
            PreferenceSwitch(enabled)
        }
    }
}

@Composable
private fun FrameSwitch(
    title: Int,
    checked: Boolean,
    summary: Int? = null,
    first: Boolean = false,
    last: Boolean = false,
    change: (Boolean) -> Unit,
) {
    Row(panel(first, last).toggleable(checked, role = Role.Switch, onValueChange = change)
        .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            PreferenceTitle(stringResource(title))
            if (summary != null) {
                Text(stringResource(summary), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
        PreferenceSwitch(checked)
    }
}

@Composable
private fun Choice(title: String, checked: Boolean, index: Int, count: Int, select: () -> Unit) {
    Row(panel(index == 0, index == count - 1).selectable(checked, role = Role.RadioButton, onClick = select)
        .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        PreferenceTitle(title, Modifier.weight(1f))
        RadioButton(selected = checked, onClick = null)
    }
}
