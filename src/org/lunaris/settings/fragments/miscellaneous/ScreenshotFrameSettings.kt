// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.fragments.miscellaneous

import android.graphics.Bitmap
import android.os.Bundle
import android.provider.Settings.Global
import android.provider.Settings.Secure
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import com.android.internal.util.lunaris.ScreenshotFrames as Frames
import com.android.settings.R
import com.android.settings.core.SubSettingLauncher
import com.android.settings.widget.setSettingsContent
import com.android.settingslib.spa.framework.theme.SettingsTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lunaris.settings.charging.ChargingUi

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
    val caption: Boolean,
    val margin: Boolean,
    val background: Int,
)

@Composable
private fun FramePage(advanced: Boolean, lifecycle: androidx.lifecycle.Lifecycle, openMore: () -> Unit) {
    val context = LocalContext.current
    val resolver = context.contentResolver
    var options by remember { mutableStateOf<Options?>(null) }
    var catalog by remember { mutableStateOf<List<Frames.Frame>?>(null) }
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                fun flag(key: String) = Secure.getInt(resolver, key, 0) == 1
                options = Options(
                    Global.getInt(resolver, Frames.ENABLED, 0) == 1,
                    Secure.getString(resolver, Frames.MODEL) ?: Frames.DEFAULT_ID,
                    flag(Frames.REAR), flag(Frames.HIDE_NOTCH), flag(Frames.LABEL), flag(Frames.MARGIN),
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
        Column(Modifier.fillMaxSize().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FrameSwitch(R.string.shot_frames_rear, current.rear, R.string.shot_frames_rear_info) {
                save(Frames.REAR, it, current.copy(rear = it))
            }
            FrameSwitch(R.string.shot_frames_hide_notch, current.hideNotch,
                R.string.shot_frames_hide_notch_summary) {
                save(Frames.HIDE_NOTCH, it, current.copy(hideNotch = it))
            }
            FrameSwitch(R.string.shot_frames_caption, current.caption) {
                save(Frames.LABEL, it, current.copy(caption = it))
            }
            FrameSwitch(R.string.shot_frames_margin, current.margin) {
                save(Frames.MARGIN, it, current.copy(margin = it))
            }
            Text(stringResource(R.string.shot_frames_background), color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 12.dp))
            Column(panel()) {
                listOf(R.string.shot_frames_clear, R.string.shot_frames_black,
                    R.string.shot_frames_white).forEachIndexed { i, title ->
                    Choice(stringResource(title), current.background == i) {
                        save(Frames.BACKGROUND, i, current.copy(background = i))
                    }
                }
            }
        }
        return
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
    val filtered = front.filter { category == 0 || it.name.contains(categories[category]) }

    BoxWithConstraints(Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 16.dp)) {
        val compact = maxHeight < 540.dp ||
            androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f
        val header: @Composable ColumnScope.() -> Unit = {
            Preview(frame, current, Modifier.weight(1f).fillMaxWidth().padding(vertical = 6.dp))
            Text(selected.name, style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp))
            FrameControls(current.enabled, setEnabled, openMore)
        }
        val list: @Composable ColumnScope.() -> Unit = {
            Text(stringResource(R.string.shot_frames_categories), color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                categories.forEachIndexed { index, title ->
                    FilterChip(selected = category == index, onClick = { category = index },
                        label = { Text(title) }, shape = RoundedCornerShape(50))
                }
            }
            key(category) {
                LazyColumn(panel().weight(1f)) {
                    items(filtered, key = { it.id }) { item ->
                        Choice(item.name, item.id == selected.id) {
                            save(Frames.MODEL, item.id, current.copy(id = item.id))
                        }
                    }
                }
            }
        }
        if (compact && maxWidth >= 500.dp) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight(), content = header)
                if (current.enabled) Column(Modifier.weight(1f).fillMaxHeight(), content = list)
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxHeight(if (compact) .62f else .56f).fillMaxWidth(), content = header)
                if (current.enabled) Column(Modifier.weight(1f).fillMaxWidth(), content = list)
            }
        }
    }
}

@Composable
private fun Preview(frame: Frames.Frame, options: Options, modifier: Modifier) {
    var image by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(frame.id, options.caption, options.margin, options.background, options.hideNotch) {
        image = withContext(Dispatchers.IO) {
            try {
                Frames.preview(frame, options.caption, options.margin, options.background, options.hideNotch)
            } catch (_: Exception) {
                null
            } catch (_: OutOfMemoryError) {
                null
            }
        }
        failed = image == null
    }
    val context = LocalContext.current
    Box(
        modifier.clip(RoundedCornerShape(26.dp)).drawWithCache {
            val panel = ChargingUi(context).previewBackground()
            panel.setBounds(0, 0, size.width.toInt(), size.height.toInt())
            onDrawBehind { drawIntoCanvas { panel.draw(it.nativeCanvas) } }
        }.padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        image?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize()) }
        if (failed) Text(stringResource(R.string.shot_frames_error), color = Color.White)
    }
}

@Composable
private fun panel() = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
    .background(colorResource(if (isSystemInDarkTheme()) android.R.color.system_surface_bright_dark else android.R.color.system_surface_bright_light))

@Composable
private fun FrameControls(enabled: Boolean, change: (Boolean) -> Unit, openMore: () -> Unit) {
    val label = stringResource(R.string.shot_frames_auto)
    Row(panel(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clickable(onClick = openMore)
            .padding(start = 16.dp, end = 10.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleMedium)
                Detail(R.string.shot_frames_more)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
        }
        VerticalDivider(Modifier.height(36.dp), color = MaterialTheme.colorScheme.outline)
        Switch(checked = enabled, onCheckedChange = change,
            modifier = Modifier.padding(horizontal = 12.dp).semantics { contentDescription = label })
    }
}

@Composable
private fun Detail(id: Int) {
    Text(stringResource(id), color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun FrameSwitch(
    title: Int,
    checked: Boolean,
    summary: Int? = null,
    change: (Boolean) -> Unit,
) {
    Row(panel().toggleable(checked, role = Role.Switch, onValueChange = change)
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            if (summary != null) Detail(summary)
        }
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
private fun Choice(title: String, checked: Boolean, select: () -> Unit) {
    Row(Modifier.fillMaxWidth().selectable(checked, role = Role.RadioButton, onClick = select)
        .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        RadioButton(selected = checked, onClick = null)
    }
}
