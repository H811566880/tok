package io.github.meiyongai.toki.model

import io.github.meiyongai.toki.R

/** 隐藏开关的原有三个目录；透明度区域与目录独立。 */
enum class LayoutGroup(val title: Int) {
    TOP(R.string.layout_top), BOTTOM(R.string.layout_bottom), SIDE(R.string.layout_side);

    val opacityKey = "layout_opacity_" + name.lowercase(java.util.Locale.ROOT)
    val opacityEnabledKey = "${opacityKey}_enabled"
}

/**
 * 页面控件的配置与展示目录，不保存宿主混淆类名或资源编号。
 * @param group 所属区域。
 * @param title 本地化名称。
 * @param tag 原生导航标识；非导航控件为 null。
 * Callers: ConfigSchema、LayoutCleanupSection、LayoutCleanupHook。
 */
enum class LayoutElement(val group: LayoutGroup, val title: Int, val tag: String? = null) {
    TOP_SEARCH(LayoutGroup.TOP, R.string.layout_search, "search"),
    TOP_LIVE(LayoutGroup.TOP, R.string.layout_live, "live"),
    TOP_FRIENDS(LayoutGroup.TOP, R.string.layout_friends, "FRIENDS_FEED"),
    TOP_EXPLORE(LayoutGroup.TOP, R.string.layout_explore, "homepage_explore"),
    TOP_FOLLOWING(LayoutGroup.TOP, R.string.layout_following, "Following"),
    TOP_SHOP(LayoutGroup.TOP, R.string.layout_shop, "Shop"),
    TOP_FOR_YOU(LayoutGroup.TOP, R.string.layout_for_you, "For You"),
    TOP_NEARBY(LayoutGroup.TOP, R.string.layout_nearby, "Nearby"),
    TOP_STEM(LayoutGroup.TOP, R.string.layout_stem, "Stem"),
    TOP_SERIES(LayoutGroup.TOP, R.string.layout_series, "Drama"),
    BOTTOM_HOME(LayoutGroup.BOTTOM, R.string.layout_home, "HOME"),
    BOTTOM_FRIENDS(LayoutGroup.BOTTOM, R.string.layout_friends, "FRIENDS_TAB"),
    BOTTOM_SHOP(LayoutGroup.BOTTOM, R.string.layout_shop, "SHOP_MALL"),
    BOTTOM_CREATE(LayoutGroup.BOTTOM, R.string.layout_create, "PUBLISH"),
    BOTTOM_INBOX(LayoutGroup.BOTTOM, R.string.layout_inbox, "NOTIFICATION"),
    BOTTOM_PROFILE(LayoutGroup.BOTTOM, R.string.layout_profile, "USER"),
    BOTTOM_DISCOVER(LayoutGroup.BOTTOM, R.string.layout_discover, "DISCOVER"),
    BOTTOM_EXPLORE(LayoutGroup.BOTTOM, R.string.layout_explore, "homepage_explore"),
    AVATAR(LayoutGroup.SIDE, R.string.layout_avatar),
    FOLLOW(LayoutGroup.SIDE, R.string.layout_follow),
    LIKE(LayoutGroup.SIDE, R.string.layout_like),
    COMMENT(LayoutGroup.SIDE, R.string.layout_comment),
    FAVORITE(LayoutGroup.SIDE, R.string.layout_favorite),
    SHARE(LayoutGroup.SIDE, R.string.layout_share),
    MUSIC(LayoutGroup.SIDE, R.string.layout_music),
    AUTHOR(LayoutGroup.SIDE, R.string.layout_author),
    DESCRIPTION(LayoutGroup.SIDE, R.string.layout_description),
    MUSIC_TITLE(LayoutGroup.SIDE, R.string.layout_music_title),
    TAGS(LayoutGroup.SIDE, R.string.layout_tags),
    EFFECT_TAGS(LayoutGroup.SIDE, R.string.layout_effect_tags),
    SEARCH_LABEL(LayoutGroup.SIDE, R.string.layout_search_label),
    AUTO_SCROLL_STOP(LayoutGroup.SIDE, R.string.layout_auto_scroll_stop),
    TAKO(LayoutGroup.SIDE, R.string.layout_tako),
    REWARDS(LayoutGroup.SIDE, R.string.layout_rewards),
    QUICK_COMMENT(LayoutGroup.SIDE, R.string.layout_quick_comment),
    PLAYLIST(LayoutGroup.SIDE, R.string.layout_playlist),
    CREATION_BUTTONS(LayoutGroup.SIDE, R.string.layout_creation_buttons),
    LIVE_NOTICE(LayoutGroup.SIDE, R.string.layout_live_notice),
    LANDSCAPE(LayoutGroup.SIDE, R.string.layout_landscape),
    PHOTO_INDICATORS(LayoutGroup.SIDE, R.string.layout_photo_indicators),
    QUICK_MESSAGE(LayoutGroup.SIDE, R.string.layout_quick_message),
    USER_CARD(LayoutGroup.SIDE, R.string.layout_user_card),
    SURVEY(LayoutGroup.SIDE, R.string.layout_survey),
    AD_CARDS(LayoutGroup.SIDE, R.string.layout_ad_cards),
    BOTTOM_BANNERS(LayoutGroup.SIDE, R.string.layout_bottom_banners),
    ACTIVITIES(LayoutGroup.SIDE, R.string.layout_activities);

