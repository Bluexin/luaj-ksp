package be.bluexin.luajksp

import com.tschuchort.compiletesting.JvmCompilationResult
import com.tschuchort.compiletesting.KotlinCompilation
import com.tschuchort.compiletesting.SourceFile
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import org.luaj.vm2.*
import org.luaj.vm2.LuaValue.tableOf
import org.luaj.vm2.LuaValue.valueOf
import org.luaj.vm2.lib.OneArgFunction
import org.luaj.vm2.lib.ThreeArgFunction
import org.luaj.vm2.lib.VarArgFunction
import org.luaj.vm2.lib.jse.CoerceJavaToLua
import kotlin.reflect.KProperty1
import kotlin.reflect.full.declaredMemberProperties
import kotlin.test.*

@OptIn(ExperimentalCompilerApi::class)
class BuiltInTypesTest : LKSymbolProcessorTest() {

    fun `set up simple type test`(
        kType: String,
        expectedTsType: String,
        expectedLuaType: String
    ): JvmCompilationResult {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose

                    @LuajExpose
                    class KClass(var cb: $kType)
                """
        )

        val result = compile(kotlinSource)

        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        // Diagnostics
        assertContains(result.messages, "Generating access.KClassAccess for KClass")

        assertDoesNotThrow {
            result.classLoader.loadClass("access.KClassAccess")
        }

        val typings = result.typings("KClass")

        val tsTyping = typings[GeneratedTypings.TYPESCRIPT]
        assertNotNull(tsTyping)
        assertContains(tsTyping, "cb: $expectedTsType")

        val luaTyping = typings[GeneratedTypings.LUA]
        assertNotNull(luaTyping)
        assertContains(luaTyping, "--- @field cb $expectedLuaType")

        return result
    }

    @Test
    fun `process Int type`() {
        val result = `set up simple type test`("Int", "number", "number")

        val data = result.instance("KClass", 42)
        val access = result.instance("access.KClassAccess", data)

        assertIs<LuaUserdata>(access)

        val cb = assertDoesNotThrow {
            access.get("cb")
        }

        assertTrue(cb.isint())
        assertEquals(42, cb.checkint())
        assertIs<LuaInteger>(cb)

        assertDoesNotThrow {
            access.set("cb", CoerceJavaToLua.coerce(23))
        }

        @Suppress("UNCHECKED_CAST")
        val f = data::class.declaredMemberProperties.singleOrNull() as KProperty1<Any, Int>?
        assertNotNull(f)
        assertEquals(23, f(data))
    }

    @Test
    fun `process Long type`() {
        val result = `set up simple type test`("Long", "number", "number")

        val data = result.instance("KClass", 420_000_000_000L)
        val access = result.instance("access.KClassAccess", data)

        assertIs<LuaUserdata>(access)

        val cb = assertDoesNotThrow {
            access.get("cb")
        }

        assertTrue(cb.islong())
        assertEquals(420_000_000_000L, cb.checklong())
        assertIs<LuaDouble>(cb)

        assertDoesNotThrow {
            access.set("cb", CoerceJavaToLua.coerce(23L.toDouble()))
        }

        @Suppress("UNCHECKED_CAST")
        val f = data::class.declaredMemberProperties.singleOrNull() as KProperty1<Any, Long>?
        assertNotNull(f)
        assertEquals(23L, f(data))
    }

    @Test
    fun `process Double type`() {
        val result = `set up simple type test`("Double", "number", "number")

        val data = result.instance("KClass", 42.5)
        val access = result.instance("access.KClassAccess", data)

        assertIs<LuaUserdata>(access)

        val cb = assertDoesNotThrow {
            access.get("cb")
        }

        assertTrue(cb.isnumber())
        assertEquals(42.5, cb.checkdouble())
        assertIs<LuaDouble>(cb)

        assertDoesNotThrow {
            access.set("cb", CoerceJavaToLua.coerce(23.5))
        }

        @Suppress("UNCHECKED_CAST")
        val f = data::class.declaredMemberProperties.singleOrNull() as KProperty1<Any, Double>?
        assertNotNull(f)
        assertEquals(23.5, f(data))
    }

    @Test
    fun `process Float type`() {
        val result = `set up simple type test`("Float", "number", "number")

        val data = result.instance("KClass", 42.5f)
        val access = result.instance("access.KClassAccess", data)

        assertIs<LuaUserdata>(access)

        val cb = assertDoesNotThrow {
            access.get("cb")
        }

        assertTrue(cb.isnumber())
        assertEquals(42.5f, cb.checkdouble().toFloat())
        assertIs<LuaDouble>(cb)

        assertDoesNotThrow {
            access.set("cb", CoerceJavaToLua.coerce(23.5f))
        }

        @Suppress("UNCHECKED_CAST")
        val f = data::class.declaredMemberProperties.singleOrNull() as KProperty1<Any, Float>?
        assertNotNull(f)
        assertEquals(23.5f, f(data))
    }

    @Test
    fun `process Boolean type`() {
        val result = `set up simple type test`("Boolean", "boolean", "boolean")

        val data = result.instance("KClass", false)
        val access = result.instance("access.KClassAccess", data)

        assertIs<LuaUserdata>(access)

        val cb = assertDoesNotThrow {
            access.get("cb")
        }

        assertTrue(cb.isboolean())
        assertEquals(false, cb.checkboolean())
        assertIs<LuaBoolean>(cb)

        assertDoesNotThrow {
            access.set("cb", CoerceJavaToLua.coerce(true))
        }

        @Suppress("UNCHECKED_CAST")
        val f = data::class.declaredMemberProperties.singleOrNull() as KProperty1<Any, Boolean>?
        assertNotNull(f)
        assertEquals(true, f(data))
    }

    @Test
    fun `process String type`() {
        val result = `set up simple type test`("String", "string", "string")

        val data = result.instance("KClass", "hello")
        val access = result.instance("access.KClassAccess", data)

        assertIs<LuaUserdata>(access)

        val cb = assertDoesNotThrow {
            access.get("cb")
        }

        assertTrue(cb.isstring())
        assertEquals("hello", cb.checkjstring())
        assertIs<LuaString>(cb)

        assertDoesNotThrow {
            access.set("cb", CoerceJavaToLua.coerce("world"))
        }

        @Suppress("UNCHECKED_CAST")
        val f = data::class.declaredMemberProperties.singleOrNull() as KProperty1<Any, String>?
        assertNotNull(f)
        assertEquals("world", f(data))
    }

    @Test
    fun `process Char type`() {
        val result = `set up simple type test`("Char", "string", "string")

        val data = result.instance("KClass", 'h')
        val access = result.instance("access.KClassAccess", data)

        assertIs<LuaUserdata>(access)

        val cb = assertDoesNotThrow {
            access.get("cb")
        }

        assertTrue(cb.isstring())
        assertEquals("h", cb.checkjstring())
        assertIs<LuaString>(cb)

        assertDoesNotThrow {
            access.set("cb", CoerceJavaToLua.coerce("w"))
        }

        @Suppress("UNCHECKED_CAST")
        val f = data::class.declaredMemberProperties.singleOrNull() as KProperty1<Any, Char>?
        assertNotNull(f)
        assertEquals('w', f(data))

        assertThrows<Exception> {
            access.set("cb", CoerceJavaToLua.coerce("too long"))
        }
    }

    @Test
    fun `process unit return type KFunction processing`() {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose

                    @LuajExpose
                    class KClass(var cb: (value: Double) -> Unit)
                """
        )

