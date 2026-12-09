package com.blarkov.game.game.map

import com.blarkov.game.config.GameConfig
import com.blarkov.game.data.models.*
import com.blarkov.game.game.ExtractZone
import com.blarkov.game.game.LootContainer
import com.blarkov.game.game.LootItem

/**
 * Handcrafted 80x60 tile map representing "Industrial Customs" — a grim
 * post-Soviet industrial zone inspired by Tarkov's Customs map.
 *
 * Tile types: Each cell is a string key matching the tile rendering system.
 * '#' = wall, '.' = floor, ' ' = outdoors/grass, etc.
 *
 * Coordinates: x = 0..79 (left to right), y = 0..59 (top to bottom).
 */
object MapData {

    const val W = GameConfig.MAP_WIDTH_TILES  // 80
    const val H = GameConfig.MAP_HEIGHT_TILES // 60

    /** Check if a tile blocks movement. */
    fun isSolid(x: Int, y: Int): Boolean {
        if (x < 0 || y < 0 || x >= W || y >= H) return true
        return solidTiles.contains(getTile(x, y))
    }

    /** Check if a tile blocks bullets (walls, doors). Wood walls can be penetrated. */
    fun blocksBullets(x: Int, y: Int): Boolean {
        if (x < 0 || y < 0 || x >= W || y >= H) return true
        val t = getTile(x, y)
        return t in bulletBlockingTiles
    }

    /** Check if a tile is penetrable wood cover. */
    fun isWoodCover(x: Int, y: Int): Boolean {
        if (x < 0 || y < 0 || x >= W || y >= H) return false
        return getTile(x, y) == "WALL_WOOD"
    }

    /** Get tile type at position. */
    fun getTile(x: Int, y: Int): String = getTileDirect(x, y)

    /** Set tile (for opening doors, etc). */
    fun setTile(x: Int, y: Int, tile: String) {
        if (x < 0 || y < 0 || x >= W || y >= H) return
        grid[y][x] = tile
    }

    // 2D tile grid — each cell is a tile type string
    private val grid = Array(H) { y -> Array(W) { x -> decodeFromLayout(x, y) } }

    fun getTileDirect(x: Int, y: Int): String = grid.getOrNull(y)?.getOrNull(x) ?: "WALL_CONCRETE"

    private val solidTiles = setOf(
        "WALL_CONCRETE", "WALL_METAL", "WALL_WOOD",
        "DOOR_CLOSED", "DOOR_LOCKED", "WINDOW",
        "FENCE_WIRE", "FENCE_METAL", "WATER_SHALLOW"
    )

    private val bulletBlockingTiles = setOf(
        "WALL_CONCRETE", "WALL_METAL", "WALL_WOOD",
        "DOOR_CLOSED", "DOOR_LOCKED", "WINDOW",
        "FENCE_METAL"
    )

    // Extraction zones
    val extracts = listOf(
        ExtractZone("ruaf_gate", "RUAF Gate", 35f, 0f, 6f, 2f, isActive = true),
        ExtractZone("zil_vehicle", "ZIL Vehicle", 20f, 57f, 6f, 3f, isActive = Math.random() < GameConfig.ZIL_EXTRACT_ACTIVE_CHANCE),
        ExtractZone("warehouse_gate", "Warehouse Gate", 76f, 35f, 4f, 6f, isActive = true)
    )

    // Spawn points
    val playerSpawns = listOf(
        Pair(5f, 5f),      // Southwest corner
        Pair(3f, 30f),     // West edge
        Pair(10f, 55f),    // South edge
        Pair(40f, 55f)     // South-center
    )

    // AI patrol waypoints for each zone
    val scavPatrols = listOf(
        // Dorms perimeter
        listOf(Pair(12f, 8f), Pair(20f, 8f), Pair(20f, 15f), Pair(12f, 15f)),
        listOf(Pair(25f, 12f), Pair(32f, 12f), Pair(32f, 20f), Pair(25f, 20f)),
        // Gas station
        listOf(Pair(55f, 8f), Pair(65f, 8f), Pair(65f, 15f), Pair(55f, 15f)),
        // Warehouse
        listOf(Pair(55f, 30f), Pair(70f, 30f), Pair(70f, 45f), Pair(55f, 45f)),
        listOf(Pair(60f, 35f), Pair(75f, 35f), Pair(75f, 50f), Pair(60f, 50f)),
        // Open field perimeter
        listOf(Pair(40f, 5f), Pair(50f, 5f), Pair(50f, 20f), Pair(40f, 20f)),
        // Road patrols
        listOf(Pair(5f, 50f), Pair(30f, 50f)),
        listOf(Pair(2f, 10f), Pair(2f, 40f))
    )

