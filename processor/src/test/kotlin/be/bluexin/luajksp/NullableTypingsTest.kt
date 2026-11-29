package be.bluexin.luajksp

import com.tschuchort.compiletesting.KotlinCompilation
import com.tschuchort.compiletesting.SourceFile
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

@OptIn(ExperimentalCompilerApi::class)
class NullableTypingsTest : LKSymbolProcessorTest() {

    @Test
    fun `typescript typings reflect nullability`() {
        val result = compile(
            SourceFile.kotlin(
                "Holder.kt", """
                import be.bluexin.luajksp.annotations.LuajExpose

                @LuajExpose
                class Item

                @LuajExpose
                class Holder(var name: String?, var item: Item?, var plain: Item) {
                    fun find(id: String): Item? = null
                    fun maybe(arg: String?): String = ""
                    fun items(): List<Item?> = emptyList()
                    fun callback(): (() -> Unit)? = null
                    fun fns(): List<(() -> Unit)?> = emptyList()
                }
            """
            )
        )
        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        val ts = assertNotNull(result.typings("Holder")[GeneratedTypings.TYPESCRIPT])
        assertContains(ts, "name: string | null;")
        assertContains(ts, "item: Item | null;")
        assertContains(ts, "plain: Item;")
        assertContains(ts, "find(id: string): Item | null;")
        assertContains(ts, "maybe(arg: string | null): string;")
        assertContains(ts, "items(): (Item | null)[];")
        assertContains(ts, "callback(): ((this: void) => void) | null;")
        assertContains(ts, "fns(): (((this: void) => void) | null)[];")
    }
}
