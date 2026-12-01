package io.github.meiyongai.toki.hook

/** Exact independent Inbox contract. Unknown metadata never enables installation. */
internal object StreakHostSupport {
    fun mainTarget(packageName: String, processName: String): Boolean =
        packageName == "com.zhiliaoapp.musically" && processName == packageName

    fun supports(packageName: String, processName: String, versionName: String?): Boolean =
        mainTarget(packageName, processName) && versionName == "48.0.2"
}
