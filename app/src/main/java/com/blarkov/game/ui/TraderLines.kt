package com.blarkov.game.ui

import com.blarkov.game.core.Trader

/** What each trader says, in the voice of docs/ART_BIBLE.md 11: dry, short, never a joke. Two sentences at most. */
object TraderLines {
    /** All of a task's objectives on one line for its docket: "Bring 3 Bandages, bring 1 Field medkit". */
    fun objectiveLine(texts: List<String>): String = texts.mapIndexed { i, t -> if (i == 0) t else t.replaceFirstChar { it.lowercase() } }.joinToString(", ")

    private fun pick(salt: Int, vararg l: String) = l[Math.floorMod(salt, l.size)]

    /** [salt] only decides which of the lines is said, so the same screen says the same thing twice. */
    fun greeting(t: Trader, level: Int, raids: Int, lostLast: Boolean = false, rescued: Boolean = false): String =
      if (lostLast && rescued && raids > 0) afterRescue(t) else if (lostLast && raids > 0) afterLoss(t, level + raids) else when (t.id) {
        "gravik" -> if (raids == 0) "Steel and powder. You pay, I do not ask." else pick(level + raids, "Still in one piece. Good for the books.", "Powder is dry. Prices are not.", "Something for the work, or something for the trade.")
        "mira" -> if (raids == 0) "If it is bleeding, I have something for it." else pick(level + raids, "Sit down a moment. Then buy something.", "You are walking straight. That is a start.", "Linen, steel, cloth. Take what you need.")
        else -> if (raids == 0) "I buy. I sell. I forget." else pick(level + raids, "Everything is for sale, including this conversation.", "Bring me what you cannot carry home.", "Keys, mostly. Somebody is always locked out.")
    }

    /** The first raid was lost and Gravik went in for the kit: the kit is back, and each says what they think of that. */
    private fun afterRescue(t: Trader): String = when (t.id) {
        "gravik" -> "I went in for it once. Once."
        "mira" -> "Gravik fetched your kit. Do not make him do it twice."
        else -> "Your gear came back without you. Remarkable."
    }

    /** The raid before was lost: nobody pretends otherwise, and nobody gloats. */
    private fun afterLoss(t: Trader, salt: Int): String = when (t.id) {
        "gravik" -> pick(salt, "Back, and lighter. It happens.", "You came back. Not everyone does.")
        "mira" -> pick(salt, "You lost it all, I heard. Sit.", "Nothing on you but the cold. Sit down.")
        else -> pick(salt, "Lean times. I have seen them.", "The marsh keeps what it takes.")
    }

    fun bought(t: Trader, name: String): String = when (t.id) {
        "gravik" -> "$name. Mind the pump." .takeIf { name.contains("Rook") } ?: "$name. It is yours, and so is what it does."
        "mira" -> "$name. Use it before you need it."
        else -> "$name. I never saw you."
    }

    fun sold(t: Trader, count: Int): String = when (t.id) {
        "gravik" -> if (count > 1) "Count it. I did." else "Fair. It will find a hand."
        "mira" -> if (count > 1) "That will keep a few people on their feet." else "Thank you. It will be used."
        else -> if (count > 1) "Done. I will not remember where it came from." else "Done."
    }

    fun refused(t: Trader): String = "${t.name} does not buy that."

    fun tooDear(t: Trader, short: Int): String = when (t.id) {
        "gravik" -> "Not enough marks. Come back with ${"%,d".format(java.util.Locale.ROOT, short)} more."
        else -> "Not enough marks: ${"%,d".format(java.util.Locale.ROOT, short)} more."
    }

    fun locked(level: Int): String = "At level $level"

    fun noTasks(t: Trader): String = when (t.id) {
        "gravik" -> "Nothing for you today."
        "mira" -> "Nothing today. Go and stay alive."
        else -> "Nothing for you today."
    }
}
