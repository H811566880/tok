package io.github.meiyongai.toki.hook

/** 原版 Lvc 16..19；实例共享四分支的线程范围，不读写任何宿主设置。 */
internal class DmTranslationPolicy(private val readBoolean: (String) -> Boolean) {
    private val bindingScope = ThreadLocal.withInitial<Boolean?> { false }

    fun gate(proceed: () -> Any?): Any? =
        if (readBoolean(ENABLED)) true else proceed()

    fun self(proceed: () -> Any?): Any? =
        if (readBoolean(ENABLED) && !readBoolean(RECEIVED_ONLY) && bindingScope.get() == true)
            false else proceed()

    fun bind(proceed: () -> Any?): Any? {
        val previous = bindingScope.get() ?: false
        bindingScope.set(true)
        return try {
            proceed()
        } finally {
            bindingScope.set(previous)
        }
    }

    companion object {
        const val ENABLED = "dm_translate_enabled"
        const val RECEIVED_ONLY = "dm_translate_received_only"
    }
}
