/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.settings.fragments.notifications;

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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.android.settings.R
import com.android.settingslib.spa.framework.theme.SettingsTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.lunaris.settings.utils.BootAnimationUtils;
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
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
        isNestedScrollingEnabled = true
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            SettingsTheme {
                BootAnimationScreen(context = requireContext(), lifecycle = viewLifecycleOwner.lifecycle)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Root screen
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BootAnimationScreen(context: android.content.Context, lifecycle: Lifecycle) {
    val scope = rememberCoroutineScope()
    val styleNames = stringArrayResource(R.array.themes_boot_animation_entries).toList()

    var selectedIndex by remember {
        mutableIntStateOf(SystemProperties.getInt(BOOTANIMATION_STYLE_KEY, 0))
    }
    var previewDrawable by remember { mutableStateOf<Drawable?>(null) }
    var isLoadingPreview by remember { mutableStateOf(true) }
    var lastClickTime by remember { mutableStateOf(0L) }    
    // Bounded by BOOT_ANIMATION_FILES.size (currently 14) — no eviction needed
    val thumbnails = remember { mutableStateMapOf<Int, Drawable?>() }

    var customRevision by remember { mutableIntStateOf(0) }
    var previewSize by remember { mutableIntStateOf(0) }

    LaunchedEffect(lifecycle, styleNames) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            try {
                val size = (44 * context.resources.displayMetrics.density).toInt()
                for (index in styleNames.indices) {
                    if (index == BootAnimationUtils.STYLE_CUSTOM) continue
                    val path = BootAnimationUtils.BOOT_ANIMATION_FILES.getOrNull(index) ?: continue
                    thumbnails[index] = BootPreview.thumbnail(context.resources, File(path), size)
                }
                awaitCancellation()
            } finally {
                thumbnails.clear()
            }
        }
    }

    LaunchedEffect(lifecycle, selectedIndex, customRevision, previewSize) {
        if (previewSize == 0) return@LaunchedEffect
        val path = BootAnimationUtils.BOOT_ANIMATION_FILES.getOrNull(selectedIndex)
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var current: Drawable? = null
            previewDrawable = null
            isLoadingPreview = true
            try {
                if (path != null) {
                    delay(80)
                    BootPreview.play(context.resources, File(path), previewSize) { drawable ->
                        current = drawable
                        previewDrawable = drawable
                        isLoadingPreview = false
                    }
                }
                isLoadingPreview = false
                awaitCancellation()
            } finally {
                (current as? AnimatedImageDrawable)?.stop()
                if (previewDrawable === current) previewDrawable = null
            }
        }
    }

    fun applyStyle(index: Int) {
        if (index == selectedIndex) return
        try {
            SystemProperties.set(BOOTANIMATION_STYLE_KEY, index.toString())
            selectedIndex = index
            context.sendBroadcast(Intent(ACTION_BOOTANIM_STYLE_CHANGED))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set boot animation style", e)
            Toast.makeText(context, R.string.boot_animation_applied_error, Toast.LENGTH_SHORT).show()
        }
    }

    fun handleCustomPick(uri: Uri) {
        scope.launch(Dispatchers.IO) {
            try {
                val input: InputStream = context.contentResolver.openInputStream(uri)
                    ?: run { Log.e(TAG, "Could not open stream for $uri"); return@launch }
                val dest = File(CUSTOM_BOOTANIMATION_FILE).also { it.parentFile?.mkdirs() }
                input.use { source -> FileOutputStream(dest).use { source.copyTo(it) } }
                dest.setReadable(true, false)
                withContext(Dispatchers.Main) {
                    customRevision++
                    applyStyle(BootAnimationUtils.STYLE_CUSTOM)
                    Toast.makeText(context, R.string.boot_animation_applied, Toast.LENGTH_SHORT).show()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error copying custom boot animation", e)
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, R.string.boot_animation_applied_error, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // File picker — modern Activity Result API
    val fileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let { handleCustomPick(it) } }

    val listState = rememberLazyListState()
    // Let the host Settings app bar consume the first part of the swipe on either surface.
    val toolbarScroll = rememberNestedScrollInteropConnection()
    Scaffold(containerColor = Color.Transparent) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(toolbarScroll)
                .padding(top = 8.dp)
                .padding(horizontal = 16.dp),
        ) {
            val fullHeight = dimensionResource(R.dimen.phone_preview_screen_height)
            val fullWidth = dimensionResource(R.dimen.phone_preview_screen_width)
            val available = maxHeight + 8.dp
            val reserve = minOf(available / 2f, 144.dp)
            val phoneScale = ((available - reserve) / (fullHeight + 16.dp)).coerceIn(0f, 1f)
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BootPhonePreview(
                    previewDrawable = previewDrawable,
                    onPreviewSize = { previewSize = it },
                    isLoading = isLoadingPreview,
                    modifier = Modifier
                        .size(fullWidth * phoneScale, fullHeight * phoneScale)
                        .scrollable(listState, Orientation.Vertical, reverseDirection = true),
                )
                Spacer(modifier = Modifier.height(8.dp))
                StyleSelectorCard(
                    listState = listState,
                    styleNames = styleNames,
                    selectedIndex = selectedIndex,
                    thumbnails = thumbnails,
                    onSelect = { index ->
                        val now = System.currentTimeMillis()
                        if (now - lastClickTime < 250) return@StyleSelectorCard
                        lastClickTime = now
                        if (index == BootAnimationUtils.STYLE_CUSTOM) {
                            fileLauncher.launch(arrayOf("application/zip"))
                        } else {
                            applyStyle(index)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().weight(1f)
                        .padding(bottom = innerPadding.calculateBottomPadding())
                        .consumeWindowInsets(innerPadding)
                        .navigationBarsPadding(),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BootPhonePreview(
    previewDrawable: Drawable?,
    onPreviewSize: (Int) -> Unit,
    isLoading: Boolean,
    modifier: Modifier = Modifier,
) {
    val stroke = colorResource(R.color.edge_light_preview_shell_stroke)
    val corner = dimensionResource(R.dimen.edge_light_preview_shell_corner_radius)
    val hole = dimensionResource(R.dimen.edge_light_preview_punchhole_size)
    val holeTop = dimensionResource(R.dimen.edge_light_preview_punchhole_margin_top)
    val strip = dimensionResource(R.dimen.phone_preview_hardware_strip_width)
    val keyHeight = dimensionResource(R.dimen.phone_preview_hardware_power_height)
    val volumeHeight = dimensionResource(R.dimen.phone_preview_hardware_volume_height)
    val keyOffset = dimensionResource(R.dimen.phone_preview_hardware_power_above_volume_dy)
    val referenceHeight = dimensionResource(R.dimen.phone_preview_screen_height)
    val shape = RoundedCornerShape(corner)
    Box(
        modifier = modifier
            .drawBehind {
                val scale = size.height / referenceHeight.toPx()
                val volumeTop = (size.height - volumeHeight.toPx() * scale) / 2f
                val x = size.width + 1.dp.toPx()
                val width = strip.toPx()
                val radius = CornerRadius(width / 2f, width / 2f)
                drawRoundRect(
                    color = stroke,
                    topLeft = Offset(x, volumeTop),
                    size = Size(width, volumeHeight.toPx() * scale),
                    cornerRadius = radius,
                )
                drawRoundRect(
                    color = stroke,
                    topLeft = Offset(x, volumeTop + keyOffset.toPx() * scale),
                    size = Size(width, keyHeight.toPx() * scale),
                    cornerRadius = radius,
                )
            }
            .clip(shape)
            .background(Color.Black)
            .border(3.dp, stroke, shape)
            .padding(3.dp)
            .onSizeChanged { onPreviewSize(maxOf(it.width, it.height)) },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = isLoading to previewDrawable,
            transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) },
            label = "preview",
        ) { (loading, drawable) ->
            when {
                loading -> LoadingIndicator(modifier = Modifier.size(36.dp))
                drawable != null -> AnimationPreviewView(drawable, Modifier.fillMaxSize())
                else -> Icon(
                    imageVector = Icons.Outlined.Animation,
                    contentDescription = stringResource(R.string.boot_animation_no_preview),
                    modifier = Modifier.size(32.dp),
                    tint = Color.White.copy(alpha = 0.3f),
                )
            }
        }
        Box(
            Modifier.align(Alignment.TopCenter).padding(top = holeTop)
                .size(hole).background(stroke, CircleShape),
        )
    }
}

@Composable
private fun StyleSelectorCard(
    listState: LazyListState,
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
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            // Allow the last Custom row to clear the rounded corners and gesture area.
            contentPadding = PaddingValues(bottom = 32.dp),
        ) {
            items(count = styleNames.size, key = { it }) { index ->
                StyleListItem(
                    name = styleNames[index],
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

// ---------------------------------------------------------------------------
// Animation playback view
// ---------------------------------------------------------------------------

@Composable
private fun AnimationPreviewView(
    drawable: Drawable,
    modifier: Modifier = Modifier,
) {
    DisposableEffect(drawable) {
        val animation = drawable as? AnimatedImageDrawable
        animation?.start()
        onDispose { animation?.stop() }
    }

    AndroidView(
        factory = { ctx ->
            AndroidImageView(ctx).apply {
                scaleType = AndroidImageView.ScaleType.FIT_CENTER
                setImageDrawable(drawable)
            }
        },
        update = { it.setImageDrawable(drawable) },
        modifier = modifier,
    )
}
