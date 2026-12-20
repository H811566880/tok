package io.github.meiyongai.toki.hook

import android.view.View
import android.widget.TextView
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Only DEX-proven names are accepted; never select an arbitrary one-argument method. */
internal object InteractionCountContract {
    data class Spec(val name: String, val className: String, val counter: String,
        val bindName: String = "U1", val erased: Boolean = true,
        val textAccessor: String, val textField: String? = null,
        val helperField: String? = textField)
    val specs = listOf(
        Spec("like", "com.ss.android.ugc.aweme.feed.assem.digg.VideoDiggAssem", "getDiggCount", textAccessor = "bs", textField = "LJFF"),
        Spec("comment", "com.ss.android.ugc.aweme.feed.assem.videocomment.VideoCommentAssem", "getCommentCount", textAccessor = "bs"),
        Spec("favorite", "com.ss.android.ugc.aweme.feed.favorite.VideoFavoriteAssem", "getCollectCount", textAccessor = "Yr", textField = "LJI"),
        Spec("share", "com.ss.android.ugc.aweme.feed.assem.share.VideoShareAssem", "getShareCount", textAccessor = "js", textField = "LJI")
    )
    /** Exact 48.0.4 mappings pinned to complete DEX owner/getter/field contracts. */
    val specs4804 = listOf(
        Spec("like", "com.ss.android.ugc.aweme.feed.assem.digg.VideoDiggAssem", "getDiggCount", "X1", true, "Xr", "LJFF"),
        Spec("comment", "com.ss.android.ugc.aweme.feed.assem.videocomment.VideoCommentAssem", "getCommentCount", "X1", true, "Xr"),
        Spec("favorite", "com.ss.android.ugc.aweme.feed.favorite.VideoFavoriteAssem", "getCollectCount", "X1", true, "Tr", "LJIIIZ"),
        Spec("share", "com.ss.android.ugc.aweme.feed.assem.share.VideoShareAssem", "getShareCount", "X1", true, "ps", "LJI")
    )


    /** Exact 48.2.1 owner/helper labels from the pinned DEX, with direct native TuxTextViews. */
    val specs4821 = listOf(
        Spec("like", "com.ss.android.ugc.aweme.feed.assem.digg.VideoDiggAssem", "getDiggCount", "X1", true, "Yt", "LJFF"),
        Spec("comment", "com.ss.android.ugc.aweme.feed.assem.videocomment.VideoCommentAssem", "getCommentCount", "X1", true, "Yt"),
        Spec("favorite", "com.ss.android.ugc.aweme.feed.favorite.VideoFavoriteAssem", "getCollectCount", "X1", true, "Ut", "LJI"),
        Spec("share", "com.ss.android.ugc.aweme.feed.assem.share.VideoShareAssem", "getShareCount", "X1", true, "hu", "LJI")
    )

    /** Exact 48.1.3 getters and helper fields, proven by the pinned DEX bodies. */
    val specs4813 = listOf(
        Spec("like", "com.ss.android.ugc.aweme.feed.assem.digg.VideoDiggAssem", "getDiggCount", "Y1", true, "et", "LJFF"),
        Spec("comment", "com.ss.android.ugc.aweme.feed.assem.videocomment.VideoCommentAssem", "getCommentCount", "Y1", true, "et"),
        Spec("favorite", "com.ss.android.ugc.aweme.feed.favorite.VideoFavoriteAssem", "getCollectCount", "Y1", true, "at", "LJI"),
        Spec("share", "com.ss.android.ugc.aweme.feed.assem.share.VideoShareAssem", "getShareCount", "Y1", true, "nt", "LJI")
    )

    /** 48.2.3 and 48.2.4 share the same four callbacks and label accessors. */
    val specs4823 = listOf(
        Spec("like", "com.ss.android.ugc.aweme.feed.assem.digg.VideoDiggAssem", "getDiggCount", "d2", true, "Nt"),
        Spec("comment", "com.ss.android.ugc.aweme.feed.assem.videocomment.VideoCommentAssem", "getCommentCount", "d2", true, "Nt"),
        Spec("favorite", "com.ss.android.ugc.aweme.feed.favorite.VideoFavoriteAssem", "getCollectCount", "d2", true, "Lt"),
        Spec("share", "com.ss.android.ugc.aweme.feed.assem.share.VideoShareAssem", "getShareCount", "d2", true, "au")
    )

