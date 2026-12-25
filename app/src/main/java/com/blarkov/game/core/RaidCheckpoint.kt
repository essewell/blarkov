package com.blarkov.game.core

/**
 * What the save says while a raid runs, so that a killed app leaves the right thing behind.
 * In front, it is a lost raid ([lost], kept up to date with the lockbox). In the background, where the phone kills apps by
 * itself, it is [before]: the whole save as it was at the door, so what was brought in comes back and what was found does not.
 * Each save replaces the other whole, so nothing can be in both.
 * shortcut: swiping the app away in the background also gives the kit back; tell the two apart by exit reason (API 30) if players abuse it.
 *
 * Called from the UI thread (lifecycle) and the game thread (lockbox, death). [write] gets the save and whether the kit was kept.
 */
class RaidCheckpoint(private val before: String, private var lost: String, private val write: (save: String, kept: Boolean) -> Unit) {
    private var away = false
    /** The player is dead or has left: nothing gives the kit back any more. */
    private var decided = false
    /** The raid's end has been saved: this has no more say. */
    private var closed = false

    init { write(lost, false) }

    @Synchronized fun lockbox(save: String) { lost = save; put() }
    @Synchronized fun away() { away = true; put() }
    @Synchronized fun back() { if (away) { away = false; put() } }
    @Synchronized fun decided() { decided = true; put() }
    @Synchronized fun close() { closed = true }

    private fun put() {
        if (closed) return
        val keep = away && !decided
        write(if (keep) before else lost, keep)
    }
}
