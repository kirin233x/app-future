// 把 i18n/语言.json 生成成 Kotlin 查找表（输出在 build/ 下，不入库、不要手改）。两套构建脚本都引用本文件。
val generateStrings by tasks.registering {
    val input = layout.projectDirectory.dir("i18n")
    val output = layout.buildDirectory.dir("generated/i18n")
    inputs.dir(input)
    outputs.dir(output)
    doLast {
        fun literal(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("$", "\\$") + "\""
        val files = input.asFile.listFiles { f -> f.extension == "json" }!!.sortedBy { it.name }
        val code = StringBuilder("package com.carai.app.core.i18n\n\ninternal fun generatedStrings(tag: String): Map<String, String> = when (tag) {\n")
        val body = StringBuilder()
        files.forEach { file ->
            val name = file.nameWithoutExtension.replace("-", "")
            val strings = groovy.json.JsonSlurper().parse(file, "UTF-8") as Map<*, *>
            // 分成几段：一个 JVM 方法不能超过 64KB
            val parts = strings.entries.chunked(500)
            code.append("    ${literal(file.nameWithoutExtension)} -> HashMap<String, String>(${strings.size * 2}).apply { ${parts.indices.joinToString("; ") { "$name$it(this)" }} }\n")
            parts.forEachIndexed { i, part ->
                body.append("\nprivate fun $name$i(m: HashMap<String, String>) {\n")
                part.forEach { (k, v) -> body.append("    m[${literal(k.toString())}] = ${literal(v.toString())}\n") }
                body.append("}\n")
            }
        }
        code.append("    else -> emptyMap()\n}\n").append(body)
        output.get().file("GeneratedStrings.kt").asFile.writeText(code.toString())
    }
}
