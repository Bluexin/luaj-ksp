package be.bluexin.luajksp.generators

import be.bluexin.luajksp.*
import be.bluexin.luajksp.annotations.LuajExpose
import be.bluexin.luajksp.annotations.LuajMapped
import com.google.devtools.ksp.KspExperimental
import com.google.devtools.ksp.getAllSuperTypes
import com.google.devtools.ksp.getAnnotationsByType
import com.google.devtools.ksp.isAnnotationPresent
import com.google.devtools.ksp.processing.CodeGenerator
import com.google.devtools.ksp.processing.Dependencies
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.symbol.*
import com.squareup.kotlinpoet.ksp.toClassName
import java.io.OutputStream

/**
 * @param name Short type name to import.
 * @param path Import path/prefix : for a generated type, the `dir`-relative path built by
 * [TypeScriptTypingGenerator.findDir] ; for a hand-written library type (a `@LuajMapped`'s explicit
 * `import` argument, e.g. `"support"`), the bare module name as it should be imported from the
 * *package root* - not from wherever this particular typing file happens to be generated under.
 * @param isLibraryImport Whether [path] names a hand-written library module (package-root-relative)
 * rather than another generated typing (co-located with this one under the packaged `generated/`
 * directory - see the `prepareNpmTypings` Gradle task in the consuming project). This affects how
 * many `../` segments are needed : a hand-written library file always sits one level *above* the
 * whole `generated/` tree, on top of however many `dir` subdirectories this typing itself is under.
 */
private data class Import(val name: String, val path: String, val isLibraryImport: Boolean = false)

/**
 * Generates minimal TypeScript declaration files (.d.ts) for use with TypeScriptToLua.
 * The goal is parity with the existing EmmyLua-ish typings, not full fidelity.
 */