    val pmcPatrols = listOf(
        listOf(Pair(15f, 25f), Pair(35f, 25f), Pair(35f, 40f), Pair(15f, 40f)),
        listOf(Pair(50f, 20f), Pair(65f, 20f), Pair(65f, 35f), Pair(50f, 35f)),
        listOf(Pair(30f, 5f), Pair(45f, 5f), Pair(45f, 15f), Pair(30f, 15f))
    )

    // Boss spawn locations (50/50)
    val bossSpawnDorms = Pair(20f, 20f)
    val bossSpawnGasStation = Pair(60f, 10f)

    // Loot spawn points by zone
    fun generateLootSpawns(): List<LootContainer> {
        val containers = mutableListOf<LootContainer>()
        var id = 0

        // Dorms loot (high value)
        for (rx in 15..35 step 5) {
            for (ry in 10..40 step 6) {
                if (Math.random() < 0.6) {
                    containers.add(createLootContainer(id++, rx.toFloat(), ry.toFloat(), ContainerType.WOODEN_CRATE, Zone.DORMS))
                }
            }
        }
        // Locked rooms
        containers.add(LootContainer(
            id = "dorms_204_${id++}", x = 28f, y = 22f,
            containerType = ContainerType.SAFE, zone = Zone.DORMS,
            items = generateLootForZone(Zone.DORMS, 3).toMutableList(),
            requiresKey = "key_dorms_204"
        ))

        // Gas Station loot
        containers.add(createLootContainer(id++, 58f, 8f, ContainerType.PC_BLOCK, Zone.GAS_STATION))
        containers.add(createLootContainer(id++, 62f, 12f, ContainerType.FILING_CABINET, Zone.GAS_STATION))
        containers.add(LootContainer(
            id = "gas_fuel_${id++}", x = 60f, y = 10f,
            containerType = ContainerType.WOODEN_CRATE, zone = Zone.GAS_STATION,
            items = mutableListOf(LootItem("quest_fuel_can", foundInRaid = true))
        ))

        // Warehouse loot
        for (wx in 55..75 step 7) {
            for (wy in 30..55 step 8) {
                if (Math.random() < 0.5) {
                    val ct = listOf(ContainerType.WOODEN_CRATE, ContainerType.METAL_LOCKER, ContainerType.WEAPON_BOX).random()
                    containers.add(createLootContainer(id++, wx.toFloat(), wy.toFloat(), ct, Zone.WAREHOUSE))
                }
            }
        }

        // Warehouse shed key spawn
        containers.add(LootContainer(
            id = "shed_key_${id++}", x = 52f, y = 45f,
            containerType = ContainerType.DRAWER, zone = Zone.WAREHOUSE,
            items = mutableListOf(LootItem("key_dorms_110", foundInRaid = true))
        ))

        // Field loot (ammo, junk)
        for (fx in 35..55 step 10) {
            for (fy in 3..25 step 10) {
                if (Math.random() < 0.3) {
                    containers.add(createLootContainer(id++, fx.toFloat(), fy.toFloat(), ContainerType.LOOSE_LOOT, Zone.OPEN_FIELD))
                }
            }
        }

        // Road loot (abandoned vehicle areas)
        containers.add(createLootContainer(id++, 8f, 48f, ContainerType.MED_BAG, Zone.PERIMETER_ROAD))
        containers.add(createLootContainer(id++, 25f, 52f, ContainerType.WOODEN_CRATE, Zone.PERIMETER_ROAD))

        return containers
    }

    private fun createLootContainer(id: Int, x: Float, y: Float, type: ContainerType, zone: Zone): LootContainer {
        return LootContainer(
            id = "loot_${id}", x = x, y = y,
            containerType = type, zone = zone,
            items = generateLootForZone(zone).toMutableList()
        )
    }

