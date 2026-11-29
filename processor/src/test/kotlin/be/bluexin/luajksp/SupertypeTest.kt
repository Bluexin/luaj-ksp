package be.bluexin.luajksp

import com.tschuchort.compiletesting.KotlinCompilation
import com.tschuchort.compiletesting.SourceFile
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

@OptIn(ExperimentalCompilerApi::class)
class SupertypeTest : LKSymbolProcessorTest() {

    @Test
    fun `single exposed interface supertype is extended in typings`() {
        val result = compile(
            SourceFile.kotlin(
                "Holder.kt", """
                import be.bluexin.luajksp.annotations.LuajExpose

                @LuajExpose
                interface Base { fun hello(): String = "hi" }

                @LuajExpose
                class Child(var name: String) : Base
            """
            )
        )
        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)
        val ts = assertNotNull(result.typings("Child")[GeneratedTypings.TYPESCRIPT])
        assertContains(ts, "export interface Child extends Base {")
    }

    @Test
    fun `more than one exposed supertype is an error`() {
        val result = compile(
            SourceFile.kotlin(
                "Holder.kt", """
                import be.bluexin.luajksp.annotations.LuajExpose

                @LuajExpose
                interface A

                @LuajExpose
                interface B

                @LuajExpose
                class Child(var name: String) : A, B
            """
            )
        )
        assertEquals(KotlinCompilation.ExitCode.COMPILATION_ERROR, result.exitCode)
        assertContains(result.messages, "more than one directly exposed supertype")
    }
}
