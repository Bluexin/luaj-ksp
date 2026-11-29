package be.bluexin.luajksp

import com.tschuchort.compiletesting.KotlinCompilation
import com.tschuchort.compiletesting.SourceFile
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.luaj.vm2.LuaUserdata
import java.util.*
import kotlin.test.*

@OptIn(ExperimentalCompilerApi::class)
class SimpleGeneratorTest : LKSymbolProcessorTest() {

    @Test
    fun `test simple kotlin processing`() {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose

                    @LuajExpose
                    class KClass(var text: String)
                """
        )

        val result = compile(kotlinSource)

        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        // Diagnostics
        assertContains(result.messages, "Generating access.KClassAccess for KClass")

        // Load compiled classes and inspect generated code through reflection
        val kClazz = result.classLoader.loadClass("KClass")
        val accessClazz = result.classLoader.loadClass("access.KClassAccess")
        assertTrue(accessClazz.declaredMethods.any { it.name == "get" })
        assertTrue(accessClazz.declaredMethods.any { it.name == "set" })
        assertTrue(LuaUserdata::class.java.isAssignableFrom(accessClazz))
    }

    @Test
    fun `test simple kotlin processing with package`() {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    package pkg

                    import be.bluexin.luajksp.annotations.LuajExpose

                    @LuajExpose
                    class KClass(var text: String)
                """
        )

        val result = compile(kotlinSource)

        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        // Diagnostics
        assertContains(result.messages, "Generating pkg.access.KClassAccess for KClass")

        // Load compiled classes and inspect generated code through reflection
        val kClazz = result.classLoader.loadClass("pkg.KClass")
        val accessClazz = result.classLoader.loadClass("pkg.access.KClassAccess")
        assertTrue(accessClazz.declaredMethods.any { it.name == "get" })
        assertTrue(accessClazz.declaredMethods.any { it.name == "set" })
        assertTrue(LuaUserdata::class.java.isAssignableFrom(accessClazz))

        val typings = result.typings("KClass")
        assertContains(typings, GeneratedTypings.TYPESCRIPT)
        assertContains(typings, GeneratedTypings.LUA)
    }

    @Test
    fun `test simple kotlin processing with mapped package`() {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    package legacy.pkg

                    import be.bluexin.luajksp.annotations.LuajExpose

                    @LuajExpose
                    class KClass(var text: String)
                """
        )

        val result = compile(kotlinSource)

        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        // Diagnostics
        assertContains(result.messages, "Generating legacy.pkg.access.KClassAccess for KClass")

        // Load compiled classes and inspect generated code through reflection
        val kClazz = result.classLoader.loadClass("legacy.pkg.KClass")
        val accessClazz = result.classLoader.loadClass("legacy.pkg.access.KClassAccess")
        assertTrue(accessClazz.declaredMethods.any { it.name == "get" })
        assertTrue(accessClazz.declaredMethods.any { it.name == "set" })
        assertTrue(LuaUserdata::class.java.isAssignableFrom(accessClazz))

        val typings = result.typings("legacy/KClass")
        assertContains(typings, GeneratedTypings.TYPESCRIPT)
        assertContains(typings, GeneratedTypings.LUA)
    }

    @Test
    fun `test reference to typealias processing`() {
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose
                    import be.bluexin.luajksp.annotations.LuajExposeExternal

                    @LuajExposeExternal("getMostSignificantBits", "getLeastSignificantBits")
                    typealias ExposedUUID = java.util.UUID

                    @LuajExpose
                    class KClass(var uuid: ExposedUUID)
                """
        )

        val result = compile(kotlinSource)

        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        // Diagnostics
        assertContains(result.messages, "Generating access.KClassAccess for KClass")

        val uuid = UUID.randomUUID()
        val instance = result.instance("KClass", uuid)
        val access = result.instance("access.KClassAccess", instance)

        assertIs<LuaUserdata>(access)
        val foundUuidAccess = access.get("uuid")
        assertIs<LuaUserdata>(foundUuidAccess)
        assertEquals(uuid.toString(), foundUuidAccess.tojstring())
        assertEquals(uuid.leastSignificantBits.toDouble(), foundUuidAccess.get("leastSignificantBits").checkdouble())
        assertEquals(uuid.mostSignificantBits.toDouble(), foundUuidAccess.get("mostSignificantBits").checkdouble())

        assertEquals("ExposedUUID", foundUuidAccess.typename())
    }

    @Test
    fun `test exposed type from lua is checked against domain class`() {
        // Regression test : LuaUserdata.checkuserdata(c) compares c against the wrapped *domain* instance's
        // class, not the Access wrapper's - so setting an exposed-typed property from Lua used to always
        // fail, and subtypes of an exposed interface could not be passed in.
        val kotlinSource = SourceFile.kotlin(
            "KClass.kt", """
                    import be.bluexin.luajksp.annotations.LuajExpose
                    import be.bluexin.luajksp.annotations.LuajExposeExternal

                    @LuajExpose
                    interface Shape { val name: String }

                    @LuajExpose
                    class Square(override val name: String) : Shape

                    @LuajExposeExternal("getMostSignificantBits", "getLeastSignificantBits")
                    typealias ExposedUUID = java.util.UUID

                    @LuajExpose
                    class KClass(var shape: Shape, var uuid: ExposedUUID)
                """
        )

        val result = compile(kotlinSource)

        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        val firstUuid = UUID.randomUUID()
        val instance = result.instance("KClass", result.instance("Square", "first"), firstUuid)
        val access = result.instance("access.KClassAccess", instance)
        assertIs<LuaUserdata>(access)

        // Subtype of the interface-typed property, wrapped in its own Access
        val square = result.instance("Square", "second")
        val squareAccess = result.instance("access.SquareAccess", square)
        assertIs<LuaUserdata>(squareAccess)
        access.set("shape", squareAccess)
        assertSame(square, result.classLoader.loadClass("KClass").getMethod("getShape").invoke(instance))

        // Typealias'd external type
        val newUuid = UUID.randomUUID()
        val uuidAccess = result.instance("access.ExposedUUIDAccess", newUuid)
        assertIs<LuaUserdata>(uuidAccess)
        access.set("uuid", uuidAccess)
        assertEquals(newUuid, result.classLoader.loadClass("KClass").getMethod("getUuid").invoke(instance))
    }

    @Test
    fun `test simple java processing`() {
        val javaSource = SourceFile.java(
            "JClass.java", """
                    import be.bluexin.luajksp.annotations.LuajExpose;
                    
                    @LuajExpose
                    public class JClass {
                        private String text;
                        private int truth;
                        
                        public String getText() {
                            return text;
                        }
                        
                        public void setText(String text) {
                            this.text = text;
                        }       
                        
                        public int getTruth() {
                            return truth;
                        }
                        
                        public void setTruth(int truth) {
                            this.truth = truth;
                        }
                    }
                """
        )

        val result = compile(javaSource)

        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)

        // Diagnostics
        assertContains(result.messages, "Generating access.JClassAccess for JClass")

        // Load compiled classes and inspect generated code through reflection
        val kClazz = result.classLoader.loadClass("JClass")
        val accessClazz = result.classLoader.loadClass("access.JClassAccess")
        assertTrue(accessClazz.declaredMethods.any { it.name == "get" })
        assertTrue(accessClazz.declaredMethods.any { it.name == "set" })
        assertTrue(LuaUserdata::class.java.isAssignableFrom(accessClazz))
    }
}
