package be.bluexin.luajksp

import be.bluexin.luajksp.annotations.*
import com.google.devtools.ksp.KspExperimental
import com.google.devtools.ksp.getAllSuperTypes
import com.google.devtools.ksp.getAnnotationsByType
import com.google.devtools.ksp.symbol.*
import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.MemberName.Companion.member
import com.squareup.kotlinpoet.asClassName
import com.squareup.kotlinpoet.ksp.toClassName
import java.util.*

@OptIn(KspExperimental::class)
internal val KSAnnotated.expose: LuajExpose? get() = getAnnotationsByType(LuajExpose::class).singleOrNull()

@OptIn(KspExperimental::class)
internal val KSAnnotated.exposeExternal: LuajExposeExternal? get() = getAnnotationsByType(LuajExposeExternal::class).singleOrNull()

@OptIn(KspExperimental::class)
internal val KSAnnotated.lib: LuajLib? get() = getAnnotationsByType(LuajLib::class).singleOrNull()

@OptIn(KspExperimental::class)
internal val KSAnnotated.exclude: LuajExclude? get() = getAnnotationsByType(LuajExclude::class).singleOrNull()

internal val KSDeclaration.accessClassName get() = ClassName(
    (packageName.asString().takeIf(String::isNotEmpty)?.let { "$it." }).orEmpty() + "access",
    simpleName.getShortName() + "Access"
)

internal val LuaUserdataClassName = ClassName("org.luaj.vm2", "LuaUserdata")
internal val LuaValueClassName = LuaUserdataClassName.peerClass("LuaValue")
internal val LuaValueOfName = LuaValueClassName.member("valueOf")
internal val LuaVarargsOfName = LuaValueClassName.member("varargsOf")
internal val LuaTableOfName = LuaValueClassName.member("tableOf")
internal val LuaFunctionClassName = LuaUserdataClassName.peerClass("LuaFunction")
internal val LuaVarargsClassName = LuaUserdataClassName.peerClass("Varargs")
internal val LuaTableClassName = LuaUserdataClassName.peerClass("LuaTable")
internal val LuaErrorClassName = LuaUserdataClassName.peerClass("LuaError")
internal val ZeroArgFunctionName = ClassName("org.luaj.vm2.lib", "ZeroArgFunction")
internal val OneArgFunctionName = ZeroArgFunctionName.peerClass("OneArgFunction")
internal val TwoArgFunctionName = ZeroArgFunctionName.peerClass("TwoArgFunction")
internal val ThreeArgFunctionName = ZeroArgFunctionName.peerClass("ThreeArgFunction")
internal val VarArgFunctionName = ZeroArgFunctionName.peerClass("VarArgFunction")
internal val KotlinIterableName = ClassName("kotlin.collections", "Iterable")
internal val KotlinMapName = ClassName("kotlin.collections", "Map")
internal val KotlinMutableMapName = ClassName("kotlin.collections", "MutableMap")
internal val MapAccessClassName = ClassName("be.bluexin.luajksp.annotations", "MapAccess")

/**
 * Unlike [List]/[Iterable], a property or parameter can be typed directly as `Map<K, V>` - in which
 * case its declaration *is* [KotlinMapName], and won't show up in its own [getAllSuperTypes]. So Map
 * detection must check both the declaration itself and its supertypes (for custom Map implementations).
 */
internal fun KSClassDeclaration.isMapType(): Boolean =
    toClassName() == KotlinMapName || getAllSuperTypes().any { it.toClassName() == KotlinMapName }

/**
 * Same caveat as [isMapType]: a directly `MutableMap<K, V>`-typed declaration won't show up in its
 * own supertypes either.
 *
 * The Map/MutableMap convention this backs: values received *from* Lua (function parameters, property
 * setters) are always a disconnected copy built fresh from whatever the caller passed, so they must be
 * typed as read-only [Map] - typing them [MutableMap] would dishonestly imply mutations are observed
 * by the caller. Conversely, values exposed *to* Lua (property getters, return types) are always
 * backed by a live [MapAccess] wrapper, which only makes sense over a genuinely mutable collection -
 * so those must be typed [MutableMap]. This is enforced at KSP time in [be.bluexin.luajksp.generators.LuaFunctionMapping].
 */
internal fun KSClassDeclaration.isMutableMapType(): Boolean =
    toClassName() == KotlinMutableMapName || getAllSuperTypes().any { it.toClassName() == KotlinMutableMapName }

