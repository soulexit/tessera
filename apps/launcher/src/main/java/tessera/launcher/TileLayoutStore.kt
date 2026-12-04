package tessera.launcher

import android.content.Context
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
        return tile.copy(size = size ?: tile.size, animation = animation ?: tile.animation)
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
        prefs.edit().remove("size_$tileId").remove("anim_$tileId").apply()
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
