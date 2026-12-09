package com.blarkov.game.game.systems

import android.util.Log
import com.blarkov.game.config.GameConfig
import com.blarkov.game.data.models.*
import com.blarkov.game.game.GameState
import com.blarkov.game.game.entities.*
import com.blarkov.game.game.map.MapData
import kotlin.math.abs
import kotlin.random.Random

/**
 * AI state machine system.
 * All AI entities (scavs, PMCs, boss, guards) use the same state machine
 * with different parameter values.
 *
 * States: IDLE -> PATROL -> ALERT -> INVESTIGATE -> ENGAGE -> SUPPRESS -> REPOSITION -> FLEE
 *
 * Thread-safety: Called only from GameLoop.update() on the game update thread.
 *
 * Big-O notes:
 * - Line-of-sight check: O(k) where k = ray length in tiles (DDA algorithm in MapData)
 * - Pathfinding: O(n log n) where n = open set size (A* with priority queue)
 * - Overall per-AI: O(pathfinding + LOS) per update tick
 * - Total: O(m * (n log n + k)) where m = AI count (typically 8-12)
 */
class AISystem(private val gameState: GameState) {

    private val TAG = "AISystem"

    // Cached paths: entityId -> (targetX, targetY, path)
    private val cachedPaths = mutableMapOf<String, Triple<Float, Float, List<Pair<Int, Int>>>>()
    private var pathRecomputeTimer = 0f

    fun update(dtMs: Float) {
        try {
            pathRecomputeTimer += dtMs

            val player = gameState.player
            val allEntities = gameState.entities.value

            allEntities.filter { it.isAlive && it.type != null }.forEach { ai ->
                updateAI(ai, player, allEntities, dtMs)
            }

            // Update entities in GameState
            gameState.setEntities(allEntities)

        } catch (e: Exception) {
            Log.e(TAG, "Error in AI update: ${e.message}", e)
        }
    }

    private fun updateAI(ai: Entity, player: Entity, allEntities: List<Entity>, dtMs: Float) {
        // Update cooldowns
        if (ai.fireCooldownMs > 0) ai.fireCooldownMs -= dtMs
        ai.updateReload(dtMs)
        if (ai.muzzleFlashTimerMs > 0) ai.muzzleFlashTimerMs -= dtMs
        if (ai.hitFlashTimerMs > 0) ai.hitFlashTimerMs -= dtMs
        if (ai.alertTimerMs > 0) ai.alertTimerMs -= dtMs

        // Facing: look at last known target position or movement direction
        val lookX = ai.lastKnownTargetX
        val lookY = ai.lastKnownTargetY
        if (lookX != 0f || lookY != 0f) {
            ai.rotation = Math.toDegrees(kotlin.math.atan2(lookY - ai.centerY(), lookX - ai.centerX()).toDouble()).toFloat()
        }

        // State machine
        when (ai.aiState) {
            AIState.IDLE -> updateIdle(ai, player, dtMs)
            AIState.PATROL -> updatePatrol(ai, player, dtMs)
            AIState.ALERT -> updateAlert(ai, player, dtMs)
            AIState.INVESTIGATE -> updateInvestigate(ai, player, dtMs)
            AIState.ENGAGE -> updateEngage(ai, player, allEntities, dtMs)
            AIState.SUPPRESS -> updateSuppress(ai, player, dtMs)
            AIState.REPOSITION -> updateReposition(ai, player, dtMs)
            AIState.FLEE -> updateFlee(ai, player, dtMs)
        }
    }

    private fun updateIdle(ai: Entity, player: Entity, dtMs: Float) {
        // Transition to patrol if has waypoints
        val patrolIndex = gameState.entities.value.indexOf(ai)
        val patrols = MapData.scavPatrols + MapData.pmcPatrols
        if (patrolIndex < patrols.size && patrols[patrolIndex].isNotEmpty()) {
            ai.aiState = AIState.PATROL
            ai.patrolIndex = 0
            return
        }

        // Check for player
        if (canSee(ai, player)) {
            alertAI(ai, player.centerX(), player.centerY())
            return
        }
    }

    private fun updatePatrol(ai: Entity, player: Entity, dtMs: Float) {
        // Get patrol waypoints
        val allPatrols = MapData.scavPatrols + MapData.pmcPatrols
        val entityIndex = gameState.entities.value.indexOf(ai)
        val waypoints = allPatrols.getOrNull(entityIndex) ?: return

        if (waypoints.isEmpty()) {
            ai.aiState = AIState.IDLE
            return
        }

        // Check for player
        if (canSee(ai, player)) {
            alertAI(ai, player.centerX(), player.centerY())
            return
        }

        // Move toward current waypoint
        val target = waypoints[ai.patrolIndex]
        moveToward(ai, target.first, target.second, dtMs)

        // Check if reached waypoint
        if (MapData.distance(ai.centerX(), ai.centerY(), target.first, target.second) < 1f) {
            ai.patrolIndex = (ai.patrolIndex + 1) % waypoints.size
        }
    }

