package io.github.meiyongai.toki.hook

/** Convert a real DEX descriptor to the runtime binary name without inventing Java identifiers. */
internal object HostClassNames {
    fun binaryName(descriptor: String): String {
        require(descriptor.length > 2 && descriptor.first() == 'L' && descriptor.last() == ';' &&
            descriptor.indexOf(';') == descriptor.lastIndex) { "Invalid DEX descriptor: $descriptor" }
        return descriptor.substring(1, descriptor.lastIndex).replace('/', '.')
    }

    fun load(loader: ClassLoader, descriptor: String): Class<*> =
        Class.forName(binaryName(descriptor), false, loader)
}