    private fun generateLootForZone(zone: Zone, forcedCount: Int = -1): List<LootItem> {
        val count = if (forcedCount > 0) forcedCount else (1..4).random()
        val items = mutableListOf<LootItem>()
        val possibleItems = when (zone) {
            Zone.DORMS -> listOf(
                "wep_pm", "ammo_box_9mm", "ammo_box_545", "med_bandage",
                "junk_screwdriver", "key_dorms_204", "quest_mil_doc"
            )
            Zone.GAS_STATION -> listOf(
                "food_canned", "food_water", "junk_power_cord", "med_bandage",
                "quest_fuel_can", "key_dorms_110"
            )
            Zone.WAREHOUSE -> listOf(
                "junk_cpu_fan", "junk_power_cord", "ammo_box_545", "ammo_box_9mm",
                "wep_aks74u", "med_ifak", "key_dorms_110"
            )
            Zone.OPEN_FIELD -> listOf(
                "ammo_box_9mm", "ammo_box_545", "med_bandage", "junk_screwdriver"
            )
            Zone.PERIMETER_ROAD -> listOf(
                "med_bandage", "food_canned", "junk_screwdriver"
            )
            else -> listOf("junk_screwdriver", "med_bandage")
        }
        repeat(count) {
            val itemId = possibleItems.random()
            items.add(LootItem(itemId, foundInRaid = true))
        }
        return items
    }

    /** Decode tile from layout character. '.' = floor, '#' = wall, etc. */
    private fun decodeFromLayout(x: Int, y: Int): String {
        // Simplified procedural map generation
        return generateTileAt(x, y)
    }

    private fun generateTileAt(x: Int, y: Int): String {
        // Dorms building (center-left): x=15-35, y=10-40
        if (x in 15..35 && y in 10..40) {
            // Building outline
            if (x == 15 || x == 35 || y == 10 || y == 40) {
                // Door positions
                if ((x == 15 && y == 25) || (x == 35 && y == 20)) return "DOOR_CLOSED"
                return "WALL_CONCRETE"
            }
            // Interior corridors
            if (x == 25 || y == 25) return "CONCRETE_FLOOR"
            // Rooms
            return "CONCRETE_FLOOR"
        }

        // Gas Station (top-right): x=55-70, y=5-20
        if (x in 55..70 && y in 5..20) {
            if (x == 55 || x == 70 || y == 5 || y == 20) {
                if (x == 62 && y == 20) return "DOOR_CLOSED"
                return "WALL_CONCRETE"
            }
            return "CONCRETE_FLOOR"
        }

        // Fuel pump canopy (top-right, outside)
        if (x in 58..67 && y == 3) return "WALL_METAL" // Canopy roof support
        if ((x == 58 || x == 67) && y in 1..3) return "WALL_METAL" // Pillars

        // Warehouse (right): x=50-78, y=25-55
        if (x in 50..78 && y in 25..55) {
            if (x == 50 || x == 78 || y == 25 || y == 55) {
                if (x == 60 && y == 55) return "DOOR_CLOSED"
                return "WALL_METAL"
            }
            // Shelving aisles (impassable)
            if (x in 55..75 step 5) {
                if (y in 30..50) return "WALL_WOOD"
            }
            return "CONCRETE_FLOOR"
        }

        // Warehouse shed (adjacent)
        if (x in 45..50 && y in 40..50) {
            if (x == 45 || x == 50 || y == 40 || y == 50) return "WALL_WOOD"
            return "CONCRETE_FLOOR"
        }

        // Sniper rock (top-center): x=40-50, y=2-8
        if (x in 42..48 && y in 3..7) {
            return "RUBBLE" // Rocky outcrop
        }

        // Roads
        // Perimeter road (south): y=50-55
        if (y in 50..55 && x < 75) return "ASPHALT"
        // Perimeter road (west): x=0-5
        if (x in 0..5 && y > 5 && y < 55) return "ASPHALT"
        // Main road (diagonal-ish)
        if (x - y in 20..25 && x in 30..60) return "ASPHALT"

        // Fence lines
        // North fence
        if (y == 0 && x in 5..75) return "FENCE_METAL"
        // South fence
        if (y == 59 && x in 5..75) return "FENCE_METAL"
        // East fence
        if (x == 79 && y in 5..55) return "FENCE_METAL"
        // West fence
        if (x == 0 && y in 5..55) return "FENCE_METAL"

        // Abandoned vehicles on roads
        if ((y == 52 && x == 15) || (y == 52 && x == 35)) return "RUBBLE" // Vehicle wreck

        // Extraction zones (special floor)
        // RUAF Gate: x=35-40, y=0-2
        if (x in 35..40 && y in 0..2) return "EXTRACTION_ZONE"
        // ZIL Vehicle: x=20-25, y=57-59
        if (x in 20..25 && y in 57..59) return "EXTRACTION_ZONE"
        // Warehouse Gate: x=76-79, y=35-40
        if (x in 76..79 && y in 35..40) return "EXTRACTION_ZONE"

        // Default terrain
        // Some gravel patches
        if ((x + y) % 7 == 0) return "GRAVEL"
        // Some mud
        if ((x * 3 + y * 2) % 11 == 0) return "MUD_DIRT"
        // Mostly dead grass
        return "GRASS_DEAD"
    }

