package io.github.meiyongai.toki.hook

/** The zero-argument duration wrapper delegates to the per-post duration method. */
internal data class ProgressClockAbi(
    val current: String, val panel: String, val position: String,
    val duration: String, val postDuration: String,
    val activePlayer: String = "LLLLLLZ"
) {
    companion object {
        fun forIdentity(identity: String?): ProgressClockAbi? = when (identity) {
            HostSymbols.HOST_4802_IDENTITY -> ProgressClockAbi("LLJJIJI", "LJJJ", "LJIL", "Hp", "LLLIL")
            HostSymbols.HOST_4804_IDENTITY -> ProgressClockAbi("LLJJIJI", "LJJIJ", "LJIJJ", "zp", "LLLIILIL")
            HostSymbols.HOST_4813_IDENTITY -> ProgressClockAbi("LLJJ", "LJJIJIIJI", "LJIL", "Dp", "LLLILZJ")
            HostSymbols.HOST_4821_IDENTITY -> ProgressClockAbi("LJ", "LJJIZ", "LJIJJ", "wp", "LLLILZLLLI")
            HostSymbols.HOST_4823_IDENTITY, HostSymbols.HOST_4824_IDENTITY ->
                ProgressClockAbi("LJ", "LJJIZ", "LJIJJ", "Dp", "LLLILZLLLI")
            HostSymbols.HOST_4833_IDENTITY ->
                ProgressClockAbi("LIZLLL", "LJJIJIL", "LJJ", "lp", "LLLJIL", "LLLLLZL")
            else -> null
        }
    }
}
