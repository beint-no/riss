package no.beint.riss.compiler

import com.google.devtools.ksp.processing.CodeGenerator
import com.google.devtools.ksp.processing.Dependencies
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPOutputStream

internal class SpecEmitter(
    private val codeGenerator: CodeGenerator,
    private val generatedPackage: String,
    private val registryName: String,
) {
    fun emit(assembled: AssembledDocument, agents: List<ScannedOperation>?) {
        val (document, files, specName, globals) = assembled
        val dependencies = Dependencies(aggregating = true, *files.toTypedArray())
        val json = OpenApiWriter.write(document, globals)
        if (agents != null) {
            codeGenerator.createNewFile(dependencies, generatedPackage, "$registryName.agents", "json").use {
                it.write(AgentsApiWriter.write(document, globals, agents))
            }
        }
        codeGenerator.createNewFile(
            dependencies = dependencies,
            packageName = generatedPackage,
            fileName = registryName,
            extensionName = "json",
        ).use { it.write(json) }
        codeGenerator.createNewFile(
            dependencies = dependencies,
            packageName = generatedPackage,
            fileName = "$registryName.json",
            extensionName = "gz",
        ).use { resource ->
            GZIPOutputStream(resource).use { it.write(json) }
        }
        codeGenerator.createNewFile(
            dependencies = dependencies,
            packageName = generatedPackage,
            fileName = registryName,
            extensionName = "java",
        ).bufferedWriter(StandardCharsets.UTF_8).use { output ->
            output.appendLine("package $generatedPackage;")
            output.appendLine()
            output.appendLine("import java.io.IOException;")
            output.appendLine("import java.io.InputStream;")
            output.appendLine("import java.io.UncheckedIOException;")
            output.appendLine("import no.beint.riss.SpecSet;")
            output.appendLine()
            output.appendLine("public final class $registryName implements SpecSet {")
            output.appendLine("    private static final byte[] JSON = load(\"$registryName.json\", true);")
            output.appendLine()
            output.appendLine("    @Override")
            output.appendLine("    public String name() {")
            output.appendLine("        return \"${escape(specName)}\";")
            output.appendLine("    }")
            output.appendLine()
            output.appendLine("    @Override")
            output.appendLine("    public byte[] json() {")
            output.appendLine("        return JSON;")
            output.appendLine("    }")
            output.appendLine()
            if (agents != null) {
                output.appendLine("    public byte[] agentsJson() {")
                output.appendLine("        return load(\"$registryName.agents.json\", true);")
                output.appendLine("    }")
                output.appendLine()
            }
            // Leave off @Override so generated sources can also compile against older runtimes.
            output.appendLine("    public byte[] gzipJson() {")
            output.appendLine("        return load(\"$registryName.json.gz\", false);")
            output.appendLine("    }")
            output.appendLine()
            output.appendLine("    private static byte[] load(String resource, boolean required) {")
            output.appendLine("        try (InputStream in = $registryName.class.getResourceAsStream(resource)) {")
            output.appendLine("            if (in == null) {")
            output.appendLine("                if (required) throw new IllegalStateException(\"Missing \" + resource);")
            output.appendLine("                return null;")
            output.appendLine("            }")
            output.appendLine("            return in.readAllBytes();")
            output.appendLine("        } catch (IOException exception) {")
            output.appendLine("            throw new UncheckedIOException(exception);")
            output.appendLine("        }")
            output.appendLine("    }")
            output.appendLine("}")
        }
        codeGenerator.createNewFileByPath(
            dependencies = dependencies,
            path = "META-INF/services/no.beint.riss.SpecSet",
            extensionName = "",
        ).bufferedWriter(StandardCharsets.UTF_8).use { output ->
            output.appendLine("$generatedPackage.$registryName")
        }
    }

    private fun escape(value: String): String = value.replace("\\", "\\\\").replace("\"", "\\\"")
}
