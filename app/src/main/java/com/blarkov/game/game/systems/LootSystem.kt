package com.blarkov.game.game.systems

import com.blarkov.game.game.GameState

/**
 * Handles loot spawning, container interaction, and inventory management.
 * Thread-safety: Called only from GameLoop.update() on the game update thread.
 */
class LootSystem(private val gameState: GameState) {
    // Loot container generation is handled in MapData.generateLootSpawns()
    // Interaction is handled in GameLoop.interact()
    // This class can be expanded for more complex loot behavior
}
