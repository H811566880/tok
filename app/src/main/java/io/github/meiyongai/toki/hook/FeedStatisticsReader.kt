package io.github.meiyongai.toki.hook

import java.lang.reflect.Method

/** Reads only the post's raw long counters. Formatting and UI binding stay outside this reader. */
internal class FeedStatisticsReader(loader: ClassLoader) {
    private val awemeType = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme")
    private val statisticsGetter = awemeType.getMethod("getStatistics")
    private val statisticsType = statisticsGetter.returnType
    private val getters: Map<Counter, Method> = Counter.entries.associateWith { counter ->
        statisticsType.getMethod(counter.getter).also { getter ->
            check(getter.parameterCount == 0 && getter.returnType == java.lang.Long.TYPE) {
                "${counter.getter} must be a primitive Long getter"
            }
        }
    }

    fun read(aweme: Any, counter: Counter): Long? {
        require(awemeType.isInstance(aweme)) { "Expected Aweme model" }
        val statistics = statisticsGetter.invoke(aweme) ?: return null
        return (getters.getValue(counter).invoke(statistics) as Number).toLong().coerceAtLeast(0L)
    }

    enum class Counter(val getter: String) {
        LIKES("getDiggCount"), COMMENTS("getCommentCount"), FAVORITES("getCollectCount"), SHARES("getShareCount")
    }
}