    private fun updateAlert(ai: Entity, player: Entity, dtMs: Float) {
        // Check for player
        if (canSee(ai, player)) {
            ai.aiState = AIState.ENGAGE
            ai.lastKnownTargetX = player.centerX()
            ai.lastKnownTargetY = player.centerY()
            return
        }

        // Timer expired -> investigate
        if (ai.alertTimerMs <= 0) {
            ai.aiState = AIState.INVESTIGATE
        }
    }

    private fun updateInvestigate(ai: Entity, player: Entity, dtMs: Float) {
        // Move toward last known position
        moveToward(ai, ai.investigateX, ai.investigateY, dtMs)

        // Check if reached investigate point
        if (MapData.distance(ai.centerX(), ai.centerY(), ai.investigateX, ai.investigateY) < 1f) {
            // Check for player
            if (canSee(ai, player)) {
                ai.aiState = AIState.ENGAGE
                ai.lastKnownTargetX = player.centerX()
                ai.lastKnownTargetY = player.centerY()
                return
            }
            // Nothing found -> back to patrol
            ai.aiState = AIState.PATROL
        }

        // Check for player during movement
        if (canSee(ai, player)) {
            ai.aiState = AIState.ENGAGE
            ai.lastKnownTargetX = player.centerX()
            ai.lastKnownTargetY = player.centerY()
        }
    }

    private fun updateEngage(ai: Entity, player: Entity, allEntities: List<Entity>, dtMs: Float) {
        // Update last known position
        if (canSee(ai, player)) {
            ai.lastKnownTargetX = player.centerX()
            ai.lastKnownTargetY = player.centerY()
        }

        // Distance to target
        val dist = MapData.distance(ai.centerX(), ai.centerY(), ai.lastKnownTargetX, ai.lastKnownTargetY)

        // Fire at target if in range and has LOS
        if (dist < getVisionRange(ai) && canSee(ai, player)) {
            val combatSystem = CombatSystem(gameState)
            combatSystem.aiFire(ai, player.centerX(), player.centerY())

            // PMC communication: alert nearby PMCs
            if (ai.type == AIType.AI_PMC || ai.type == AIType.BOSS_GUARD) {
                allEntities.filter {
                    it.id != ai.id && it.isAlive &&
                    (it.type == AIType.AI_PMC || it.type == AIType.BOSS_GUARD) &&
                    MapData.distance(ai.centerX(), ai.centerY(), it.centerX(), it.centerY()) < GameConfig.AI_COMMS_RANGE_TILES
                }.forEach { ally ->
                    if (ally.aiState == AIState.PATROL || ally.aiState == AIState.IDLE) {
                        ally.aiState = AIState.ALERT
                        ally.alertTimerMs = 3000f
                        ally.lastKnownTargetX = player.centerX()
                        ally.lastKnownTargetY = player.centerY()
                    }
                }
            }
        }

        // Reposition if too close or taking damage
        val healthFraction = ai.health.overallFraction()
        if (healthFraction < 0.5f && ai.type != AIType.BOSS) {
            ai.aiState = AIState.REPOSITION
            return
        }

        // Boss behavior: never engages directly, stays behind guards
        if (ai.type == AIType.BOSS) {
            // Find center of guard formation
            val guards = allEntities.filter { it.type == AIType.BOSS_GUARD && it.isAlive }
            if (guards.isNotEmpty()) {
                val avgX = guards.map { it.centerX() }.average().toFloat()
                val avgY = guards.map { it.centerY() }.average().toFloat()
                moveToward(ai, avgX, avgY, dtMs)

                // Flee at low health
                if (ai.health.thorax < 200) {
                    ai.aiState = AIState.FLEE
                }
            }
            return
        }

        // Move closer if too far
        if (dist > 8f) {
            moveToward(ai, ai.lastKnownTargetX, ai.lastKnownTargetY, dtMs)
        } else if (dist < 3f) {
            // Too close, back up
            val angle = kotlin.math.atan2(ai.centerY() - ai.lastKnownTargetY, ai.centerX() - ai.lastKnownTargetX)
            val backX = ai.x + kotlin.math.cos(angle).toFloat() * 0.05f
            val backY = ai.y + kotlin.math.sin(angle).toFloat() * 0.05f
            if (!MapData.isSolid(backX.toInt(), backY.toInt())) {
                ai.x = backX
                ai.y = backY
            }
        }

        // Transition to suppress if target behind cover
        if (!canSee(ai, player) && dist < 10f) {
            ai.aiState = AIState.SUPPRESS
            ai.alertTimerMs = 3000f
        }

        // Scav flee at low health
        if (ai.type == AIType.SCAV && healthFraction < GameConfig.AI_FLEE_HEALTH_THRESHOLD) {
            ai.aiState = AIState.FLEE
        }
    }

    private fun updateSuppress(ai: Entity, player: Entity, dtMs: Float) {
        // Fire at last known position
        val combatSystem = CombatSystem(gameState)
        combatSystem.aiFire(ai, ai.lastKnownTargetX, ai.lastKnownTargetY)

        // Timer
        if (ai.alertTimerMs <= 0) {
            ai.aiState = if (canSee(ai, player)) AIState.ENGAGE else AIState.REPOSITION
        }
    }

