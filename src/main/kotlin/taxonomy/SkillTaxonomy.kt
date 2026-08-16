package taxonomy

object SkillTaxonomy {
    private val mappings: Map<String, String> =
            mapOf(
                    "python 3" to "Python",
                    "python3" to "Python",
                    "python" to "Python",
                    "java" to "Java",
                    "kotlin" to "Kotlin",
                    "sql" to "SQL",
                    "c" to "C",
                    "c++" to "C++",
                    "c#" to "C#",
                    "csharp" to "C#",
                    "javascript" to "JavaScript",
                    "js" to "JavaScript",
                    "typescript" to "TypeScript",
                    "ts" to "TypeScript",
                    "react" to "React",
                    "reactjs" to "React",
                    "react.js" to "React",
                    "html" to "HTML",
                    "css" to "CSS",
                    "postgres" to "PostgreSQL",
                    "postgresql" to "PostgreSQL",
                    "aws" to "AWS",
                    "docker" to "Docker",
                    "kubernetes" to "Kubernetes",
                    "k8s" to "Kubernetes",
                    "go" to "Go",
                    "golang" to "Go",
                    "node.js" to "Node.js",
                    "nodejs" to "Node.js",
                    "node" to "Node.js"
            )

    private val canonicalSkills =
            mappings.values.toSet() +
                    setOf(
                            "Python",
                            "Java",
                            "Kotlin",
                            "SQL",
                            "C",
                            "C++",
                            "C#",
                            "JavaScript",
                            "TypeScript",
                            "React",
                            "HTML",
                            "CSS",
                            "PostgreSQL",
                            "AWS",
                            "Docker",
                            "Kubernetes",
                            "Go",
                            "Node.js"
                    )

    fun normalize(rawSkill: String): Pair<String, Boolean> {
        val canonical = canonicalize(rawSkill)
        return canonical to isKnown(canonical)
    }

    fun canonicalize(rawSkill: String): String {
        val trimmed = rawSkill.trim()
        if (trimmed.isEmpty()) return ""
        val key = trimmed.lowercase().replace(Regex("\\s+"), " ")
        return mappings[key] ?: trimmed
    }

    fun isKnown(rawSkill: String): Boolean {
        val trimmed = rawSkill.trim()
        if (trimmed.isEmpty()) return false
        return canonicalSkills.contains(trimmed) || mappings.containsKey(trimmed.lowercase())
    }
}
