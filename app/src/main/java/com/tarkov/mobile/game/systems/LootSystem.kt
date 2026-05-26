package com.tarkov.mobile.game.systems

import com.tarkov.mobile.game.GameState

/**
 * Handles loot spawning, container interaction, and inventory management.
 * Thread-safety: Called only from GameLoop.update() on the game update thread.
 */
class LootSystem(private val gameState: GameState) {
    // Loot container generation is handled in MapData.generateLootSpawns()
    // Interaction is handled in GameLoop.interact()
    // This class can be expanded for more complex loot behavior
}
