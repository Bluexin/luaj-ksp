package be.bluexin.luajksp.sample

import be.bluexin.luajksp.annotations.LuajExpose
import be.bluexin.luajksp.annotations.LuajLib

/**
 * A sample library exposing constants (read-only properties) next to a function, used to test property
 * support in [LuajLib].
 */
@LuajLib(name = "consts")
object ConstantsApi {
    /** An int constant. */
    @LuajExpose
    val answer: Int = 42

    @LuajExpose
    val greeting: String = "hello"

    @LuajExpose
    val ratio: Double = 0.5

    @LuajExpose
    val enabled: Boolean = true

    /** Not annotated, so must not be visible from Lua. */
    val hidden: Int = 1

    /** Computed on every access. */
    @LuajExpose
    val counter: Int get() = ++calls

    private var calls = 0

    @LuajExpose
    fun twice(value: Int): Int = value * 2
}
