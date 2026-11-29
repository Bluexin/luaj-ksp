package be.bluexin.luajksp.generators

import be.bluexin.luajksp.*
import be.bluexin.luajksp.annotations.LuajExpose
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

@OptIn(KspExperimental::class)
internal class LuaTypingGenerator(
    private val codeGenerator: CodeGenerator,
    private val logger: KSPLogger
) {

    fun generate(
        forDeclaration: KSDeclaration,
        properties: Map<String, ExposedData>,
        packagePaths: Map<String, String>
    ) {
        val targetClassName = forDeclaration.simpleName.asString()
        val targetPackageName = forDeclaration.packageName.asString()
        val dir = packagePaths.firstNotNullOfOrNull { (packageName, path) ->
            if (targetPackageName.startsWith(packageName)) "$path/" else null
        } ?: ""
        val filePath = "lualib/$dir$targetClassName"

        logger.warn(
            "Generating Lua typing for $targetClassName (${forDeclaration.qualifiedName?.asString()}) to $filePath",
            forDeclaration
        )
        logger.logging("Properties : $properties")

        codeGenerator.createNewFileByPath(
            dependencies = Dependencies(true, forDeclaration.containingFile!!),
            path = filePath,
            extensionName = "lua",
        ).use { file ->
            file.appendLua(
                """
                |--- Generated with luaj-ksp
                |
                |--- ${forDeclaration.docString.kdocToLDoc()}
                |--- @class $targetClassName${
                    (if (forDeclaration is KSClassDeclaration) {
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
                            ?.joinToString(prefix = ": ") ?: ""
                    } else "")
                }
                ${
                    properties.values.joinToString(separator = "\n") { accessor ->
                        when (accessor) {
                            is ExposedPropertyLike ->
                                """|--- ${accessor.docString.kdocToLDoc()}
                                |--- ${if (accessor.hasSetter) "mutable" else "immutable"}
                                |--- @field ${accessor.simpleName} ${luaType(accessor.type)}"""

                            is ExposedFunction ->
                                """|--- ${accessor.docString.kdocToLDoc()}
                                |--- immutable
                                |--- @field ${accessor.simpleName} fun(${funArgs(accessor.declaration)})${
                                    funReturnType(
                                        accessor.declaration
                                    )
                                }"""
                        }
                    }
                }""".trimMargin()
            )
        }
    }

    private fun funReturnType(decl: KSFunctionDeclaration): String = decl.returnType
        ?.let(::luaType)
        ?.takeIf(String::isNotEmpty)
        ?.let { ": $it" }
        ?: ""

    private fun funArgs(decl: KSFunctionDeclaration): String = decl.parameters.joinToString { param ->
        "${param.name?.let(KSName::getShortName) ?: "arg"}: ${luaType(param.type)}"
    }

    private fun funReturnType(decl: List<KSTypeArgument>): String = decl.last().type
        ?.let(::luaType)
        ?.takeIf(String::isNotEmpty)
        ?.let { ": $it" }
        ?: ""

    private fun funArgs(decl: List<KSTypeArgument>): List<Pair<String, String>> =
        decl.dropLast(1).mapIndexed { i, arg ->
            val argName = arg.getAnnotationsByType(ParameterName::class)
                .singleOrNull()?.name ?: "arg$i"
            argName to luaType(arg.type!!)
        }

    private fun functionTypeSignature(type: KSTypeReference, resolved: KSType): String {
        val args = buildList {
            val receiver = (type.element as? KSCallableReference)?.receiverType
            if (receiver != null) {
                add("self" to luaType(receiver))
                addAll(funArgs(resolved.arguments.drop(1)))
            } else addAll(funArgs(resolved.arguments))
        }.joinToString { (name, type) -> "$name: $type" }
        return "fun($args)${funReturnType(resolved.arguments)}"
    }

    private fun luaTypeSimpleMapping(typeDecl: KSDeclaration): String? {
        return when (typeDecl.simpleName.getShortName()) {
            "String", "Char" -> "string"
            "Int", "Double", "Long", "Float" -> "number"
            "Boolean" -> "boolean"
            "Unit" -> "void"
            else -> if (typeDecl is KSClassDeclaration) {
                when (typeDecl.toClassName()) {
                    LuaValueClassName -> "any"
                    LuaTableClassName -> "table"
                    LuaFunctionClassName -> "function"
                    else -> null
                }
            } else null
        }
    }

    private fun luaType(type: KSTypeReference): String {
        val resolved = type.resolve()
        luaTypeSimpleMapping(resolved.declaration)?.let { return it }

        return if (resolved.isFunctionType) {
            functionTypeSignature(type, resolved)
        } else {
            val decl = resolved.declaration
            if (decl is KSClassDeclaration && decl.isMapType()) {
                val keyBound = resolved.arguments.getOrNull(0)?.type
                    ?: error("Expected a key type argument", resolved.declaration)
                val valueBound = resolved.arguments.getOrNull(1)?.type
                    ?: error("Expected a value type argument", resolved.declaration)
                "table<${luaType(keyBound)}, ${luaType(valueBound)}>"
            } else if (decl is KSClassDeclaration && decl.getAllSuperTypes()
                    .any { it.toClassName() == KotlinIterableName }
            ) {
                val bound = resolved.arguments.singleOrNull()?.type
                    ?: error("Expected a single argument type", resolved.declaration)
                "${luaType(bound)}[]"
            } else resolved.declaration.simpleName.getShortName()
        }
    }

    private fun String?.kdocToLDoc() =
        this?.trim()
            ?.takeIf(String::isNotEmpty)
            ?.replace(Regex("\n *"), "\n--- ")
            ?: "No documentation provided"

    private fun OutputStream.appendLua(/*@Language("lua")*/ str: String) = this.write(str.toByteArray())

    private fun error(message: String, at: KSNode): Nothing {
        logger.error(message, at)
        error(message)
    }

}