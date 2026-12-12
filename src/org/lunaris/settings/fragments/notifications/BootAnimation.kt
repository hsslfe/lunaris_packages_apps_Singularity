/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.settings.fragments.notifications;

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import android.content.Intent
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.os.SystemProperties
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.Fragment
import com.android.settings.R
import com.android.settingslib.spa.framework.theme.SettingsTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.lunaris.settings.utils.BootAnimationUtils;
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile
import android.widget.ImageView as AndroidImageView

private const val TAG = "BootAnimationSettings"
private const val BOOTANIMATION_STYLE_KEY = "persist.sys.bootanimation_style"
private const val ACTION_BOOTANIM_STYLE_CHANGED =
    "org.evolution.intent.action.BOOTANIM_STYLE_CHANGED"
private const val CUSTOM_BOOTANIMATION_FILE = "/data/misc/bootanim/bootanimation.zip"

// ---------------------------------------------------------------------------
// Fragment
// ---------------------------------------------------------------------------

class BootAnimation : Fragment() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requireActivity().title = getString(R.string.themes_boot_animation_title)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = ComposeView(requireContext()).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            SettingsTheme {
                BootAnimationScreen(requireContext(), viewLifecycleOwner)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Root screen
// ---------------------------------------------------------------------------

@Composable
private fun BootAnimationScreen(context: android.content.Context, owner: androidx.lifecycle.LifecycleOwner) {
    val names = stringArrayResource(R.array.themes_boot_animation_entries).toList()
    val files = BootAnimationUtils.BOOT_ANIMATION_FILES
    var applied by remember { mutableIntStateOf(SystemProperties.getInt(BOOTANIMATION_STYLE_KEY, 0)) }
    var selected by remember { mutableIntStateOf(applied.coerceIn(files.indices)) }
    var replay by remember { mutableIntStateOf(0) }
    var preview by remember { mutableStateOf<Drawable?>(null) }
    var pending by remember { mutableStateOf<Uri?>(null) }
    var copying by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val thumbnails = remember { mutableStateMapOf<Int, Drawable?>() }
    val temporary = remember { File(context.cacheDir, "boot-preview-${java.util.UUID.randomUUID()}.zip") }

    fun error() = Toast.makeText(context, R.string.boot_animation_applied_error, Toast.LENGTH_SHORT).show()
    DisposableEffect(Unit) { onDispose { temporary.delete() } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            copying = true
            try {
                withContext(Dispatchers.IO) {
                    val input = requireNotNull(context.contentResolver.openInputStream(uri))
                    input.use { source ->
                        FileOutputStream(temporary).use { output ->
                            val buffer = ByteArray(65536)
                            var size = 0L
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val n = source.read(buffer)
                                if (n < 0) break
                                size += n
                                require(size <= 256L * 1024 * 1024)
                                output.write(buffer, 0, n)
                            }
                        }
                    }
                    ZipFile(temporary).use { require(it.getEntry("desc.txt") != null) }
                }
                pending = uri
                selected = BootAnimationUtils.STYLE_CUSTOM
                replay++
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                pending = null
                error()
            } finally { copying = false }
        }
    }
    LaunchedEffect(Unit) {
        for (i in files.indices) {
            if (i == BootAnimationUtils.STYLE_CUSTOM) continue
            try { thumbnails[i] = BootPreview.thumbnail(context.resources, File(files[i])) }
            catch (e: Exception) { currentCoroutineContext().ensureActive() }
        }
    }

    val custom = selected == BootAnimationUtils.STYLE_CUSTOM && pending != null
    val file = if (custom) temporary else File(files[selected])
    LaunchedEffect(file, replay, copying) {
        if (copying) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            preview = null
            try {
                delay(150)
                BootPreview.play(context.resources, file) { frame ->
                    preview = frame
                    (frame as? AnimatedImageDrawable)?.start()
                }
                awaitCancellation()
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Boot preview unavailable", e)
            } finally {
                (preview as? AnimatedImageDrawable)?.stop()
                preview = null
            }
        }
    }

    Scaffold(containerColor = Color.Transparent) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxHeight(0.20f).aspectRatio(0.48f)
                .clip(RoundedCornerShape(12.dp)).background(Color.Black)
                .border(1.dp, Color.DarkGray, RoundedCornerShape(12.dp))
                .clickable(onClickLabel = stringResource(R.string.lunaris_preview_replay)) { replay++ },
                contentAlignment = Alignment.Center) {
                val frame = preview
                if (frame == null) {
                    Icon(Icons.Outlined.Animation, stringResource(R.string.boot_animation_no_preview),
                        tint = Color.LightGray)
                } else {
                    AndroidView(factory = { AndroidImageView(it).apply {
                        scaleType = AndroidImageView.ScaleType.FIT_CENTER
                    } }, update = { it.setImageDrawable(frame) }, modifier = Modifier.fillMaxSize())
                }
            }
            androidx.compose.material3.TextButton(onClick = { replay++ }) {
                Text(stringResource(R.string.lunaris_preview_replay))
            }
            Box(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                StyleSelectorCard(names, selected, thumbnails, { index ->
                    if (!copying && index in files.indices) {
                        if (index == BootAnimationUtils.STYLE_CUSTOM) picker.launch(arrayOf("application/zip"))
                        else { selected = index; replay++ }
                    }
                }, Modifier.fillMaxWidth())
            }
            androidx.compose.material3.Button(
                modifier = Modifier.fillMaxWidth(),
                enabled = !copying && (selected != applied || custom) && (!custom || preview != null),
                onClick = {
                    val index = selected
                    scope.launch {
                        copying = true
                        try {
                            if (custom) withContext(Dispatchers.IO) {
                                val dest = File(CUSTOM_BOOTANIMATION_FILE)
                                dest.parentFile?.mkdirs()
                                val staging = File.createTempFile("boot", ".tmp", dest.parentFile)
                                try {
                                    temporary.copyTo(staging, overwrite = true)
                                    check(staging.setReadable(true, false))
                                    check(staging.renameTo(dest))
                                } finally { staging.delete() }
                            }
                            SystemProperties.set(BOOTANIMATION_STYLE_KEY, index.toString())
                            applied = index
                            pending = null
                            context.sendBroadcast(Intent(ACTION_BOOTANIM_STYLE_CHANGED))
                            Toast.makeText(context, R.string.boot_animation_applied, Toast.LENGTH_SHORT).show()
                        } catch (e: Exception) {
                            currentCoroutineContext().ensureActive()
                            error()
                        } finally { copying = false }
                    }
                }
            ) { Text(stringResource(R.string.apply)) }
        }
    }
}