internal val LKExposedName = LKExposed::class.asClassName()
internal val BeforeSetName = BeforeSet::class.asClassName()
internal val AfterSetName = AfterSet::class.asClassName()

internal sealed interface ExposedData {
    val simpleName: String
    val docString: String?
    val parentDeclaration: KSDeclaration?
    val source: KSNode

    fun mergeWith(other: ExposedData): ExposedData =
        throw UnsupportedOperationException("Cannot merge $this with $other")
}

internal sealed interface ExposedPropertyLike: ExposedData {
    val hasGetter: Boolean
    val hasSetter: Boolean
    val type: KSTypeReference

    /**
     * Whether the value is computed on each access (no backing field), as opposed to a stored value.
     * Used by libs, which snapshot stored values when loaded but must keep computed ones live.
     */
    val isComputed: Boolean

    data class FromKSProperty(
        private val property: KSPropertyDeclaration
    ) : ExposedPropertyLike {
        override val hasGetter
            get() = property.getter?.let {
                Modifier.PRIVATE !in it.modifiers && it.exclude == null
            } ?: false
        override val hasSetter
            get() = property.setter?.let {
                Modifier.PRIVATE !in it.modifiers && it.exclude == null
            } ?: false
        override val isComputed get() = !property.hasBackingField
        override val simpleName get() = property.simpleName.asString()
        override val type get() = property.type
        override val parentDeclaration get() = property.parentDeclaration
        override val docString get() = property.docString
        override val source get() = property
    }

    @Suppress("DataClassPrivateConstructor")
    data class FromKSFunctions private constructor(
        override val simpleName: String,
        override val type: KSTypeReference,
        private var getter: KSFunctionDeclaration?,
        private var setter: KSFunctionDeclaration?,
    ) : ExposedPropertyLike {
        override val hasGetter get() = getter != null
        override val hasSetter get() = setter != null
        override val isComputed get() = true
        override val parentDeclaration get() = getter?.parentDeclaration ?: setter?.parentDeclaration
        override val docString
            get() = listOfNotNull(
                getter?.docString?.let { "Getter: ${it.trim()}" },
                setter?.docString?.let { "Setter: ${it.trim()}" }
            ).joinToString("\n").replace('@', '-')
        override val source get() = getter ?: setter!!

        override fun mergeWith(other: ExposedData): FromKSFunctions {
            require(other is FromKSFunctions) { "Cannot merge $this with $other" }
            require(simpleName == other.simpleName) { "Name mismatch merging $this with $other" }
            require(type.resolve() == other.type.resolve()) { "Type mismatch merging $this with $other" }

            if (getter == null) {
                require(other.getter != null && other.setter == null) { "Getter/Setter mismatch merging $this with $other" }
                getter = other.getter
            } else if (setter == null) {
                require(other.setter != null && other.getter == null) { "Getter/Setter mismatch merging $this with $other" }
                setter = other.setter
            } else error("Cannot merge already complete $this")

            return this
        }

        companion object {
            private val String.toPropName: String?
                get() = when {
                    startsWith("get") -> substringAfter("get").replaceFirstChar { it.lowercase(Locale.getDefault()) }
                    startsWith("set") -> substringAfter("set").replaceFirstChar { it.lowercase(Locale.getDefault()) }
                    else -> null
                }

            fun fromGetter(getter: KSFunctionDeclaration): FromKSFunctions? {
                if (getter.parameters.isNotEmpty()) return null
                val propName = getter.simpleName.asString().toPropName ?: return null
                return FromKSFunctions(
                    simpleName = propName,
                    type = getter.returnType ?: error("Unable to resolve return type of $getter"),
                    getter = getter,
                    setter = null
                )
            }

            fun fromSetter(setter: KSFunctionDeclaration): FromKSFunctions? {
                val propName = setter.simpleName.asString().toPropName ?: return null
                val param = setter.parameters.singleOrNull() ?: return null
                return FromKSFunctions(
                    simpleName = propName,
                    type = param.type,
                    getter = null,
                    setter = setter
                )
            }

            fun fromFunction(fn: KSFunctionDeclaration): FromKSFunctions? = when (fn.origin) {
                Origin.JAVA_LIB, Origin.JAVA -> fromGetter(fn) ?: fromSetter(fn)
                else -> null
            }
        }
    }
}

internal data class ExposedFunction(
    val declaration: KSFunctionDeclaration
): ExposedData {
    override val simpleName get() = declaration.simpleName.asString()
    override val docString get() = declaration.docString
    override val parentDeclaration get() = declaration.parentDeclaration
    override val source get() = declaration
}
