package io.github.meiyongai.toki.hook

import org.junit.Test

class ClockPanelSettingsTest {
    @Test fun clockFollowsCurrentPanel() {
        check(clockAllowed(false) { error("Normal mode should ignore the clean setting") })
        check(!clockAllowed(true) { false })
        check(clockAllowed(true) { true })
        check(clockAllowed(false) { false })
    }

}