    private fun updateReposition(ai: Entity, player: Entity, dtMs: Float) {
        // Move perpendicular to target to flank
        val dx = ai.lastKnownTargetX - ai.centerX()
        val dy = ai.lastKnownTargetY - ai.centerY()
        val perpX = -dy
        val perpY = dx
        val len = kotlin.math.hypot(perpX, perpY)
        if (len > 0.01f) {
            val normPx = perpX / len * 5f + ai.centerX()
            val normPy = perpY / len * 5f + ai.centerY()
            moveToward(ai, normPx, normPy, dtMs)
        }

        // Check if can see target again
        if (canSee(ai, player)) {
            ai.aiState = AIState.ENGAGE
        }

        // After some time, re-engage anyway
        if (ai.alertTimerMs <= 0) {
            ai.aiState = AIState.ENGAGE
        }
    }

    private fun updateFlee(ai: Entity, player: Entity, dtMs: Float) {
        // Run away from player
        val awayX = ai.centerX() + (ai.centerX() - player.centerX())
        val awayY = ai.centerY() + (ai.centerY() - player.centerY())
        moveToward(ai, awayX, awayY, dtMs * 1.5f)

        // If far enough, stop fleeing
        if (MapData.distance(ai.centerX(), ai.centerY(), player.centerX(), player.centerY()) > 20f) {
            ai.aiState = AIState.IDLE
        }
    }

    /** Check if AI can see target (LOS + FOV + range). */
    private fun canSee(ai: Entity, target: Entity): Boolean {
        val dist = MapData.distance(ai.centerX(), ai.centerY(), target.centerX(), target.centerY())
        if (dist > getVisionRange(ai)) return false

        // Check FOV
        val angleToTarget = kotlin.math.atan2(
            target.centerY() - ai.centerY(),
            target.centerX() - ai.centerX()
        )
        val facingRad = Math.toRadians(ai.rotation.toDouble())
        val angleDiff = abs(normalizeAngle(angleToTarget - facingRad))
        val fovRad = Math.toRadians(getFOV(ai).toDouble())
        if (angleDiff > fovRad / 2) return false

        // Line of sight
        return MapData.hasLineOfSight(ai.centerX(), ai.centerY(), target.centerX(), target.centerY())
    }

    private fun getVisionRange(ai: Entity): Float = when (ai.type) {
        AIType.SCAV -> GameConfig.SCAV_VISION_RANGE_TILES
        AIType.AI_PMC -> GameConfig.PMC_VISION_RANGE_TILES
        AIType.BOSS -> GameConfig.BOSS_VISION_RANGE_TILES
        AIType.BOSS_GUARD -> GameConfig.PMC_VISION_RANGE_TILES
        null -> 10f
    }

    private fun getFOV(ai: Entity): Float = when (ai.type) {
        AIType.SCAV -> GameConfig.SCAV_FOV_DEGREES
        AIType.AI_PMC -> GameConfig.AI_PMC_FOV_DEGREES
        AIType.BOSS -> GameConfig.BOSS_FOV_DEGREES
        AIType.BOSS_GUARD -> GameConfig.AI_PMC_FOV_DEGREES
        null -> 120f
    }

    private fun getHearingRange(ai: Entity): Float = when (ai.type) {
        AIType.SCAV -> GameConfig.SCAV_HEARING_RANGE_TILES
        AIType.AI_PMC -> GameConfig.AI_PMC_HEARING_RANGE_TILES
        AIType.BOSS, AIType.BOSS_GUARD -> GameConfig.AI_PMC_HEARING_RANGE_TILES
        null -> 10f
    }

    private fun alertAI(ai: Entity, targetX: Float, targetY: Float) {
        ai.aiState = AIState.ALERT
        ai.alertTimerMs = (3000f + Random.nextFloat() * 5000f)
        ai.lastKnownTargetX = targetX
        ai.lastKnownTargetY = targetY
        ai.investigateX = targetX
        ai.investigateY = targetY
    }

    private fun moveToward(ai: Entity, targetX: Float, targetY: Float, dtMs: Float) {
        val dx = targetX - ai.centerX()
        val dy = targetY - ai.centerY()
        val dist = kotlin.math.hypot(dx, dy)
        if (dist < 0.1f) return

        val speed = ai.getEffectiveSpeed() * (dtMs / 1000f)
        val nx = dx / dist
        val ny = dy / dist

        val newX = ai.x + nx * speed
        val newY = ai.y + ny * speed

        // Collision check
        if (!MapData.isSolid((newX + 0.5f).toInt(), (newY + 0.5f).toInt())) {
            ai.x = newX
            ai.y = newY
        }
    }

    private fun normalizeAngle(angle: Double): Double {
        var a = angle
        while (a > Math.PI) a -= 2 * Math.PI
        while (a < -Math.PI) a += 2 * Math.PI
        return kotlin.math.abs(a)
    }
}
