package tessera.tiles

import androidx.compose.ui.res.stringResource
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlin.math.roundToInt
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.key
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tessera.core.TesseraIcons
import tessera.core.TesseraTheme

private val TILE_GAP = 6.dp
private val EDIT_BUTTON_SIZE = 30.dp
// Room above the first row so the top corner buttons aren't clipped by the scroll container.
private val EDIT_TOP_ROOM = 16.dp
private val SIDE_MARGIN = 12.dp

@Composable
fun TileGrid(
    tiles: List<TileData>,
    onTileClick: (TileData) -> Unit = {},
    modifier: Modifier = Modifier,
    editingTileId: String? = null,
    onTileLongClick: (TileData) -> Unit = {},
    onExitEdit: () -> Unit = {},
    onRemoveTile: (TileData) -> Unit = {},
    onResizeTile: (TileData) -> Unit = {},
    onChangeAnimation: (TileData) -> Unit = {},
    /** Opens the tile's background choice (photo, accent or a colour); shows a fourth edit button when set. */
    onChangeBackground: ((TileData) -> Unit)? = null,
    /** The tile whose dropdown is open (e.g. after its background button), drawn full width under it. */
    menuTileId: String? = null,
    menu: @Composable (TileData) -> Unit = {},
    /** Columns and cell size to use instead of fitting the width, e.g. smaller tiles in landscape. */
    columns: Int? = null,
    cellSize: Dp? = null,
    /** Moves a tile to [toIndex] in [tiles]; set it to let tiles be dragged around (hold, then drag). */
    onMoveTile: ((tile: TileData, toIndex: Int) -> Unit)? = null,
    endContent: @Composable (() -> Unit)? = null,
) {
    // The side margins and top room are part of the grid's own area (not padding) so the
    // corner buttons that hang outside a tile can still receive taps.
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val usableWidth = maxWidth - SIDE_MARGIN * 2
        val gridColumns = columns ?: if (usableWidth < 400.dp) 6 else 8
        val cellSize = cellSize ?: (usableWidth / gridColumns)

        val placement = remember(tiles, gridColumns) {
            layoutTiles(tiles, gridColumns)
        }

        // A dragged tile follows the finger (its top-left, in px within the grid); the others reflow
        // as it passes over their places, and slide there.
        val localDensity = LocalDensity.current
        var dragging by remember { mutableStateOf<String?>(null) }
        var dragTopLeft by remember { mutableStateOf(Offset.Zero) }
        val currentPlacement by rememberUpdatedState(placement)
        val currentTiles by rememberUpdatedState(tiles)
        val currentOnMove by rememberUpdatedState(onMoveTile)

        val totalRows = if (placement.isEmpty()) 0
            else placement.maxOf { it.row + it.tile.size.rows }
        val totalHeight: Dp = cellSize * totalRows
        val editing = editingTileId != null

        // Turnstile: 0 = every tile in place, 1 = every tile swung away. One shared clock,
        // with each tile starting at its own stagger delay.
        val scope = rememberCoroutineScope()
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val turnstile = remember { Animatable(0f) }
        var launchingId by remember { mutableStateOf<String?>(null) }
        val maxDelay = placement.maxOfOrNull { staggerDelay(it) } ?: 0
        val tappedDelay = maxDelay + TAPPED_EXTRA_DELAY
        val totalMs = tappedDelay + TURN_DURATION

        val handleClick: (TileData) -> Unit = { tile ->
            if (editing) {
                onTileClick(tile)
            } else if (launchingId == null) {
                scope.launch {
                    launchingId = tile.id
                    turnstile.snapTo(0f)
                    turnstile.animateTo(1f, tween(totalMs, easing = LinearEasing))
                    onTileClick(tile)
                    // If an app opened, swing back in once we're on screen again; otherwise
                    // (nothing to launch) come straight back.
                    val appOpened = lifecycle.awaitState(timeoutMs = 800) { !it.isAtLeast(Lifecycle.State.RESUMED) }
                    if (appOpened) lifecycle.awaitState { it.isAtLeast(Lifecycle.State.RESUMED) }
                    turnstile.animateTo(0f, tween(totalMs, easing = LinearEasing))
                    launchingId = null
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                // A tap on empty space leaves edit mode.
                .clickable(
                    enabled = editing,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { onExitEdit() },
        ) {
            // An open dropdown may reach past the last row; the grid grows so it can still be tapped.
            var menuHeightPx by remember { mutableStateOf(0) }
            val menuPlaced = placement.firstOrNull { it.tile.id == menuTileId && it.tile.id == editingTileId && dragging == null }
            val menuTop = menuPlaced?.let { EDIT_TOP_ROOM + cellSize * (it.row + it.tile.size.rows) + EDIT_BUTTON_SIZE / 2 }
            val menuBottom = menuTop?.let { it + with(localDensity) { menuHeightPx.toDp() } } ?: 0.dp
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height = maxOf(totalHeight + EDIT_TOP_ROOM, menuBottom)),
            ) {
                placement.forEach { placed -> key(placed.tile.id) {
                    val selected = placed.tile.id == editingTileId
                    // Windows Phone edit mode: the chosen tile stays put, the rest step back.
                    val scale by animateFloatAsState(
                        if (editing && !selected) 0.9f else 1f, tween(200), label = "editScale",
                    )
                    val fade by animateFloatAsState(
                        if (editing && !selected) 0.6f else 1f, tween(200), label = "editFade",
                    )
                    val left = SIDE_MARGIN + cellSize * placed.col
                    val width = cellSize * placed.tile.size.columns - TILE_GAP
                    val delay = if (placed.tile.id == launchingId) tappedDelay else staggerDelay(placed)
                    val slideX by animateDpAsState(left, tween(MOVE_MS), label = "tileX")
                    val slideY by animateDpAsState(EDIT_TOP_ROOM + cellSize * placed.row, tween(MOVE_MS), label = "tileY")
                    val dragged = placed.tile.id == dragging
                    Tile(
                        data = placed.tile,
                        cellSize = cellSize,
                        onClick = { handleClick(placed.tile) },
                        // When tiles can be moved, the grid's own hold-and-drag below handles the long
                        // press: the tile's would take the touch and the drag could never start.
                        onLongClick = if (onMoveTile != null) null else {
                            { if (launchingId == null) onTileLongClick(placed.tile) }
                        },
                        modifier = Modifier
                            // Positions are read while laying out, not while composing, so a drag or a
                            // slide moves tiles without rebuilding them every frame.
                            .offset {
                                if (dragged) {
                                    IntOffset(dragTopLeft.x.roundToInt(), dragTopLeft.y.roundToInt())
                                } else {
                                    IntOffset(slideX.roundToPx(), slideY.roundToPx())
                                }
                            }
                            .zIndex(if (dragged) 1f else 0f)
                            .then(
                                if (onMoveTile == null) Modifier else Modifier.pointerInput(placed.tile.id) {
                                    // Hold, then drag (without lifting). Once the hold is recognised the grid
                                    // takes the rest of the touch first, so the tile doesn't also see a tap on
                                    // release (which would leave edit mode again).
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                                        val tile = currentTiles.firstOrNull { it.id == placed.tile.id } ?: return@awaitEachGesture
                                        if (launchingId != null) return@awaitEachGesture
                                        onTileLongClick(tile)
                                        val at = currentPlacement.firstOrNull { it.tile.id == tile.id } ?: return@awaitEachGesture
                                        dragTopLeft = with(localDensity) {
                                            Offset((SIDE_MARGIN + cellSize * at.col).toPx(), (EDIT_TOP_ROOM + cellSize * at.row).toPx())
                                        }
                                        dragging = tile.id
                                        try {
                                            while (true) {
                                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                                val change = event.changes.firstOrNull { it.id == held.id } ?: break
                                                if (!change.pressed) {
                                                    change.consume()
                                                    break
                                                }
                                                val amount = change.positionChange()
                                                if (amount == Offset.Zero) continue
                                                change.consume()
                                                dragTopLeft += amount
                                                val moving = currentPlacement.firstOrNull { it.tile.id == tile.id } ?: continue
                                                val target = with(localDensity) {
                                                    targetIndex(currentPlacement, moving, dragTopLeft, cellSize.toPx(), SIDE_MARGIN.toPx(), EDIT_TOP_ROOM.toPx())
                                                }
                                                val from = currentTiles.indexOfFirst { it.id == tile.id }
                                                if (target != null && target != from) currentOnMove?.invoke(moving.tile, target)
                                            }
                                        } finally {
                                            dragging = null
                                        }
                                    }
                                },
                            )
                            // Separate layers: the turnstile pivots on the screen's left edge,
                            // while edit mode shrinks each tile around its own centre.
                            .graphicsLayer {
                                transformOrigin = TransformOrigin(-(left / width), 0.5f)
                                rotationY = turnAngle(turnstile.value, delay, totalMs)
                                cameraDistance = 20f * density
                            }
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                alpha = fade
                            },
                    )
                } }

                placement.firstOrNull { it.tile.id == editingTileId && dragging == null }?.let { placed ->
                    val tile = placed.tile
                    val x = SIDE_MARGIN + cellSize * placed.col
                    val y = EDIT_TOP_ROOM + cellSize * placed.row
                    val width = cellSize * tile.size.columns - TILE_GAP
                    val height = cellSize * tile.size.rows - TILE_GAP
                    val half = EDIT_BUTTON_SIZE / 2

                    EditButton(TesseraIcons.Unpin, stringResource(R.string.tessera_unpin), Modifier.offset(x + width - half, y - half)) {
                        onRemoveTile(tile)
                    }
                    EditButton(TesseraIcons.Resize, stringResource(R.string.tessera_resize), Modifier.offset(x + width - half, y + height - half)) {
                        onResizeTile(tile)
                    }
                    EditButton(
                        TesseraIcons.Animation, stringResource(R.string.tessera_animation),
                        Modifier.offset(x - half, y - half),
                        enabled = tileHasLiveContent(tile),
                    ) { onChangeAnimation(tile) }
                    if (onChangeBackground != null) {
                        EditButton(TesseraIcons.Color, stringResource(R.string.tessera_background), Modifier.offset(x - half, y + height - half)) {
                            onChangeBackground(tile)
                        }
                    }
                }

                if (menuPlaced != null && menuTop != null) {
                    Box(
                        modifier = Modifier
                            .offset(y = menuTop)
                            .fillMaxWidth()
                            .zIndex(2f)
                            .onSizeChanged { menuHeightPx = it.height }
                            // Taps inside the dropdown stay there instead of leaving edit mode.
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
                    ) { menu(menuPlaced.tile) }
                }
            }
            if (endContent != null) {
                Box(modifier = Modifier.padding(horizontal = SIDE_MARGIN)) { endContent() }
            }
        }
    }
}

