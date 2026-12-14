package io.github.meiyongai.toki.hook

import org.jf.dexlib2.iface.ClassDef
import org.jf.dexlib2.iface.Method
import org.jf.dexlib2.iface.instruction.ReferenceInstruction
import org.jf.dexlib2.iface.reference.MethodReference
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

class ProgressTimeSettingsDexContractTest {
    @Test fun clockAndSettings4802() = verify("48.0.2", HostSymbols.HOST_4802_IDENTITY)
    @Test fun clockAndSettings4804() = verify("48.0.4", HostSymbols.HOST_4804_IDENTITY)
    @Test fun clockAndSettings4813() = verify("48.1.3", HostSymbols.HOST_4813_IDENTITY)
    @Test fun clockAndSettings4821() = verify("48.2.1", HostSymbols.HOST_4821_IDENTITY)
    @Test fun clockAndSettings4823() = verify("48.2.3", HostSymbols.HOST_4823_IDENTITY)
    @Test fun clockAndSettings4824() = verify("48.2.4", HostSymbols.HOST_4824_IDENTITY)

    private fun verify(version: String, identity: String) {
        assertTrue(HostSymbols.isSupportedHost(identity))
        val abi = checkNotNull(ProgressClockAbi.forIdentity(identity))
        if (System.getenv("TOKI_VERIFY_${version.replace(".", "")}") != "1") return
        val apk = Path.of("../validation/feed/tiktok-global-$version.apk")
        assertTrue("Missing $apk", Files.isRegularFile(apk))
        val paths = listOf(apk.toAbsolutePath().toString())
        assertEquals(version, identity, HostDexIndex.identity(paths))
        val rules = HostSymbols.selectRules(HostSymbols.finalRulesForIdentity(identity),
            setOf(HostSymbol.SEEK_CONTROLLER, HostSymbol.SEEK_BAR))
        val symbols = HostDexIndex.scan(paths, rules)
        fun owner(symbol: HostSymbol): String {
            val name = checkNotNull(symbols.getProperty(symbol.name)) { "$version $symbol: $symbols" }
            return "L${name.replace('.', '/')};"
        }
        val controller = owner(HostSymbol.SEEK_CONTROLLER)
        val bar = owner(HostSymbol.SEEK_BAR)
        val feed = "Lcom/ss/android/ugc/aweme/feed"
        val model = "$feed/model"
        val post = "$model/Aweme;"
        val video = "$model/Video;"
        val player = "$feed/controller/PlayerController;"
        val active = "$feed/controller/I18nPlayerController;"
        val panel = "$feed/panel/BaseListFragmentPanel;"
        val list = "$feed/panel/IBaseListFragmentPanel;"
        val fragment = "Landroidx/fragment/app/Fragment;"
        val settings = "Lcom/ss/android/ugc/aweme/setting/ui/SettingContainerActivity;"
        val missing = mutableSetOf(controller, bar, post, video, player, active, panel, fragment, settings)
        // Keep only descriptors between visits. ClassDef retains the entire DEX backing array.
        var seekType: String? = null
        HostDexIndex.visit(paths) { cls ->
            if (!missing.remove(cls.type)) return@visit
            when (cls.type) {
                controller -> {
                    cls.field("LLJLL", post)
                    for (type in listOf(list, bar, "Landroid/view/ViewGroup;")) {
                        assertEquals("$controller field $type", 1, cls.instanceFields.count { it.type == type })
                    }
                }
                bar -> seekType = cls.method("getMutableSeekBar()").returnType
                post -> {
                    cls.method("getAid()Ljava/lang/String;")
                    cls.method("getVideo()$video")
                    cls.method("getPhotoModeImageInfo()$model/PhotoModeImageInfo;")
                    cls.method("getIsTikTokStory()Z")
                    cls.method("getIsStoryToNormal()Z")
                    cls.method("getStory()$model/story/Story;")
                    cls.method("getUserStory()$model/story/UserStory;")
                }
                video -> cls.method("getDuration()I")
                panel -> cls.field("LLLLLLZ", active)
                active -> assertEquals(player, cls.superclass)
                player -> {
                    cls.method("onAttach(Landroid/app/Activity;$fragment)V")
                    cls.method("onPlayProgressChange(Ljava/lang/String;JJ)V")
                    cls.method("getCurrentPosition()J")
                    cls.method("${abi.current}()$post")
                    cls.method("${abi.panel}()$list")
                    val position = cls.method("${abi.position}()J")
                    val duration = cls.method("${abi.postDuration}($post)J")
                    // Several other no-arg methods return long, including a buffering timestamp.
                    position.requiresCall("$player->${abi.current}()$post")
                    position.requiresCall("->getCurrentPosition()J")
                    duration.requiresCall("$player->${abi.current}()$post")
                    duration.requiresCall("->getDuration()J")
                    cls.method("${abi.duration}()J").requiresCall(duration.toString())
                }
                fragment -> {
                    cls.method("getView()Landroid/view/View;")
                    cls.method("isResumed()Z")
                    cls.method("isVisible()Z")
                }
                settings -> cls.method("onCreate(Landroid/os/Bundle;)V", requirePublic = false)
            }
        }
        assertTrue("$version missing $missing", missing.isEmpty())
        val visited = mutableSetOf<String>()
        var type = checkNotNull(seekType)
        while (type !in setOf("Landroid/widget/SeekBar;", "Landroid/widget/AbsSeekBar;")) {
            check(visited.add(type)) { "Cyclic seek hierarchy: $visited" }
            var parent: String? = null
            HostDexIndex.visit(paths) { if (it.type == type) parent = it.superclass }
            type = checkNotNull(parent) { "$version missing AbsSeekBar ancestor of $seekType at $type" }
        }
    }

    private fun ClassDef.field(name: String, descriptor: String) {
        assertEquals("$type->$name", descriptor, instanceFields.singleOrNull { it.name == name }?.type)
    }

    private fun ClassDef.method(signature: String, requirePublic: Boolean = true): Method = checkNotNull(
        methods.singleOrNull { method ->
            val actual = method.toString().substringAfter("->")
            (if (signature.endsWith(')')) actual.substringBefore(')') + ")" == signature else actual == signature) &&
                method.accessFlags and 8 == 0 && (!requirePublic || method.accessFlags and 1 != 0) && method.implementation != null
        }
    ) { "$type missing concrete instance method $signature" }

    private fun Method.requiresCall(suffix: String) {
        assertTrue("$this missing call to $suffix", checkNotNull(implementation).instructions.any {
            val ref = (it as? ReferenceInstruction)?.reference
            ref is MethodReference && ref.toString().endsWith(suffix)
        })
    }
}