    /** Exact 48.3.3 counters. Helper holders differ from the nested text-view slot. */
    val specs4833 = listOf(
        Spec("like", "com.ss.android.ugc.aweme.feed.assem.digg.VideoDiggAssem", "getDiggCount", "pu", false, "wu", "LJFF", "LLLIIIL"),
        Spec("comment", "com.ss.android.ugc.aweme.feed.assem.videocomment.VideoCommentAssem", "getCommentCount", "c2", true, "wu", "LLLIIII", null),
        Spec("favorite", "com.ss.android.ugc.aweme.feed.favorite.VideoFavoriteAssem", "getCollectCount", "pu", false, "vu", "LJI", "LLLI"),
        Spec("share", "com.ss.android.ugc.aweme.feed.assem.share.VideoShareAssem", "getShareCount", "pu", false, "Eu", "LJI", "LLLI")
    )

    /** Gestures need the bind callback even if a count label cannot be resolved. */
    fun specsForHost(identity: String?): List<Spec> = when (identity) {
        HostSymbols.HOST_4802_IDENTITY -> specs
        HostSymbols.HOST_4804_IDENTITY -> specs4804
        HostSymbols.HOST_4813_IDENTITY -> specs4813
        HostSymbols.HOST_4821_IDENTITY -> specs4821
        HostSymbols.HOST_4823_IDENTITY, HostSymbols.HOST_4824_IDENTITY -> specs4823
        HostSymbols.HOST_4833_IDENTITY -> specs4833
        else -> emptyList()
    }

    data class Resolved(val bind: Method, val root: Method, val text: Method, val field: Field?, val viewCreated: Method,
                        val holder: Field? = null) {
        fun label(owner: Any): TextView? {
            val value = holder?.get(owner) ?: text.invoke(owner) ?: return null
            return (if (field == null) value else field.get(value)) as? TextView
        }
    }
    fun method(type: Class<*>, name: String, vararg parameters: Class<*>): Method {
        var current: Class<*>? = type
        while (current != null) {
            val candidate = current.declaredMethods.singleOrNull {
                it.name == name && it.parameterTypes.contentEquals(parameters) && !Modifier.isStatic(it.modifiers)
            }
            if (candidate != null) return candidate.apply { isAccessible = true }
            current = current.superclass
        }
        throw NoSuchMethodException("${type.name}#$name${parameters.map { it.name }}")
    }
    fun resolve(type: Class<*>, params: Class<*>, spec: Spec): Resolved {
        // U1(Object) casts to VideoItemParams in all four 48.0.2 bodies; comment has NO Rr override.
        val bind = method(type, spec.bindName, if (spec.erased) Any::class.java else params)
        require(bind.returnType == Void.TYPE && !Modifier.isAbstract(bind.modifiers)) { "Invalid bind contract" }
        val root = listOf("bo", "getContainerView").firstNotNullOfOrNull { name ->
            try { method(type, name).takeIf { View::class.java.isAssignableFrom(it.returnType) && !Modifier.isAbstract(it.modifiers) } }
            catch (_: NoSuchMethodException) { null }
        } ?: throw NoSuchMethodException("${type.name}: bo/getContainerView():View")
        val text = method(type, spec.textAccessor)
        val field = spec.textField?.let { name ->
            text.returnType.getDeclaredField(name).apply {
                require(!Modifier.isStatic(modifiers) && TextView::class.java.isAssignableFrom(this.type)) { "Invalid count field" }
                isAccessible = true
            }
        }
        require(field != null || TextView::class.java.isAssignableFrom(text.returnType)) { "Invalid count accessor" }
        val created = method(type, "onViewCreated", View::class.java)
        require(created.returnType == Void.TYPE && !Modifier.isAbstract(created.modifiers)) { "Invalid view lifecycle contract" }
        return Resolved(bind, root, text, field, created)
    }

