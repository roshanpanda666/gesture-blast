package dev.gestureblast.core

enum class VolumeKey(val letter: Char, val word: String) {
    UP('U', "up"),
    DOWN('D', "down"),
}

/** A sequence of volume presses. Written as letters, for example "UDU". */
data class Pattern(val steps: List<VolumeKey>) {
    val size get() = steps.size

    operator fun plus(key: VolumeKey) = Pattern(steps + key)

    fun dropLast() = Pattern(steps.dropLast(1))

    /** True for an equal pattern too. */
    fun startsWith(other: Pattern) = size >= other.size && steps.subList(0, other.size) == other.steps

    /** For screen readers and messages: "up, down, up". */
    val spoken get() = steps.joinToString { it.word }

    override fun toString() = steps.joinToString("") { it.letter.toString() }

    companion object {
        val EMPTY = Pattern(emptyList())

        /** Null if [text] holds anything but U and D. */
        fun parse(text: String): Pattern? =
            Pattern(text.map { c -> VolumeKey.entries.find { it.letter == c } ?: return null })
    }
}
