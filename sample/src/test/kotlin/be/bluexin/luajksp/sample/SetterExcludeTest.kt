package be.bluexin.luajksp.sample

import be.bluexin.luajksp.annotations.LuajExclude
import be.bluexin.luajksp.annotations.LuajExpose
import be.bluexin.luajksp.sample.access.toLua
import kotlin.test.*
import kotlin.test.Test

class SetterExcludeTest {

    @BeforeTest
    fun reset() = LuaJTest.resetContexts()

    @Test
    fun `reading a property with excluded setter is ok`() {
        val test = SetterExcludedHolder("hello")

        LuaJTest.runTestScript(
            "assert_equals(\"hello\", _t.text, \"text\")",
            test.toLua()
        ).executionErrorAsFailure()
    }

    @Test
    fun `writing a property with excluded setter is nok`() {
        val test = SetterExcludedHolder("hello")

        val result = LuaJTest.runTestScript("_t.text = \"nope\"", test.toLua())
        assertIs<ScriptResult.Failure>(result)
        assertContains(result.errorMessage, "Cannot set text on ${SetterExcludedHolder::class.simpleName}")
        assertEquals("hello", test.text)
    }

    @LuajExpose
    data class SetterExcludedHolder(
        @set:LuajExclude var text: String,
    )
}

class GetterExcludeTest {

    @BeforeTest
    fun reset() = LuaJTest.resetContexts()

    @Test
    fun `reading a property with excluded getter is nok`() {
        val test = GetterExcludedHolder("hello")

        val result = LuaJTest.runTestScript("local _ = _t.text", test.toLua())
        assertIs<ScriptResult.Failure>(result)
        assertContains(result.errorMessage, "Cannot get text on ${GetterExcludedHolder::class.simpleName}")
    }

    @Test
    fun `writing a property with excluded getter is ok`() {
        val test = GetterExcludedHolder("hello")

        LuaJTest.runTestScript("_t.text = \"changed\"", test.toLua()).executionErrorAsFailure()
        assertEquals("changed", test.text)
    }

    @LuajExpose
    data class GetterExcludedHolder(
        @get:LuajExclude var text: String,
    )
}