    /** Resolve the newer members strictly and never inspect private host fields. */
    fun resolve4804(type: Class<*>, params: Class<*>, spec: Spec): Resolved {
        require(spec in specs4804) { "Unknown 48.0.4 count spec" }
        fun ownerMethod(name: String, vararg args: Class<*>): Method = type.getDeclaredMethod(name, *args).apply {
            require(Modifier.isPublic(modifiers) && !Modifier.isStatic(modifiers) && !Modifier.isAbstract(modifiers)) {
                "Invalid public owner method: $name"
            }
        }
        val bind = ownerMethod("X1", Any::class.java)
        require(bind.returnType == Void.TYPE) { "Invalid erased bind return" }
        val typedBind = method(type, "Or", params)
        require(Modifier.isPublic(typedBind.modifiers) && typedBind.returnType == Void.TYPE &&
            !Modifier.isStatic(typedBind.modifiers) && !Modifier.isAbstract(typedBind.modifiers)) {
            "Missing public typed bind contract"
        }
        val root = ownerMethod("Un")
        require(root.returnType == View::class.java) { "Invalid root contract" }
        val text = ownerMethod(spec.textAccessor)
        val field = spec.textField?.let { name ->
            require(Modifier.isPublic(text.returnType.modifiers)) { "Count helper is not public" }
            val value = text.returnType.getDeclaredField(name)
            require(Modifier.isPublic(value.modifiers) && !Modifier.isStatic(value.modifiers) &&
                TextView::class.java.isAssignableFrom(value.type)) { "Invalid public count label field" }
            value
        }
        require(field != null || TextView::class.java.isAssignableFrom(text.returnType)) { "Invalid count label accessor" }
        val created = ownerMethod("onViewCreated", View::class.java)
        require(created.returnType == Void.TYPE) { "Invalid view lifecycle contract" }
        return Resolved(bind, root, text, field, created)
    }

