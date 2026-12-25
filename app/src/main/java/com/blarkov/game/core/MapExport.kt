package com.blarkov.game.core

import java.util.Locale

/**
 * Writes the map as JSON for the art pipeline (Blender reads it and bakes the ground and roof layers). The simulation stays the
 * single source of truth: same map in, same bytes out (fixed key order, fixed number format, LF line ends, no timestamps).
 * `tools/export-map.sh` writes `art/map/brackwater.json` from this; a test fails if the committed file is stale.
 */
object MapExport {
    const val FORMAT = 1

    fun toJson(map: GameMap, name: String, seed: Int): String {
        val out = StringBuilder()
        out.append("{\n")
        out.append("  \"format\": $FORMAT,\n  \"name\": ${str(name)},\n  \"seed\": $seed,\n")
        out.append("  \"width\": ${map.w},\n  \"height\": ${map.h},\n")
        section(out, "tileLegend", Tile.values().map { t ->
            "{\"code\": ${str(code(t).toString())}, \"tile\": ${str(t.name)}, \"surface\": ${str(Surface.ofTile(t).id)}, " +
                "\"walk\": ${t.walk}, \"stopsBullets\": ${t.stopsBullets}, \"stopsSight\": ${t.stopsSight}, \"height\": ${n(t.height)}}"
        })
        section(out, "tiles", (0 until map.h).map { y -> str(String(CharArray(map.w) { x -> code(map[x, y]) })) })
        section(out, "doors", map.doors.values.sortedWith(compareBy({ it.y }, { it.x })).map { d ->
            "{\"x\": ${d.x}, \"y\": ${d.y}, \"lock\": ${d.lockId?.let(::str) ?: "null"}, \"wall\": ${str(wallAxis(map, d))}}"
        })
        section(out, "containers", map.containers.map { c ->
            "{\"x\": ${n(c.x)}, \"y\": ${n(c.y)}, \"kind\": ${str(c.kind.name)}, \"chance\": ${n(c.spawnChance)}, \"rich\": ${c.rich}}"
        })
        section(out, "extracts", map.extracts.map { e ->
            "{\"id\": ${str(e.id)}, \"name\": ${str(e.name)}, \"x\": ${n(e.x)}, \"y\": ${n(e.y)}, \"w\": ${n(e.w)}, \"h\": ${n(e.h)}, " +
                "\"kind\": ${str(e.kind.name)}, \"chance\": ${n(e.chance)}, \"cost\": ${e.cost}}"
        })
        section(out, "areas", map.areas.map { a -> "{\"name\": ${str(a.name)}, \"x\": ${a.x}, \"y\": ${a.y}, \"w\": ${a.w}, \"h\": ${a.h}}" })
        section(out, "roofs", map.roofs.mapIndexed { i, r ->
            "{\"id\": ${str("roof_$i")}, \"x\": ${r.x}, \"y\": ${r.y}, \"w\": ${r.w}, \"h\": ${r.h}, \"name\": ${r.name?.let(::str) ?: "null"}}"
        })
        section(out, "reeds", map.reeds.map { "[${it % map.w}, ${it / map.w}]" })
        section(out, "props", map.props.map { p ->
            "{\"kind\": ${str(p.kind)}, \"x\": ${n(p.x)}, \"y\": ${n(p.y)}, \"rot\": ${n(p.rot)}, \"w\": ${n(p.w)}, \"h\": ${n(p.h)}, " +
                "\"height\": ${n(p.height)}, \"variant\": ${p.variant}, \"solid\": ${p.solid}}"
        })
        section(out, "lights", map.lights.map { l ->
            "{\"x\": ${n(l.x)}, \"y\": ${n(l.y)}, \"radius\": ${n(l.radius)}, \"color\": ${str("#%06X".format(Locale.ROOT, l.color))}, " +
                "\"intensity\": ${n(l.intensity)}, \"flicker\": ${n(l.flicker)}, \"needsPower\": ${l.needsPower}}"
        })
        section(out, "occluders", map.occluders.map { o ->
            "{\"x0\": ${n(o.x0)}, \"y0\": ${n(o.y0)}, \"x1\": ${n(o.x1)}, \"y1\": ${n(o.y1)}, \"height\": ${n(o.height)}, \"kind\": ${str(o.kind)}}"
        })
        section(out, "playerSpawns", map.playerSpawns.map { pt(it) })
        section(out, "pmcSpawns", map.pmcSpawns.map { pt(it) })
        section(out, "scavRoutes", map.scavRoutes.map { r -> "[" + r.joinToString(", ") { pt(it) } + "]" })
        out.append("  \"powerSwitch\": ${pt(map.powerSwitch)}\n}\n")
        return out.toString()
    }

    private fun section(out: StringBuilder, key: String, rows: List<String>) {
        if (rows.isEmpty()) { out.append("  ${str(key)}: [],\n"); return }
        out.append("  ${str(key)}: [\n")
        out.append(rows.joinToString(",\n") { "    $it" })
        out.append("\n  ],\n")
    }

    private fun pt(p: Pair<Float, Float>) = "[${n(p.first)}, ${n(p.second)}]"

    /** One letter per tile in the `tiles` rows: 'a' for the first tile type, 'b' for the next. */
    private fun code(t: Tile): Char = 'a' + t.ordinal

    /** Which way the wall around a door runs: "ns" if it has wall above and below, otherwise "ew". */
    private fun wallAxis(map: GameMap, d: Door): String {
        fun wallish(x: Int, y: Int) = map[x, y].let { it == Tile.DOOR || !it.walk }
        return if (wallish(d.x, d.y - 1) && wallish(d.x, d.y + 1)) "ns" else "ew"
    }

    /** Whole numbers print bare; others with up to 3 decimals and no trailing zeros, independent of locale. */
    private fun n(f: Float): String {
        if (f == Math.rint(f.toDouble()).toFloat()) return f.toLong().toString()
        return String.format(Locale.ROOT, "%.3f", f).trimEnd('0').trimEnd('.')
    }

    private fun str(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}
