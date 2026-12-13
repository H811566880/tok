package io.github.meiyongai.toki.hook

internal data class QuadrantSettings(val enabled: Boolean = false, val slots: String = "NNNNONCN") {
    fun slot(x: Float, y: Float, width: Int, height: Int): Int {
        if (!enabled || x !in 0f..<width.toFloat() || y !in 0f..<height.toFloat()) return -1
        val n = when (slots.length) { 8 -> 2; 18 -> 3; else -> return -1 }
        return ((y * n / height).toInt() * n + (x * n / width).toInt()) * 2
    }
}