    /** DDA line-of-sight check between two points. O(k) where k = distance in tiles.
     * Returns true if line of sight is clear (no bullet-blocking tiles). */
    fun hasLineOfSight(x0: Float, y0: Float, x1: Float, y1: Float): Boolean {
        val dx = kotlin.math.abs(x1 - x0)
        val dy = kotlin.math.abs(y1 - y0)
        val sx = if (x0 < x1) 1f else -1f
        val sy = if (y0 < y1) 1f else -1f
        var err = dx - dy
        var cx = x0
        var cy = y0
        val dist = kotlin.math.hypot(x1 - x0, y1 - y0)
        val stepSize = 0.5f // Check every half tile for accuracy
        val steps = (dist / stepSize).toInt()
        var currentStep = 0

        while (currentStep < steps) {
            val ix = cx.toInt()
            val iy = cy.toInt()
            if (ix == x1.toInt() && iy == y1.toInt()) return true
            if (blocksBullets(ix, iy)) return false
            val e2 = 2 * err
            if (e2 > -dy) { err -= dy; cx += sx * stepSize }
            if (e2 < dx) { err += dx; cy += sy * stepSize }
            currentStep++
        }
        return true
    }

    /** Get distance between two points in tiles. */
    fun distance(x0: Float, y0: Float, x1: Float, y1: Float): Float {
        return kotlin.math.hypot(x1 - x0, y1 - y0)
    }

    /** A* pathfinding on the tile grid. O(n log n) where n = open set size. */
    fun findPath(startX: Int, startY: Int, endX: Int, endY: Int): List<Pair<Int, Int>> {
        // Simple A* implementation
        val openSet = mutableListOf<Node>()
        val closedSet = mutableSetOf<Pair<Int, Int>>()
        val cameFrom = mutableMapOf<Pair<Int, Int>, Pair<Int, Int>>()
        val gScore = mutableMapOf<Pair<Int, Int>, Float>()
        val fScore = mutableMapOf<Pair<Int, Int>, Float>()

        val start = Pair(startX, startY)
        val goal = Pair(endX, endY)

        gScore[start] = 0f
        fScore[start] = heuristic(startX, startY, endX, endY)
        openSet.add(Node(startX, startY, fScore[start]!!))

        while (openSet.isNotEmpty()) {
            openSet.sortBy { it.fScore }
            val current = openSet.removeAt(0)
            val currentPos = Pair(current.x, current.y)

            if (currentPos == goal) {
                return reconstructPath(cameFrom, currentPos)
            }

            closedSet.add(currentPos)

            // 4-directional neighbors
            val neighbors = listOf(
                Pair(current.x + 1, current.y),
                Pair(current.x - 1, current.y),
                Pair(current.x, current.y + 1),
                Pair(current.x, current.y - 1)
            )

            for (neighbor in neighbors) {
                if (neighbor in closedSet) continue
                if (isSolid(neighbor.first, neighbor.second)) continue

                val tentativeG = gScore[currentPos]!! + 1f
                if (tentativeG < (gScore[neighbor] ?: Float.MAX_VALUE)) {
                    cameFrom[neighbor] = currentPos
                    gScore[neighbor] = tentativeG
                    fScore[neighbor] = tentativeG + heuristic(neighbor.first, neighbor.second, endX, endY)
                    if (openSet.none { it.x == neighbor.first && it.y == neighbor.second }) {
                        openSet.add(Node(neighbor.first, neighbor.second, fScore[neighbor]!!))
                    }
                }
            }
        }

        // No path found — return empty list
        return emptyList()
    }

    private fun heuristic(x0: Int, y0: Int, x1: Int, y1: Int): Float {
        return kotlin.math.abs(x1 - x0).toFloat() + kotlin.math.abs(y1 - y0).toFloat()
    }

    private fun reconstructPath(cameFrom: Map<Pair<Int, Int>, Pair<Int, Int>>, current: Pair<Int, Int>): List<Pair<Int, Int>> {
        val path = mutableListOf(current)
        var curr = current
        while (cameFrom.containsKey(curr)) {
            curr = cameFrom[curr]!!
            path.add(0, curr)
        }
        return path
    }

    private data class Node(val x: Int, val y: Int, val fScore: Float)


}