    /** Public, concrete exact 48.2.1 owners and nested/native text labels from the pinned DEX. */
    fun resolve4821(loader: ClassLoader, type: Class<*>, params: Class<*>, spec: Spec): Resolved {
        require(spec in specs4821) { "Unknown 48.2.1 count spec" }
        require(loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams") == params)
        val slotBase = loader.loadClass("com.ss.android.ugc.feed.platform.cell.BaseCellSlotComponent")
        require(type.superclass == slotBase && !type.isInterface && !Modifier.isAbstract(type.modifiers)) {
            "Invalid 48.2.1 interaction component hierarchy"
        }
        fun exact(owner: Class<*>, name: String, result: Class<*>, vararg args: Class<*>): Method =
            owner.getDeclaredMethod(name, *args).apply {
                require(returnType == result && Modifier.isPublic(modifiers) && !Modifier.isStatic(modifiers) &&
                    !Modifier.isAbstract(modifiers) && !Modifier.isNative(modifiers)) { "Invalid exact 48.2.1 method: $this" }
            }
        val bind = exact(type, "X1", Void.TYPE, Any::class.java)
        if (spec.name == "like" || spec.name == "favorite") {
            exact(type, "Mt", Void.TYPE, params)
        }
        val root = exact(type, "Un", View::class.java)
        val text = type.getDeclaredMethod(spec.textAccessor).apply {
            require(Modifier.isPublic(modifiers) && !Modifier.isStatic(modifiers) &&
                !Modifier.isAbstract(modifiers) && !Modifier.isNative(modifiers)) { "Invalid 48.2.1 label accessor" }
        }
        val labelOwner: Class<*>
        val field: Field?
        if (spec.name == "comment") {
            require(TextView::class.java.isAssignableFrom(text.returnType)) { "Comment label is not a TextView" }
            labelOwner = type
            val ownerLabel = labelOwner.getDeclaredField("LLLFFI")
            require(ownerLabel.type == text.returnType && Modifier.isPublic(ownerLabel.modifiers) &&
                !Modifier.isStatic(ownerLabel.modifiers)) {
                "Comment accessor is not bound to its native label field"
            }
            field = null
        } else {
            val helperName = when (spec.name) {
                "like" -> "LLLI"
                "favorite", "share" -> "LLLF"
                else -> error("Unexpected 48.2.1 count component")
            }
            val helperField = type.getDeclaredField(helperName)
            require(Modifier.isPublic(helperField.modifiers) && !Modifier.isStatic(helperField.modifiers) &&
                text.returnType == helperField.type) {
                "Invalid 48.2.1 helper cache"
            }
            labelOwner = text.returnType
            field = labelOwner.getDeclaredField(requireNotNull(spec.textField))
        }
        require(Modifier.isPublic(labelOwner.modifiers)) { "Non-public 48.2.1 label owner" }
        field?.let { value ->
            require(Modifier.isPublic(value.modifiers) && !Modifier.isStatic(value.modifiers) &&
                TextView::class.java.isAssignableFrom(value.type)) { "Invalid 48.2.1 native count label field" }
        }
        val created = exact(type, "onViewCreated", Void.TYPE, View::class.java)
        return Resolved(bind, root, text, field, created)
    }

    /** Public, concrete exact 48.1.3 owners, helpers, labels and inherited typed bind. */
    fun resolve4813(loader: ClassLoader, type: Class<*>, params: Class<*>, spec: Spec): Resolved {
        require(spec in specs4813) { "Unknown 48.1.3 count spec" }
        require(params == loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams"))
        val base = loader.loadClass("com.ss.android.ugc.feed.platform.cell.BaseCellSlotComponent")
        val slot = loader.loadClass("com.bytedance.assem.arch.reused.ReusedUISlotAssem")
        val ui = loader.loadClass("com.bytedance.assem.arch.reused.ReusedUIAssem")
        require(type.superclass == base && base.superclass == slot && slot.superclass == ui) {
            "Invalid 48.1.3 count hierarchy"
        }
        fun exact(owner: Class<*>, name: String, result: Class<*>, vararg args: Class<*>): Method =
            owner.getDeclaredMethod(name, *args).apply {
                require(returnType == result && Modifier.isPublic(modifiers) &&
                    !Modifier.isStatic(modifiers) && !Modifier.isAbstract(modifiers) &&
                    !Modifier.isNative(modifiers)) { "Invalid exact count method: $this" }
            }
        fun labelField(owner: Class<*>, name: String, result: Class<*>): Field =
            owner.getDeclaredField(name).apply {
                require(this.type == result && Modifier.isPublic(modifiers) && !Modifier.isStatic(modifiers)) {
                    "Invalid exact count field: $this"
                }
            }
        val tux = loader.loadClass("com.bytedance.tux.input.TuxTextView")
        require(TextView::class.java.isAssignableFrom(tux) && Modifier.isPublic(tux.modifiers))
        val bind = exact(type, "Y1", Void.TYPE, Any::class.java)
        // Comment has no Ws override: its precise typed callback belongs to BaseCellSlotComponent.
        exact(if (spec.name == "comment") base else type, "Ws", Void.TYPE, params)
        val root = exact(type, "Yn", View::class.java)
        val created = exact(type, "onViewCreated", Void.TYPE, View::class.java)
        val helper = when (spec.name) {
            "like" -> loader.loadClass("X.07TZ")
            "favorite" -> loader.loadClass("X.07YG")
            "share" -> loader.loadClass("X.07ZF")
            else -> null
        }
        val text = exact(type, spec.textAccessor, helper ?: tux)
        val field = if (helper == null) {
            // et() reads this exact native comment label; LLLIIII is a different text view.
            labelField(type, "LLLFFI", tux)
            null
        } else {
            require(Modifier.isPublic(helper.modifiers)) { "Non-public 48.1.3 count helper" }
            labelField(type, if (spec.name == "like") "LLLI" else "LLLF", helper)
            labelField(helper, requireNotNull(spec.textField), tux)
        }
        return Resolved(bind, root, text, field, created)
    }

    /** Resolve the shared 48.2.3/48.2.4 contract from exact owner/method/label shapes. */
    fun resolve4823(loader: ClassLoader, params: Class<*>, spec: Spec): Resolved {
        require(spec in specs4823 && loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams") == params)
        val base = loader.loadClass("com.ss.android.ugc.feed.platform.cell.BaseCellSlotComponent")
        val type = loader.loadClass(spec.className)
        require(type.superclass == base && !type.isInterface && !Modifier.isAbstract(type.modifiers))
        val bind = type.getDeclaredMethod(spec.bindName, Any::class.java).apply {
            require(returnType == Void.TYPE && Modifier.isPublic(modifiers) && !Modifier.isStatic(modifiers) && !Modifier.isAbstract(modifiers))
        }
        val text = type.getDeclaredMethod(spec.textAccessor).apply {
            require(Modifier.isPublic(modifiers) && !Modifier.isStatic(modifiers) && !Modifier.isAbstract(modifiers))
        }
        val field = if (spec.name == "comment") {
            require(TextView::class.java.isAssignableFrom(text.returnType))
            null
        } else {
            require(!TextView::class.java.isAssignableFrom(text.returnType))
            val candidates = text.returnType.declaredFields.filter {
                !Modifier.isStatic(it.modifiers) && TextView::class.java.isAssignableFrom(it.type)
            }
            require(candidates.size == 1) { "48.2.3/48.2.4 count helper must expose one native text label" }
            candidates.single().apply { isAccessible = true }
        }
        require(field != null || TextView::class.java.isAssignableFrom(text.returnType))
        val root = method(type, "getContainerView").apply {
            require(View::class.java.isAssignableFrom(returnType))
        }
        val created = type.getDeclaredMethod("onViewCreated", View::class.java).apply {
            require(returnType == Void.TYPE && Modifier.isPublic(modifiers) && !Modifier.isStatic(modifiers))
        }
        return Resolved(bind.apply { isAccessible = true }, root, text.apply { isAccessible = true }, field,
            created.apply { isAccessible = true })
    }

    /** Resolve strict 48.3.3 native count view contracts from exact DEX-proven accessors. */
    fun resolve4833(loader: ClassLoader, params: Class<*>, spec: Spec): Resolved {
        require(spec in specs4833 && loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams") == params)
        val base = loader.loadClass("com.ss.android.ugc.feed.platform.cell.BaseCellSlotComponent")
        val slot = loader.loadClass("com.bytedance.assem.arch.reused.ReusedUISlotAssem")
        val ui = loader.loadClass("com.bytedance.assem.arch.reused.ReusedUIAssem")
        require(base.superclass == slot && slot.superclass == ui) { "Invalid 48.3.3 cell hierarchy" }
        val type = loader.loadClass(spec.className)
        require(type.superclass == base && !type.isInterface && !Modifier.isAbstract(type.modifiers))
        fun exact(owner: Class<*>, name: String, result: Class<*>, vararg args: Class<*>): Method =
            owner.getDeclaredMethod(name, *args).apply {
                require(returnType == result && !Modifier.isStatic(modifiers) && !Modifier.isAbstract(modifiers) &&
                    !Modifier.isNative(modifiers)) { "Invalid exact 48.3.3 method: $this" }
                isAccessible = true
            }
        val bind = method(type, spec.bindName, if (spec.erased) Any::class.java else params).apply {
            require(returnType == Void.TYPE && !Modifier.isAbstract(modifiers)) { "Invalid exact 48.3.3 bind callback" }
        }
        val root = method(type, "getContentView").apply {
            require(View::class.java.isAssignableFrom(returnType) && !Modifier.isStatic(modifiers) &&
                !Modifier.isAbstract(modifiers) && !Modifier.isNative(modifiers))
            isAccessible = true
        }
        val created = exact(type, "onViewCreated", Void.TYPE, View::class.java)
        val textType = loader.loadClass("com.bytedance.tux.input.TuxTextView")
        require(TextView::class.java.isAssignableFrom(textType))
        val expectedHelper = when (spec.name) {
            "like" -> loader.loadClass("X.09Kb")
            "favorite" -> loader.loadClass("X.09Qo")
            "share" -> loader.loadClass("X.09U9")
            else -> null
        }
        val text = exact(type, spec.textAccessor, expectedHelper ?: textType)
        val helperOwner = if (spec.helperField == null) null else type.getDeclaredField(spec.helperField).apply {
            require(!Modifier.isStatic(modifiers) && this.type.name == text.returnType.name) {
                "48.3.3 holder mismatch spec=${spec.name} field=$this accessor=${text.returnType.name}"
            }
            isAccessible = true
        }
        val fieldOwner = helperOwner?.let { expectedHelper } ?: text.returnType
        val fieldName = spec.textField
        val field = if (spec.name == "comment") null else if (fieldName == null) null else fieldOwner.getDeclaredField(fieldName).apply {
            require(TextView::class.java.isAssignableFrom(this.type) && !Modifier.isStatic(modifiers))
            isAccessible = true
        }
        require(field != null || TextView::class.java.isAssignableFrom(text.returnType))
        return Resolved(bind, root, text, field, created, helperOwner)
    }

    /** Prefer unchanged legacy/48.0.4 sets; accept newer generations only as complete strict sets. */
    fun resolveCompatible(loader: ClassLoader, params: Class<*>, identity: String? = HostSymbols.currentIdentity()): List<Pair<Spec, Resolved>> {
        if (HostSymbols.is4833(identity)) {
            return try { specs4833.map { spec -> spec to resolve4833(loader, params, spec) } }
            catch (_: Exception) { emptyList() }
            catch (_: LinkageError) { emptyList() }
        }
        // InteractionCountHook is installed before HostSymbols scans; this complete four-owner
        // ABI recognizes 48.2.3/48.2.4 without relying on the not-yet-set identity.
        val resolved4823 = try { specs4823.map { spec ->
            spec to resolve4823(loader, params, spec)
        } } catch (_: Exception) { null }
        catch (_: LinkageError) { null }
        if (resolved4823 != null) return resolved4823
        val resolved4833 = try { specs4833.map { spec ->
            spec to resolve4833(loader, params, spec)
        } } catch (_: Exception) { null }
        catch (_: LinkageError) { null }
        if (resolved4833 != null) return resolved4833
        try {
            return specs.map { spec -> spec to resolve(loader.loadClass(spec.className), params, spec) }
        } catch (_: Exception) {
        } catch (_: LinkageError) {
        }
        val resolved4821 = try {
            specs4821.map { spec ->
                spec to resolve4821(loader, loader.loadClass(spec.className), params, spec)
            }
        } catch (_: Exception) { null }
        catch (_: LinkageError) { null }
        if (resolved4821 != null) return resolved4821
        val completeNewShape = try {
            specs4804.all { spec ->
                val type = loader.loadClass(spec.className)
                type.getDeclaredMethod("X1", Any::class.java).returnType == Void.TYPE &&
                    type.getDeclaredMethod("Un").returnType == View::class.java &&
                    type.getDeclaredMethod(spec.textAccessor).returnType.let { returned ->
                        if (spec.textField == null) TextView::class.java.isAssignableFrom(returned)
                        else Modifier.isPublic(returned.modifiers) &&
                            TextView::class.java.isAssignableFrom(returned.getDeclaredField(spec.textField).type)
                    }
            }
        } catch (_: Exception) { false }
        catch (_: LinkageError) { false }
        if (completeNewShape) {
            return try { specs4804.map { spec -> spec to resolve4804(loader.loadClass(spec.className), params, spec) } }
            catch (_: Exception) { emptyList() }
            catch (_: LinkageError) { emptyList() }
        }
        val has4813Member = specs4813.any { spec ->
            try {
                loader.loadClass(spec.className).declaredMethods.any {
                    (it.name == "Y1" && it.parameterTypes.contentEquals(arrayOf(Any::class.java))) ||
                        (it.name == "Yn" && it.parameterCount == 0)
                }
            } catch (_: Exception) { false }
            catch (_: LinkageError) { false }
        }
        if (has4813Member) {
            return try { specs4813.map { spec -> spec to resolve4813(loader, loader.loadClass(spec.className), params, spec) } }
            catch (_: Exception) { emptyList() }
            catch (_: LinkageError) { emptyList() }
        }
        // Preserve old partial-variant behavior; never mix legacy and new members.
        return specs.mapNotNull { spec ->
            try { spec to resolve(loader.loadClass(spec.className), params, spec) }
            catch (_: Exception) { null }
            catch (_: LinkageError) { null }
        }
    }

    /** One missing component must not roll back already installed independent controls. */
    fun <T> independently(items: List<T>, install: (T) -> Unit, failed: (T, Throwable) -> Unit): Int {
        var installed = 0
        for (item in items) {
            try { install(item); installed++ }
            catch (error: Exception) { failed(item, error) }
            catch (error: LinkageError) { failed(item, error) }
        }
        return installed
    }
}
