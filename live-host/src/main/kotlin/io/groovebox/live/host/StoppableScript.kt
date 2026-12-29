package io.groovebox.live.host

import io.groovebox.live.source.ScriptRun
import java.io.ByteArrayInputStream
import java.lang.classfile.ClassFile
import java.lang.classfile.ClassHierarchyResolver
import java.lang.classfile.ClassTransform
import java.lang.classfile.CodeBuilder
import java.lang.classfile.CodeElement
import java.lang.classfile.CodeTransform
import java.lang.classfile.Instruction
import java.lang.classfile.Label
import java.lang.classfile.instruction.BranchInstruction
import java.lang.classfile.instruction.LabelTarget
import java.lang.constant.ClassDesc
import java.lang.constant.ConstantDescs
import java.lang.constant.MethodTypeDesc
import kotlin.script.experimental.api.CompiledScript
import kotlin.script.experimental.jvm.impl.KJvmCompiledModule
import kotlin.script.experimental.jvm.impl.KJvmCompiledModuleInMemory
import kotlin.script.experimental.jvm.impl.KJvmCompiledScript

/**
 * Makes a compiled script one that can be stopped: a call of [ScriptRun.check] goes in where each
 * of its functions begins and where each of its loops turns back, so `while (true) {}` ends when it
 * is told to. A function's beginning matters for the lambdas that a sequence with no end calls.
 * What the script only calls, the standard library's own loops, stays as it is.
 */
internal object StoppableScript {
    private val SCRIPT_RUN = ClassDesc.of(ScriptRun::class.java.name)
    private val VOID = MethodTypeDesc.of(ConstantDescs.CD_void)

    // the DSL's and the library's classes are the same for every script
    private val library: ClassHierarchyResolver =
        ClassHierarchyResolver.ofResourceParsing(StoppableScript::class.java.classLoader).cached()

    /** [script] with the checks in it. */
    fun of(script: CompiledScript): CompiledScript {
        val module = (script as? KJvmCompiledScript)?.getCompiledModule() as? KJvmCompiledModuleInMemory ?: return script
        return KJvmCompiledScript(script.sourceLocationId, script.compilationConfiguration, script.scriptClassFQName,
            script.resultField, script.otherScripts, Module(checked(module.compilerOutputFiles)))
    }

    // the compiler's output, by path, with the checks in the classes among it
    private fun checked(files: Map<String, ByteArray>): Map<String, ByteArray> {
        // moving code moves its stack maps, and to write those again takes the types in it
        val script = ClassHierarchyResolver.ofResourceParsing { type: ClassDesc ->
            files[type.descriptorString().removeSurrounding("L", ";") + ".class"]?.let(::ByteArrayInputStream)
        }
        val classFile = ClassFile.of(ClassFile.ClassHierarchyResolverOption.of(script.orElse(library)))
        return files.mapValues { (path, bytes) ->
            if (!path.endsWith(".class")) bytes else try {
                val checks = ClassTransform.transformingMethodBodies(CodeTransform.ofStateful(::Checks))
                classFile.transformClass(classFile.parse(bytes), checks)
            } catch (e: IllegalArgumentException) {
                // a class that cannot be rewritten still plays, and is let go of if it never ends
                bytes
            }
        }
    }

    /** The script's classes, loaded from memory as the compiler's own module does. */
    private class Module(private val files: Map<String, ByteArray>) : KJvmCompiledModule {
        override fun createClassLoader(baseClassLoader: ClassLoader?): ClassLoader = object : ClassLoader(baseClassLoader) {
            override fun findClass(name: String): Class<*> {
                val bytes = files[name.replace('.', '/') + ".class"] ?: throw ClassNotFoundException(name)
                return defineClass(name, bytes, 0, bytes.size)
            }

            override fun getResourceAsStream(name: String) = files[name]?.let(::ByteArrayInputStream) ?: super.getResourceAsStream(name)
        }
    }

    private class Checks : CodeTransform {
        private val passed = mutableSetOf<Label>()
        private var entered = false

        override fun accept(code: CodeBuilder, element: CodeElement) {
            if (element is LabelTarget) passed += element.label()
            // the first instruction and not the very start, which is before the first line's number
            val entering = !entered && element is Instruction
            if (entering || element is BranchInstruction && element.target() in passed) {
                entered = true
                code.invokestatic(SCRIPT_RUN, "check", VOID)
            }
            code.with(element)
        }
    }
}
