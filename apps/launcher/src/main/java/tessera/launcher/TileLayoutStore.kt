package tessera.launcher

import android.content.Context
import androidx.compose.ui.graphics.Color
import tessera.tiles.TileAnimation
import tessera.tiles.TileData
import tessera.tiles.TileSize

// The user's start screen edits: per-tile size and animation, and removed built-in tiles.
class TileLayoutStore(context: Context) {
    private val prefs = context.getSharedPreferences("tile_layout", Context.MODE_PRIVATE)

    fun apply(tile: TileData): TileData {
        val size = prefs.getString("size_${tile.id}", null)
            ?.let { name -> TileSize.entries.firstOrNull { it.name == name } }
        val animation = prefs.getString("anim_${tile.id}", null)
            ?.let { name -> TileAnimation.entries.firstOrNull { it.name == name } }
        val sized = tile.copy(size = size ?: tile.size, animation = animation ?: tile.animation)
        return when (val choice = background(tile.id)) {
            null -> sized
            TileBackgroundChoice.Photo -> sized.copy(photoThrough = true)
            // The pictures themselves are added by the launcher, which loads them.
            TileBackgroundChoice.LiveImages -> sized.copy(photoThrough = false)
            TileBackgroundChoice.Accent -> sized.copy(accentOverride = null, photoThrough = false)
            is TileBackgroundChoice.Fixed -> sized.copy(accentOverride = Color(choice.argb), photoThrough = false)
        }
    }

    /** The tile's chosen background, or null for its own. */
    fun background(tileId: String): TileBackgroundChoice? = when (val value = prefs.getString("bg_$tileId", null)) {
        null -> null
        "photo" -> TileBackgroundChoice.Photo
        "accent" -> TileBackgroundChoice.Accent
        "live" -> TileBackgroundChoice.LiveImages
        else -> value.toIntOrNull()?.let { TileBackgroundChoice.Fixed(it) }
    }

    fun setBackground(tileId: String, choice: TileBackgroundChoice?) {
        val value = when (choice) {
            null -> null
            TileBackgroundChoice.Photo -> "photo"
            TileBackgroundChoice.Accent -> "accent"
            TileBackgroundChoice.LiveImages -> "live"
            is TileBackgroundChoice.Fixed -> choice.argb.toString()
        }
        prefs.edit().apply { if (value == null) remove("bg_$tileId") else putString("bg_$tileId", value) }.apply()
    }

    fun setSize(tileId: String, size: TileSize) {
        prefs.edit().putString("size_$tileId", size.name).apply()
    }

    fun setAnimation(tileId: String, animation: TileAnimation) {
        prefs.edit().putString("anim_$tileId", animation.name).apply()
    }

    fun isRemoved(tileId: String) = tileId in removed()

    // For built-in tiles, which have no other record of being unpinned.
    fun remove(tileId: String) {
        prefs.edit().putStringSet("removed", removed() + tileId).apply()
        forget(tileId)
    }

    fun forget(tileId: String) {
        prefs.edit().remove("size_$tileId").remove("anim_$tileId").remove("bg_$tileId").apply()
    }

    /** Tile ids in the order the user arranged them; tiles not in it keep their place after these. */
    fun order(): List<String> = prefs.getString("order", null)?.split(',')?.filter { it.isNotEmpty() }.orEmpty()

    fun setOrder(ids: List<String>) {
        prefs.edit().putString("order", ids.joinToString(",")).apply()
    }

    /** [tiles] in the user's order. */
    fun arrange(tiles: List<TileData>): List<TileData> {
        val order = order()
        if (order.isEmpty()) return tiles
        val known = order.mapNotNull { id -> tiles.firstOrNull { it.id == id } }
        return known + tiles.filterNot { it.id in order }
    }

    private fun removed(): Set<String> = prefs.getStringSet("removed", emptySet()).orEmpty()
}

// Windows Phone resize order, plus the 4×4 large size: medium → small → wide → large → medium.
fun nextTileSize(size: TileSize): TileSize = when (size) {
    TileSize.Medium -> TileSize.Small
    TileSize.Small -> TileSize.Wide
    TileSize.Wide -> TileSize.Large
    TileSize.Large -> TileSize.Medium
}

fun nextTileAnimation(animation: TileAnimation): TileAnimation =
    TileAnimation.entries[(animation.ordinal + 1) % TileAnimation.entries.size]