@Composable
private fun EditButton(
    icon: Int,
    description: String,
    modifier: Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .size(EDIT_BUTTON_SIZE)
            .alpha(if (enabled) 1f else 0.4f)
            // Round like Windows Phone 8.1's tile edit buttons. tessera-check: allow rounded-corners
            .background(TesseraTheme.colors.textPrimary, CircleShape)
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = description,
            tint = TesseraTheme.colors.background,
            modifier = Modifier.size(18.dp),
        )
    }
}

private const val MOVE_MS = 200

// Where a tile dragged to [topLeft] (px) belongs: the index of the tile under its centre, or the end
// when it's past the last row; null over a gap, so the grid doesn't jump around.
private fun targetIndex(
    placement: List<PlacedTile>,
    moving: PlacedTile,
    topLeft: Offset,
    cellPx: Float,
    marginPx: Float,
    topRoomPx: Float,
): Int? {
    val centreX = topLeft.x - marginPx + moving.tile.size.columns * cellPx / 2
    val centreY = topLeft.y - topRoomPx + moving.tile.size.rows * cellPx / 2
    val col = (centreX / cellPx).toInt()
    val row = (centreY / cellPx).toInt()
    if (centreY < 0) return 0
    placement.forEachIndexed { index, p ->
        if (p.tile.id != moving.tile.id && col in p.col until p.col + p.tile.size.columns &&
            row in p.row until p.row + p.tile.size.rows
        ) return index
    }
    val lastRow = placement.maxOfOrNull { it.row + it.tile.size.rows } ?: 0
    return if (row >= lastRow) placement.size - 1 else null
}