@OptIn(KspExperimental::class)
internal class TypeScriptTypingGenerator(
    private val codeGenerator: CodeGenerator,
    private val logger: KSPLogger,
    private val packagePaths: Map<String, String>,
) {
    private fun findDir(targetPackageName: String): String = packagePaths
        .firstNotNullOfOrNull { (packageName, path) ->
            if (targetPackageName.startsWith(packageName)) "$path/" else null
        } ?: ""

    fun generate(
        forDeclaration: KSDeclaration,
        properties: Map<String, ExposedData>
    ) {
        val targetClassName = forDeclaration.simpleName.asString()
        val dir = findDir(forDeclaration.packageName.asString())

        logger.info("Generating TypeScript typing for $targetClassName", forDeclaration)
        logger.logging("Properties : $properties")

        // Collect import dependencies
        val referencedTypes = collectImports(forDeclaration, properties)
            .filterNot { it.name == targetClassName }
            .toSortedSet { a, b -> a.name.compareTo(b.name) }

        // We generate a .d.ts per exposed root symbol.
        // Use an interface as it best maps the exposed API shape.
        codeGenerator.createNewFileByPath(
            Dependencies(true, forDeclaration.containingFile!!),
            path = "typings/$dir$targetClassName",
            extensionName = "d.ts",
        ).use { file ->
            file.appendTs(
                """
                |// Generated with luaj-ksp
                |${
                    referencedTypes.joinToString("\n") { ref ->
                        val importPath = when {
                            ref.isLibraryImport -> {
                                // Escape however many `dir` subdirectories this typing is under,
                                // plus one more to escape the packaged `generated/` directory itself
                                // and reach the hand-written library file at the package root.
                                val levels = dir.count { c -> c == '/' } + 1
                                "../".repeat(levels) + ref.path
                            }

                            dir.isEmpty() -> "./${ref.path}"
                            ref.path.startsWith(dir) -> "./${ref.path.removePrefix(dir)}"
                            else -> dir.split("/").dropLast(1).joinToString(separator = "") { "../../" } + ref.path
                        }
                        "import {${ref.name}} from \"${importPath}\";"
                    }
                }
                |
                |${forDeclaration.docString.kdocToTsDoc(indent = "")}
                |/** @noSelf **/
                |${buildInterfaceHeader(forDeclaration, targetClassName)} {
                |${
                    properties.values.joinToString(separator = "\n") { accessor ->
                        when (accessor) {
                            is ExposedPropertyLike -> {
                                val doc = accessor.docString.kdocToTsDoc(indent = "    ").takeIf(String::isNotBlank)
                                val ro = if (accessor.hasSetter) "" else "readonly "
                                val type = tsType(accessor.type)
                                listOfNotNull(
                                    doc, "    ${ro}${accessor.simpleName}: ${type};"
                                ).joinToString(separator = "\n")
                            }

                            is ExposedFunction -> {
                                val sig = functionPrototypeSignature(accessor.declaration)
                                val doc = accessor.docString.kdocToTsDoc(indent = "    ").takeIf(String::isNotBlank)
                                listOfNotNull(
                                    doc, "    ${accessor.simpleName}${sig};"
                                ).joinToString(separator = "\n")
                            }
                        }
                    }
                }
                |}
                |export type ${targetClassName}Type = ${targetClassName};
                |""".trimMargin()
            )
        }
    }

    private fun buildInterfaceHeader(forDeclaration: KSDeclaration, targetClassName: String): String {
        // Both parent classes and exposed interfaces : TS interfaces can extend several, and members
        // inherited from an exposed interface (e.g. its default methods) only exist on the child's access
        // class through inheritance, so they must show up in the typing through `extends` as well.
        val extend = if (forDeclaration is KSClassDeclaration) {
            forDeclaration.superTypes
                .mapNotNull { it.resolve().declaration as? KSClassDeclaration }
                .filter {
                    (it.classKind == ClassKind.CLASS || it.classKind == ClassKind.INTERFACE) &&
                            it.isAnnotationPresent(LuajExpose::class)
                }
                .map { it.simpleName.getShortName() }
                .filter(String::isNotBlank)
                .toList()
                .takeIf(List<String>::isNotEmpty)
                ?.joinToString(prefix = " extends ")
                ?: ""
        } else ""
        return "export interface $targetClassName$extend"
    }

    private fun functionSignature(
        args: List<Pair<String, String>>,
        returnType: KSTypeReference?,
        separator: String
    ): String {
        val ret = returnType?.let(::tsType).takeUnless { it.isNullOrEmpty() } ?: "void"
        return "(${args.joinToString { (name, type) -> "$name: $type" }})$separator $ret"
    }

    private fun functionPrototypeSignature(decl: KSFunctionDeclaration) = functionSignature(
        args = decl.parameters.mapIndexed { i, arg ->
            (arg.name?.asString() ?: "arg$i") to tsType(arg.type)
        },
        returnType = decl.returnType,
        separator = ":"
    )

    private fun functionTypeSignature(type: KSTypeReference, resolved: KSType) = functionSignature(
        args = buildList {
            val receiver = (type.element as? KSCallableReference)?.receiverType
            if (receiver != null) {
                add("this" to tsType(receiver))
                addAll(functionTypeArgs(resolved.arguments.drop(1)))
            } else {
                // A plain Kotlin function value (no extension receiver) never has a Lua self to
                // receive - without this, TSTL infers self-fulness for this nested type on its own
                // (unlike a member directly under a `@noSelf` interface, which it does treat as
                // self-less), silently expecting a Lua `function(self, ...)` wrapper around whatever
                // closure the TS side assigns/passes here - which breaks the first invocation from
                // Kotlin, since the self slot swallows the first real argument and leaves the rest
                // short by one, read as `nil`.
                add("this" to "void")
                addAll(functionTypeArgs(resolved.arguments))
            }
        },
        returnType = resolved.arguments.last().type,
        separator = " =>"
    )

    private fun functionTypeArgs(args: List<KSTypeArgument>) = args.dropLast(1)
        .mapIndexed { i, arg ->
            val argname = arg.getAnnotationsByType(ParameterName::class)
                .singleOrNull()?.name ?: "arg$i"
            argname to tsType(arg.type!!)
        }

    private fun tsTypeSimpleMapping(typeDecl: KSDeclaration): String? = when (typeDecl.simpleName.getShortName()) {
        "String", "Char" -> "string"
        "Int", "Double", "Long", "Float", "Short", "Byte" -> "number"
        "Boolean" -> "boolean"
        "Unit" -> "void"
        else -> if (typeDecl is KSClassDeclaration) {
            when (typeDecl.toClassName()) {
                LuaValueClassName -> "any"
                LuaTableClassName -> "Record<string, any>"
                LuaFunctionClassName -> "(...args: any[]) => any"
                else -> null
            }
        } else null
    }

    private fun tsType(type: KSTypeReference): String {
        val base = tsNonNullType(type)
        val resolved = type.resolve()
        // `any` and `void` already cover null/undefined ; `any | null` would only add noise.
        return if (resolved.isMarkedNullable && base != "any" && base != "void") "${base.parenthesizedIfComplex()} | null"
        else base
    }

    /** Wraps function types and unions so they can safely be used in a union or as an array element type. */
    private fun String.parenthesizedIfComplex() = if ("=>" in this || '|' in this) "($this)" else this

    private fun tsNonNullType(type: KSTypeReference): String {
        val resolved = type.resolve()
        tsTypeSimpleMapping(resolved.declaration)?.let { return it }

        return if (resolved.isFunctionType) {
            functionTypeSignature(type, resolved)
        } else {
            val decl = resolved.declaration
            if (decl is KSClassDeclaration && decl.isMapType()) {
                val keyBound = resolved.arguments.getOrNull(0)?.type
                    ?: error("Expected a key type argument", resolved.declaration)
                val valueBound = resolved.arguments.getOrNull(1)?.type
                    ?: error("Expected a value type argument", resolved.declaration)
                "Record<${tsType(keyBound)}, ${tsType(valueBound)}>"
            } else if (decl is KSClassDeclaration && decl.getAllSuperTypes()
                    .any { it.toClassName() == KotlinIterableName }
            ) {
                val bound = resolved.arguments.singleOrNull()?.type
                    ?: error("Expected a single argument type", resolved.declaration)
                "${tsType(bound).parenthesizedIfComplex()}[]"
            } else {
                decl.simpleName.getShortName()
            }
        }
    }

    private fun String?.kdocToTsDoc(indent: String = ""): String {
        val text = this?.trim()?.takeIf(String::isNotEmpty) ?: "No documentation provided"
        val lines = text.split(Regex("\r?\n"))
        val body = lines.joinToString("\n") { "$indent * ${it.trim()}" }
        return "$indent/**\n$body\n$indent */"
    }

    private fun OutputStream.appendTs(str: String) = this.write(str.toByteArray())

    private fun error(message: String, at: KSNode): Nothing {
        logger.error(message, at)
        error(message)
    }

    // region Imports collection
    private fun collectImports(forDeclaration: KSDeclaration, properties: Map<String, ExposedData>): Set<Import> {
        val result = mutableSetOf<Import>()

        // extends base type
        baseTypeName(forDeclaration)?.let { (name, dir) -> result += Import(name, "$dir$name") }

        properties.values.forEach { accessor ->
            when (accessor) {
                is ExposedPropertyLike -> addTypeRefNames(result, accessor.type)
                is ExposedFunction -> {
                    accessor.declaration.parameters.forEach { p -> addTypeRefNames(result, p.type) }
                    accessor.declaration.returnType?.let { addTypeRefNames(result, it) }
                }
            }
        }

        return result
    }

    private fun baseTypeName(forDeclaration: KSDeclaration): Pair<String, String>? =
        if (forDeclaration is KSClassDeclaration) {
            val st = forDeclaration.superTypes
                .mapNotNull { it.resolve().declaration as? KSClassDeclaration }
                .singleOrNull { it.classKind == ClassKind.CLASS && it.isAnnotationPresent(LuajExpose::class) }

            st?.let {
                it.simpleName.getShortName() to findDir(it.packageName.asString())
            }
        } else null

    private fun addTypeRefNames(out: MutableSet<Import>, typeRef: KSTypeReference) {
        val type = typeRef.resolve()
        // If primitive mapping exists, no import needed
        if (tsTypeSimpleMapping(type.declaration) != null) return
        if (type.isFunctionType) {
            // function: check arg and return types
            type.arguments.dropLast(1).forEach { arg -> arg.type?.let { addTypeRefNames(out, it) } }
            type.arguments.lastOrNull()?.type?.let { addTypeRefNames(out, it) }
            return
        }
        val decl = type.declaration
        if (decl is KSClassDeclaration && decl.isMapType()) {
            type.arguments.getOrNull(0)?.type?.let { addTypeRefNames(out, it) }
            type.arguments.getOrNull(1)?.type?.let { addTypeRefNames(out, it) }
            return
        }
        if (decl is KSClassDeclaration && decl.getAllSuperTypes().any { it.toClassName() == KotlinIterableName }) {
            val bound = type.arguments.singleOrNull()?.type ?: return
            addTypeRefNames(out, bound)
            return
        }
        val shortName = decl.simpleName.getShortName()
        val libraryImport = typeRef.getAnnotationsByType(LuajMapped::class)
            .ifEmpty { decl.getAnnotationsByType(LuajMapped::class) }
            .map { it.import.takeIf(String::isNotBlank) }
            .firstOrNull()
        out += if (libraryImport != null) {
            Import(shortName, libraryImport, isLibraryImport = true)
        } else {
            Import(shortName, "${findDir(decl.packageName.asString())}${shortName}")
        }
    }
    // endregion
}