@Composable
private fun StyleSelectorCard(
    styleNames: List<String>,
    selectedIndex: Int,
    thumbnails: Map<Int, Drawable?>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            styleNames.forEachIndexed { index, name ->
                StyleListItem(
                    name = name,
                    isSelected = selectedIndex == index,
                    isCustom = index == BootAnimationUtils.STYLE_CUSTOM,
                    thumbnail = thumbnails[index],
                    onClick = { onSelect(index) },
                )
                if (index < styleNames.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                }
            }
        }
    }
}

@Composable
private fun StyleListItem(
    name: String,
    isSelected: Boolean,
    isCustom: Boolean,
    thumbnail: Drawable?,
    onClick: () -> Unit,
) {
    val alpha by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0.85f,
        label = "itemAlpha",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .alpha(alpha),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Leading thumbnail or folder icon — 40×40 with rounded corners
        ThumbnailSlot(
            thumbnail = thumbnail,
            isCustom = isCustom,
            isSelected = isSelected,
        )

        Spacer(modifier = Modifier.width(16.dp))

        // Label
        Text(
            text = name,
            style = MaterialTheme.typography.bodyLarge,
            color = if (isSelected)
                MaterialTheme.colorScheme.onSurface
            else
                MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(modifier = Modifier.width(8.dp))

        // Trailing: radio for unselected, filled check circle for selected
        if (isSelected) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(14.dp),
                )
            }
        } else {
            RadioButton(
                selected = false,
                onClick = null, // handled by row
            )
        }
    }
}

@Composable
private fun ThumbnailSlot(
    thumbnail: Drawable?,
    isCustom: Boolean,
    isSelected: Boolean,
) {
    val bgColor = if (isSelected)
        MaterialTheme.colorScheme.primaryContainer
    else
        MaterialTheme.colorScheme.surfaceVariant

    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor),
        contentAlignment = Alignment.Center,
    ) {
        when {
            isCustom -> Icon(
                imageVector = Icons.Default.FolderOpen,
                contentDescription = null,
                tint = if (isSelected)
                    MaterialTheme.colorScheme.onPrimaryContainer
                else
                    MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            thumbnail != null -> AndroidView(
                factory = { ctx ->
                    AndroidImageView(ctx).apply {
                        scaleType = AndroidImageView.ScaleType.CENTER_CROP
                        setImageDrawable(thumbnail)
                    }
                },
                update = { it.setImageDrawable(thumbnail) },
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(10.dp)),
            )
            else -> Icon(
                imageVector = Icons.Outlined.Animation,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