private const val TURN_DURATION = 260
private const val ROW_STAGGER = 35
private const val COLUMN_STAGGER = 12
private const val TAPPED_EXTRA_DELAY = 90
private const val TURN_ANGLE = 90f

// Top rows go first, left to right within a row.
private fun staggerDelay(placed: PlacedTile) = placed.row * ROW_STAGGER + placed.col * COLUMN_STAGGER

// Eased so each tile starts slowly and speeds away (and, played backwards, settles in gently).
private fun turnAngle(clock: Float, delay: Int, totalMs: Int): Float {
    if (clock <= 0f) return 0f
    val local = ((clock * totalMs - delay) / TURN_DURATION).coerceIn(0f, 1f)
    return TURN_ANGLE * local * local
}

// Polls on the caller's (main) dispatcher; returns false if timeoutMs passes first.
// A lifecycle observer would have to be removed on the main thread, which a timeout can't guarantee.
private suspend fun Lifecycle.awaitState(timeoutMs: Long? = null, predicate: (Lifecycle.State) -> Boolean): Boolean {
    var waited = 0L
    while (!predicate(currentState)) {
        if (timeoutMs != null && waited >= timeoutMs) return false
        delay(50)
        waited += 50
    }
    return true
}

private data class PlacedTile(
    val tile: TileData,
    val col: Int,
    val row: Int,
)

private fun layoutTiles(tiles: List<TileData>, gridColumns: Int): List<PlacedTile> {
    // Simple greedy left-to-right, top-to-bottom placement
    // Track the bottom edge of each column
    val columnHeights = IntArray(gridColumns)
    val result = mutableListOf<PlacedTile>()

    for (tile in tiles) {
        val w = tile.size.columns.coerceAtMost(gridColumns)
        val h = tile.size.rows

        // Find the first row where this tile fits
        var bestCol = 0
        var bestRow = Int.MAX_VALUE

        for (col in 0..(gridColumns - w)) {
            val maxHeight = (col until col + w).maxOf { columnHeights[it] }
            if (maxHeight < bestRow) {
                bestRow = maxHeight
                bestCol = col
            }
        }

        result.add(PlacedTile(tile, bestCol, bestRow))

        // Update column heights
        for (col in bestCol until bestCol + w) {
            columnHeights[col] = bestRow + h
        }
    }

    return result
}