        val result = compile(kotlinSource)

        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        // Diagnostics
        assertContains(result.messages, "Generating access.KClassAccess for KClass")

        assertDoesNotThrow {
            result.classLoader.loadClass("access.KClassAccess")
        }

        class E : Exception()

        val data = result.instance("KClass", { _: Double -> throw E() })
        val access = result.instance("access.KClassAccess", data)

        assertIs<LuaUserdata>(access)

        val cb = assertDoesNotThrow {
            access.get("cb")
        }

        assertIs<OneArgFunction>(cb)

        assertThrows<E> { cb.call(valueOf(42.0)) }

        val typings = result.typings("KClass")

        val tsTyping = typings[GeneratedTypings.TYPESCRIPT]
        assertNotNull(tsTyping)
        assertContains(tsTyping, "cb: (this: void, value: number) => void")

        val luaTyping = typings[GeneratedTypings.LUA]
        assertNotNull(luaTyping)
        assertContains(luaTyping, "--- @field cb fun(value: number): void")
    }

    @Test
    fun `process nullable KFunction processing`() {
        // Regression test : a nullable function-typed property used to generate invalid Kotlin -
        // a nullable supertype on the generated wrapper class, and a direct (non-`?.invoke()`) call
        // on a nullable `ktFunction` field - because the wrapper classes were built from the
        // property's own (possibly nullable) KSType instead of its non-nullable equivalent.
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose

                    @LuajExpose
                    class KClass(var cb: ((value: Double) -> Boolean)?)
                """
        )

        val result = compile(kotlinSource)

        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        assertDoesNotThrow {
            result.classLoader.loadClass("access.KClassAccess")
        }

        // Starts out null : the Lua side should see nil, not a wrapper around nothing.
        val nullData = result.instance("KClass", null)
        val nullAccess = result.instance("access.KClassAccess", nullData)
        assertIs<LuaUserdata>(nullAccess)
        assertTrue(assertDoesNotThrow { nullAccess.get("cb") }.isnil())

        // A Kotlin-assigned lambda is readable and callable from Lua.
        val data = result.instance("KClass", { value: Double -> value > 10.0 })
        val access = result.instance("access.KClassAccess", data)
        assertIs<LuaUserdata>(access)

        val cb = assertDoesNotThrow { access.get("cb") }
        assertIs<OneArgFunction>(cb)
        assertEquals(LuaValue.TRUE, cb.call(valueOf(42.0)))
        assertEquals(LuaValue.FALSE, cb.call(valueOf(1.0)))

        // A Lua-assigned function is readable and callable from Kotlin.
        val luaCallback = mockk<LuaFunction> {
            every { isnil() } returns false
            every { checkfunction() } returns this
            every { this@mockk.invoke(any<Varargs>()) } returns valueOf(true)
        }
        assertDoesNotThrow { access.set("cb", luaCallback) }

        @Suppress("UNCHECKED_CAST")
        val f = data::class.declaredMemberProperties.singleOrNull() as KProperty1<Any, ((Double) -> Boolean)?>?
        assertNotNull(f)
        val wrapped = assertNotNull(f(data))
        assertTrue(wrapped(0.0))

        // Setting nil from Lua clears it back to null on the Kotlin side.
        assertDoesNotThrow { access.set("cb", LuaValue.NIL) }
        assertNull(f(data))
    }

    @Test
    fun `process high arity KFunction processing`() {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose

                    @LuajExpose
                    class KClass(var cb: (one: Int, two: Int, Int, four: Int) -> Int)
                """
        )

        val result = compile(kotlinSource)

        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        // Diagnostics
        assertContains(result.messages, "Generating access.KClassAccess for KClass")

        assertDoesNotThrow {
            result.classLoader.loadClass("access.KClassAccess")
        }

        val data = result.instance("KClass", { _: Int, _: Int, _: Int, _: Int -> 0 })
        val access = result.instance("access.KClassAccess", data)

        assertIs<LuaUserdata>(access)
        val cb = assertDoesNotThrow {
            access.get("cb")
        }

        assertIs<VarArgFunction>(cb)

        val args = slot<Varargs>()
        val callback = mockk<LuaFunction> {
            every { checkfunction() } returns this
            every { this@mockk.invoke(capture(args)) } returns valueOf(42)
        }

        assertDoesNotThrow {
            access.set("cb", callback)
        }

        val cbProp = data::class.declaredMemberProperties.singleOrNull()
        assertNotNull(cbProp)
        assertIs<KProperty1<Any, *>>(cbProp) // Just to make compiler happy, this has no value
        val wrappedCb = cbProp(data)
        assertIs<(Int, Int, Int, Int) -> Int>(wrappedCb) // will only check for Function4
        val res = wrappedCb(1, 2, 3, 4)
        assertIs<Int>(res)
        assertEquals(42, res)

        assertTrue(args.isCaptured)
        val captured = args.captured
        assertEquals(4, captured.narg())
        assertEquals(1, captured.arg1().checkint())
        assertEquals(2, captured.arg(2).checkint())
        assertEquals(3, captured.arg(3).checkint())
        assertEquals(4, captured.arg(4).checkint())

        assertEquals("KClass", access.typename())

        val typings = result.typings("KClass")

        val tsTyping = typings[GeneratedTypings.TYPESCRIPT]
        assertNotNull(tsTyping)
        assertContains(tsTyping, "cb: (this: void, one: number, two: number, arg2: number, four: number) => number")

        val luaTyping = typings[GeneratedTypings.LUA]
        assertNotNull(luaTyping)
        assertContains(luaTyping, "--- @field cb fun(one: number, two: number, arg2: number, four: number): number")
    }

    @Test
    fun `process receiver KFunction processing`() {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose

                    @LuajExpose
                    data class KClass(var cb: KClass.(value: Int, Double) -> Boolean)
                """
        )

        val result = compile(kotlinSource)

        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        // Diagnostics
        assertContains(result.messages, "Generating access.KClassAccess for KClass")

        assertDoesNotThrow {
            result.classLoader.loadClass("access.KClassAccess")
        }

        val data = result.instance("KClass", { _: Any /* yes, hax */, _: Int, _: Double -> false })
        val access = result.instance("access.KClassAccess", data)

        assertIs<LuaUserdata>(access)
        val cb = assertDoesNotThrow {
            access.get("cb")
        }

        assertIs<ThreeArgFunction>(cb)

        val args = slot<Varargs>()
        val callback = mockk<LuaFunction> {
            every { checkfunction() } returns this
            every { this@mockk.invoke(capture(args)) } returns LuaValue.TRUE
        }

        assertDoesNotThrow {
            access.set("cb", callback)
        }

        val cbProp = data::class.declaredMemberProperties.singleOrNull()
        assertNotNull(cbProp)
        assertIs<KProperty1<Any, *>>(cbProp) // Just to make compiler happy, this has no value
        val wrappedCb = cbProp(data)
        assertIs<Any.(Int, Double) -> Boolean>(wrappedCb) // will only check for Function2
        val res = wrappedCb(data, 42, 13.37)
        assertIs<Boolean>(res)
        assertTrue(res)

        assertTrue(args.isCaptured)
        val captured = args.captured
        assertEquals(3, captured.narg())
        assertEquals(access, captured.arg1())
        assertEquals(42, captured.arg(2).checkint())
        assertEquals(13.37, captured.arg(3).checkdouble())

        val data2 = result.instance("KClass", { _: Any /* yes, hax */, _: Int, _: Double -> false })

        args.clear()
        val res2 = wrappedCb(data2, 71, 84.3)
        assertIs<Boolean>(res2)
        assertTrue(res2)

        assertTrue(args.isCaptured)
        val captured2 = args.captured
        assertEquals(3, captured2.narg())
        assertNotEquals(access, captured2.arg1())
        assertEquals(71, captured2.arg(2).checkint())
        assertEquals(84.3, captured2.arg(3).checkdouble())

        assertEquals("KClass", access.typename())

        val typings = result.typings("KClass")

        val tsTyping = typings[GeneratedTypings.TYPESCRIPT]
        assertNotNull(tsTyping)
        assertContains(tsTyping, "cb: (this: KClass, value: number, arg1: number) => boolean")

        val luaTyping = typings[GeneratedTypings.LUA]
        assertNotNull(luaTyping)
        assertContains(luaTyping, "--- @field cb fun(self: KClass, value: number, arg1: number): boolean")
    }

    @Test
    fun `process iterable processing`() {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose

                    @LuajExpose
                    class KClass(val list: List<String>)
                """
        )

        val result = compile(kotlinSource)

        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        // Diagnostics
        assertContains(result.messages, "Generating access.KClassAccess for KClass")

        assertDoesNotThrow {
            result.classLoader.loadClass("access.KClassAccess")
        }

        val input = listOf("hello", "world")
        val data = result.instance("KClass", input)
        val access = result.instance("access.KClassAccess", data)

        assertIs<LuaUserdata>(access)

        val list = assertDoesNotThrow {
            access.get("list")
        }

        assertTrue(list.istable())

        input.forEachIndexed { index, s ->
            val v = list[index + 1]
            assertTrue(v.isstring(), "Unexpected type at index $index: ${v.typename()}")
            assertEquals(s, v.checkjstring(), "Unexpected value at index $index")
        }

        val typings = result.typings("KClass")

        val tsTyping = typings[GeneratedTypings.TYPESCRIPT]
        assertNotNull(tsTyping)
        assertContains(tsTyping, "list: string[]")

        val luaTyping = typings[GeneratedTypings.LUA]
        assertNotNull(luaTyping)
        assertContains(luaTyping, "--- @field list string[]")
    }

    @Test
    fun `process iterable processing for non final class that does not implement LKExposed logs warning`() {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose
                    
                    @LuajExpose
                    open class NonFinal

                    @LuajExpose
                    class KClass(val list: List<NonFinal>)
                """
        )

        val result = compile(kotlinSource)

        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        // Diagnostics
        assertContains(
            result.messages,
            "Exposing open type that does not implement be.bluexin.luajksp.annotations.LKExposed, this will not follow inheritance !"
        )

        val typings = result.typings("KClass")

        val tsTyping = typings[GeneratedTypings.TYPESCRIPT]
        assertNotNull(tsTyping)
        assertContains(tsTyping, "list: NonFinal[]")

        val luaTyping = typings[GeneratedTypings.LUA]
        assertNotNull(luaTyping)
        assertContains(luaTyping, "--- @field list NonFinal[]")
    }

    @Test
    fun `process iterable processing for non final class that implements LKExposed does not log warning`() {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose
                    import be.bluexin.luajksp.annotations.LKExposed
                    import org.luaj.vm2.LuaValue
                    
                    @LuajExpose(LuajExpose.IncludeType.OPT_IN)
                    open class NonFinal: LKExposed {
                        override fun toLua(): LuaValue = TODO()
                    }

                    @LuajExpose
                    class KClass(val list: List<NonFinal>)
                """
        )

        val result = compile(kotlinSource)

        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        // Diagnostics
        assertFalse("Exposing open type" in result.messages, "Expected to not find a warning in the logs")

        val typings = result.typings("KClass")
        val tsTyping = typings[GeneratedTypings.TYPESCRIPT]
        assertNotNull(tsTyping)
        assertContains(tsTyping, "list: NonFinal[]")
        val luaTyping = typings[GeneratedTypings.LUA]
        assertNotNull(luaTyping)
        assertContains(luaTyping, "--- @field list NonFinal[]")
    }

    @Test
    fun `process iterable processing as LKExposed does not log warning`() {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose
                    import be.bluexin.luajksp.annotations.LKExposed
                    import org.luaj.vm2.LuaValue

                    @LuajExpose
                    class KClass(val list: List<LKExposed>)
                """
        )

        val result = compile(kotlinSource)

        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        // Diagnostics
        assertFalse("Exposing open type" in result.messages, "Expected to not find a warning in the logs")

        val typings = result.typings("KClass")
        val tsTyping = typings[GeneratedTypings.TYPESCRIPT]
        assertNotNull(tsTyping)
        assertContains(tsTyping, "list: LKExposed[]")
        val luaTyping = typings[GeneratedTypings.LUA]
        assertNotNull(luaTyping)
        assertContains(luaTyping, "--- @field list LKExposed[]")
    }

    @Test
    fun `process mutable map is exposed as a live MapAccess`() {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose

                    @LuajExpose
                    class KClass(val map: MutableMap<String, Int>)
                """
        )

        val result = compile(kotlinSource)

        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        val typings = result.typings("KClass")
        val tsTyping = typings[GeneratedTypings.TYPESCRIPT]
        assertNotNull(tsTyping)
        assertContains(tsTyping, "map: Record<string, number>")
        val luaTyping = typings[GeneratedTypings.LUA]
        assertNotNull(luaTyping)
        assertContains(luaTyping, "--- @field map table<string, number>")

        val input = mutableMapOf("hello" to 1, "world" to 2)
        val data = result.instance("KClass", input)
        val access = result.instance("access.KClassAccess", data)

        assertIs<LuaUserdata>(access)

        val map = assertDoesNotThrow { access.get("map") }
        assertTrue(map.isuserdata())

        // native get
        input.forEach { (k, v) ->
            val got = map.get(valueOf(k))
            assertTrue(got.isint(), "Unexpected type for key $k: ${got.typename()}")
            assertEquals(v, got.checkint())
        }
        assertTrue(map.get(valueOf("missing")).isnil())

        // native size, via the # operator (len())
        assertEquals(2, map.len().checkint())

        // native set() mutates the live backing map - `input` is the exact same reference `data.map` holds
        map.set(valueOf("foo"), valueOf(3))
        assertEquals(3, input["foo"])
        assertEquals(3, map.len().checkint())

        // native delete, via assigning nil (matches how a real Lua table treats nil-assignment)
        map.set(valueOf("foo"), LuaValue.NIL)
        assertFalse(input.containsKey("foo"))
        assertEquals(2, map.len().checkint())

        // __pairs metamethod is set up so `pairs(t.map)` works natively - see the sample module's
        // script-level test for the full iteration protocol exercised end to end
        assertTrue(map.getmetatable().get(LuaValue.PAIRS).isfunction())
    }

    @Test
    fun `process assigning a table to a getter-only MutableMap property replaces its contents`() {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose

                    @LuajExpose
                    class KClass(val map: MutableMap<String, Int>)
                """
        )

        val result = compile(kotlinSource)
        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        val input = mutableMapOf("hello" to 1, "world" to 2)
        val data = result.instance("KClass", input)
        val access = result.instance("access.KClassAccess", data)
        assertIs<LuaUserdata>(access)

        val newTable = tableOf(arrayOf(valueOf("foo"), valueOf(3), valueOf("bar"), valueOf(4)), emptyArray())
        assertDoesNotThrow { access.set("map", newTable) }

        // The same backing map instance is cleared and repopulated in place - no reference swap.
        assertEquals(mapOf("foo" to 3, "bar" to 4), input)
    }

    @Test
    fun `process nullable MutableMap value type is unsupported`() {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose

                    @LuajExpose
                    class KClass(val map: MutableMap<String, Int?>)
                """
        )

        val result = compile(kotlinSource)

        assertNotEquals(KotlinCompilation.ExitCode.OK, result.exitCode)
        assertContains(result.messages, "Exposed MutableMap key and value types must be non-null")
    }

    @Test
    fun `process map received from Lua accepts a table literal or a MapAccess`() {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose

                    @LuajExpose
                    class Holder(val map: MutableMap<String, Int>)

                    @LuajExpose
                    class KClass {
                        fun sum(m: Map<String, Int>): Int = m.values.sum()
                    }
                """
        )

        val result = compile(kotlinSource)
        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        val data = result.instance("KClass")
        val access = result.instance("access.KClassAccess", data)
        assertIs<LuaUserdata>(access)
        val sumFn = access.get("sum")

        val table = tableOf(arrayOf(valueOf("a"), valueOf(1), valueOf("b"), valueOf(2)), emptyArray())
        assertEquals(3, sumFn.call(table).checkint())

        val holderData = result.instance("Holder", mutableMapOf("x" to 10, "y" to 20))
        val holderAccess = result.instance("access.HolderAccess", holderData)
        assertIs<LuaUserdata>(holderAccess)
        val mapAccess = holderAccess.get("map")
        assertEquals(30, sumFn.call(mapAccess).checkint())
    }

    @Test
    fun `process MutableMap received from Lua is unsupported`() {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose

                    @LuajExpose
                    class KClass {
                        fun foo(m: MutableMap<String, Int>) {}
                    }
                """
        )

        val result = compile(kotlinSource)

        assertNotEquals(KotlinCompilation.ExitCode.OK, result.exitCode)
        assertContains(result.messages, "Accepting a MutableMap from Lua is not supported")
    }

    @Test
    fun `process read-only Map exposed to Lua is unsupported`() {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose

                    @LuajExpose
                    class KClass(val map: Map<String, Int>)
                """
        )

        val result = compile(kotlinSource)

        assertNotEquals(KotlinCompilation.ExitCode.OK, result.exitCode)
        assertContains(result.messages, "Exposing a read-only Map to Lua is not supported")
    }

    @Test
    fun `process map of exposed values is handled`() {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose

                    @LuajExpose
                    class Value(val text: String)

                    @LuajExpose
                    class KClass(val map: MutableMap<String, Value>)
                """
        )

        val result = compile(kotlinSource)

        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        val typings = result.typings("KClass")
        val tsTyping = typings[GeneratedTypings.TYPESCRIPT]
        assertNotNull(tsTyping)
        assertContains(tsTyping, "map: Record<string, Value>")
        val luaTyping = typings[GeneratedTypings.LUA]
        assertNotNull(luaTyping)
        assertContains(luaTyping, "--- @field map table<string, Value>")

        val data = result.instance("KClass", mutableMapOf("a" to result.instance("Value", "hello")))
        val access = result.instance("access.KClassAccess", data)

        assertIs<LuaUserdata>(access)

        val map = assertDoesNotThrow { access.get("map") }
        assertTrue(map.isuserdata())

        val entry = map.get(valueOf("a"))
        assertIs<LuaUserdata>(entry)
        assertEquals("hello", entry.get("text").checkjstring())
    }

    @Test
    fun `process map with wildcard type arguments is unsupported`() {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose

                    @LuajExpose
                    class KClass(val map: MutableMap<*, *>)
                """
        )

        val result = compile(kotlinSource)

        assertNotEquals(KotlinCompilation.ExitCode.OK, result.exitCode)
        assertContains(result.messages, "Exposed MutableMap key and value types must be non-null")
    }

    @Test
    fun `process LKExposed is handled`() {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose
                    import be.bluexin.luajksp.annotations.LKExposed
                    import org.luaj.vm2.LuaValue

                    @LuajExpose
                    class KClass(val exposed: LKExposed)
                """
        )

        val result = compile(kotlinSource)

        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        // Diagnostics
        assertFalse("Exposing open type" in result.messages, "Expected to not find a warning in the logs")

        val typings = result.typings("KClass")
        val tsTyping = typings[GeneratedTypings.TYPESCRIPT]
        assertNotNull(tsTyping)
        assertContains(tsTyping, "exposed: LKExposed")
        val luaTyping = typings[GeneratedTypings.LUA]
        assertNotNull(luaTyping)
        assertContains(luaTyping, "--- @field exposed LKExposed")
    } // TODO : support default args ? support lib function ?

    @Test
    fun `process LKExposed implementation is handled`() {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose
                    import be.bluexin.luajksp.annotations.LKExposed
                    import org.luaj.vm2.LuaValue

                    @LuajExpose(LuajExpose.IncludeType.OPT_IN)
                    open class NonFinal: LKExposed {
                        override fun toLua(): LuaValue = TODO()
                    }

                    @LuajExpose
                    class KClass(val exposed: NonFinal)
                """
        )

        val result = compile(kotlinSource)

        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        // Diagnostics
        assertFalse("Exposing open type" in result.messages, "Expected to not find a warning in the logs")

        val typings = result.typings("KClass")
        val tsTyping = typings[GeneratedTypings.TYPESCRIPT]
        assertNotNull(tsTyping)
        assertContains(tsTyping, "exposed: NonFinal")
        val luaTyping = typings[GeneratedTypings.LUA]
        assertNotNull(luaTyping)
        assertContains(luaTyping, "--- @field exposed NonFinal")
    }

    @Test
    fun `process LuaValue is handled`() {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose
                    import be.bluexin.luajksp.annotations.LKExposed
                    import org.luaj.vm2.LuaValue

                    @LuajExpose
                    class KClass(var value: LuaValue)
                """
        )

        val result = compile(kotlinSource)

        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        // Diagnostics
        assertContains(result.messages, "Generating access.KClassAccess for KClass")

        val value = valueOf(42)
        val instance = result.instance("KClass", value)
        val access = result.instance("access.KClassAccess", instance)

        assertIs<LuaUserdata>(access)
        val foundValue = access.get("value")
        assertIs<LuaValue>(foundValue)
        assertTrue(foundValue.isnumber())
        assertEquals(42, foundValue.checkint())
        assertSame(value, foundValue)

        val newValue = valueOf("hello world")
        access.set("value", newValue)

        val newFoundValue = access.get("value")
        assertIs<LuaValue>(newFoundValue)
        assertTrue(newFoundValue.isstring())
        assertEquals("hello world", newFoundValue.checkjstring())
        assertSame(newValue, newFoundValue)

        val typings = result.typings("KClass")
        val tsTyping = typings[GeneratedTypings.TYPESCRIPT]
        assertNotNull(tsTyping)
        assertContains(tsTyping, "value: any")
        val luaTyping = typings[GeneratedTypings.LUA]
        assertNotNull(luaTyping)
        assertContains(luaTyping, "--- @field value any")
    }

    @Test
    fun `process LuaTable is handled`() {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose
                    import be.bluexin.luajksp.annotations.LKExposed
                    import org.luaj.vm2.LuaTable

                    @LuajExpose
                    class KClass(var value: LuaTable)
                """
        )

        val result = compile(kotlinSource)

        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        // Diagnostics
        assertContains(result.messages, "Generating access.KClassAccess for KClass")

        val value = tableOf(
            arrayOf(
                valueOf("hello"), valueOf("world"),
                valueOf("truth"), valueOf(42)
            )
        )
        val instance = result.instance("KClass", value)
        val access = result.instance("access.KClassAccess", instance)

        assertIs<LuaUserdata>(access)
        val foundValue = access.get("value")
        assertIs<LuaTable>(foundValue)
        assertEquals("world", foundValue["hello"].checkjstring())
        assertEquals(42, foundValue["truth"].checkint())
        assertSame(value, foundValue)

        val newValue = tableOf(arrayOf(valueOf("sweet"), valueOf("dreams")))
        access.set("value", newValue)

        val newFoundValue = access.get("value")
        assertIs<LuaTable>(newFoundValue)
        assertEquals("dreams", newFoundValue["sweet"].checkjstring())
        assertSame(newValue, newFoundValue)

        val typings = result.typings("KClass")
        val tsTyping = typings[GeneratedTypings.TYPESCRIPT]
        assertNotNull(tsTyping)
        assertContains(tsTyping, "value: Record<string, any>")
        val luaTyping = typings[GeneratedTypings.LUA]
        assertNotNull(luaTyping)
        assertContains(luaTyping, "--- @field value table")
    }

    @Test
    fun `process LuaFunction is handled`() {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose
                    import be.bluexin.luajksp.annotations.LKExposed
                    import org.luaj.vm2.LuaFunction

                    @LuajExpose
                    class KClass(var value: LuaFunction)
                """
        )

        val result = compile(kotlinSource)

        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        // Diagnostics
        assertContains(result.messages, "Generating access.KClassAccess for KClass")

        val value = object : LuaFunction() {}
        val instance = result.instance("KClass", value)
        val access = result.instance("access.KClassAccess", instance)

        assertIs<LuaUserdata>(access)
        val foundValue = access.get("value")
        assertIs<LuaFunction>(foundValue)
        assertSame(value, foundValue)

        val newValue = object : LuaFunction() {}
        access.set("value", newValue)

        val newFoundValue = access.get("value")
        assertIs<LuaFunction>(newFoundValue)
        assertSame(newValue, newFoundValue)

        val typings = result.typings("KClass")
        val tsTyping = typings[GeneratedTypings.TYPESCRIPT]
        assertNotNull(tsTyping)
        assertContains(tsTyping, "value: (...args: any[]) => any")
        val luaTyping = typings[GeneratedTypings.LUA]
        assertNotNull(luaTyping)
        assertContains(luaTyping, "--- @field value function")
    }
}