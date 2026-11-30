package be.bluexin.luajksp.sample

import be.bluexin.luajksp.sample.lib.ConstantsApiLib
import org.luaj.vm2.LuaValue
import kotlin.test.BeforeTest
import kotlin.test.Test

class LibPropertiesTest {

    @BeforeTest
    fun reset() = LuaJTest.resetContexts()

    private fun run(script: String) = LuaJTest.runTestScript(
        script.trimIndent(),
        LuaValue.NIL,
        libs = listOf(ConstantsApiLib(ConstantsApi))
    ).executionErrorAsFailure()

    @Test
    fun `exposed properties are installed as table fields`() = run(
        """
            assert_equals(42, consts.answer)
            assert_equals("hello", consts.greeting)
            assert_equals(0.5, consts.ratio)
            assert_equals(true, consts.enabled)
        """
    )

    @Test
    fun `properties without LuajExpose are not exposed`() = run(
        """
            assert_equals(nil, consts.hidden)
        """
    )

    @Test
    fun `properties and functions coexist`() = run(
        """
            assert_equals(84, consts.twice(consts.answer))
        """
    )

    @Test
    fun `properties with a custom getter are evaluated on each access`() = run(
        """
            local first = consts.counter
            assert_equals(first + 1, consts.counter)
            assert_equals(first + 2, consts.counter)
        """
    )

    @Test
    fun `stored properties are not affected by the computed metatable`() = run(
        """
            assert_equals(42, consts.answer)
            assert_equals(nil, consts.unknown)
        """
    )

    @Test
    fun `library is registered in package loaded`() = run(
        """
            assert_equals(42, package.loaded["consts"].answer)
        """
    )
}
