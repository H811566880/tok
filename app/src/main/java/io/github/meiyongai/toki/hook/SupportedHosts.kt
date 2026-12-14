package io.github.meiyongai.toki.hook

/** 仅用于续火花。按完整 DEX 身份匹配项目支持清单中最近的三个版本。 */
internal object SupportedHosts {
    fun contains(identity: String?): Boolean = when (identity) {
        HostSymbols.HOST_4823_IDENTITY,
        HostSymbols.HOST_4813_IDENTITY,
        HostSymbols.HOST_4804_IDENTITY -> true
        else -> false
    }
}