    /** Hide folders stay unchanged; nickname and description share independent metadata opacity. */
    val opacityRegion: LayoutOpacityRegion get() = when (this) {
        TOP_SEARCH, TOP_LIVE, TOP_FRIENDS, TOP_EXPLORE, TOP_FOLLOWING, TOP_SHOP,
        TOP_FOR_YOU, TOP_NEARBY, TOP_STEM, TOP_SERIES -> LayoutOpacityRegion.TOP
        BOTTOM_HOME, BOTTOM_FRIENDS, BOTTOM_SHOP, BOTTOM_CREATE, BOTTOM_INBOX,
        BOTTOM_PROFILE, BOTTOM_DISCOVER, BOTTOM_EXPLORE -> LayoutOpacityRegion.BOTTOM
        AUTHOR, DESCRIPTION -> LayoutOpacityRegion.LEFT
        MUSIC_TITLE, TAGS, EFFECT_TAGS, SEARCH_LABEL,
        AVATAR, FOLLOW, LIKE, COMMENT, FAVORITE, SHARE, MUSIC,
        AUTO_SCROLL_STOP, TAKO, REWARDS, QUICK_COMMENT, PLAYLIST, CREATION_BUTTONS,
        LIVE_NOTICE, LANDSCAPE, PHOTO_INDICATORS, QUICK_MESSAGE, USER_CARD, SURVEY,
        AD_CARDS, BOTTOM_BANNERS, ACTIVITIES -> LayoutOpacityRegion.RIGHT
    }

    val key: String = "layout_hide_" + name.lowercase(java.util.Locale.ROOT)

    companion object {
        /**
         * 将宿主工具栏的业务标识映射到现有净化开关。
         * @param tag 宿主工具栏 getTag 返回的稳定业务标识。
         * @return 对应开关；未列入目录的入口返回 null。
         * Callers: LayoutCleanupHook.init 工具栏绑定回调、LayoutComponentSelectorTest。
         */
        fun toolbar(tag: String): LayoutElement? = when (tag) {
            "tako" -> TAKO
            "coin" -> REWARDS
            "special_event" -> ACTIVITIES
            "dm_notice" -> QUICK_MESSAGE
            "publish", "story", "story_camera" -> CREATION_BUTTONS
            else -> navigation(LayoutGroup.TOP, tag)
        }

        /** @param group 区域。@param tag 宿主语义标识。@return 对应控件或 null。Callers: LayoutCleanupHook。 */
        fun navigation(group: LayoutGroup, tag: String): LayoutElement? =
            entries.singleOrNull { it.group == group && it.tag == tag } ?:
                if (group == LayoutGroup.TOP && tag.equals("live", ignoreCase = true)) TOP_LIVE else null
    }
}

/** Internal semantic routes only: original TOP/BOTTOM, shared metadata and video global. */
enum class LayoutOpacityRegion(val title: Int, val opacityKey: String, val opacityEnabledKey: String) {
    TOP(R.string.layout_top, "layout_opacity_top", "layout_opacity_top_enabled"),
    BOTTOM(R.string.layout_bottom, "layout_opacity_bottom", "layout_opacity_bottom_enabled"),
    LEFT(R.string.layout_left, "publish_metadata_opacity", "layout_opacity_left_enabled"),
    RIGHT(R.string.layout_right, "layout_opacity_right", "layout_opacity_right_enabled");

    fun percent(snapshot: io.github.meiyongai.toki.provider.ConfigSnapshot?): Int = when (this) {
        LEFT -> snapshot?.string(opacityKey, "100")?.toInt() ?: 100
        RIGHT -> 100 // Retired independent RIGHT keys are archive-only.
        TOP, BOTTOM -> if (snapshot?.boolean(opacityEnabledKey) == true)
            checkNotNull(snapshot.string(opacityKey, "100")).toInt() else 100
    }

    /** Metadata is independent; only native RIGHT controls follow the released SIDE global keys. */
    fun factor(snapshot: io.github.meiyongai.toki.provider.ConfigSnapshot?): Float =
        percent(snapshot) / 100f * if (this == RIGHT) globalPercent(snapshot) / 100f else 1f

    companion object {
        fun globalPercent(snapshot: io.github.meiyongai.toki.provider.ConfigSnapshot?): Int =
            if (snapshot?.boolean(LayoutGroup.SIDE.opacityEnabledKey) == true)
                checkNotNull(snapshot.string(LayoutGroup.SIDE.opacityKey, "100")).toInt() else 100

        fun forGroup(group: LayoutGroup): LayoutOpacityRegion = when (group) {
            LayoutGroup.TOP -> TOP
            LayoutGroup.BOTTOM -> BOTTOM
            LayoutGroup.SIDE -> RIGHT
        }
    }
}
