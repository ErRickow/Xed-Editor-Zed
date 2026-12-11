package com.rk.search.utils

data class GitIgnoreRule(
    val negated: Boolean,
    val dirOnly: Boolean,
    val hasSlash: Boolean,
    val regex: Regex,
)

class GitIgnoreMatcher(
    private val baseRelativeDir: String,
    patternsText: String,
) {
    private val rules: List<GitIgnoreRule> = patternsText.lineSequence().mapNotNull { parsePatternLine(it) }.toList()

    fun evaluate(relativePath: String, isDirectory: Boolean): Boolean? {
        if (rules.isEmpty()) return null
        val normalizedBase = baseRelativeDir.trim('/')
        val normalizedPath = relativePath.trim('/')
        if (normalizedPath.isEmpty()) return null

        val localRelPath =
            if (normalizedBase.isEmpty()) {
                normalizedPath
            } else if (normalizedPath.startsWith("$normalizedBase/")) {
                normalizedPath.removePrefix("$normalizedBase/")
            } else {
                return null
            }

        val fileName = localRelPath.substringAfterLast('/')
        var decision: Boolean? = null

        for (rule in rules) {
            if (rule.dirOnly && !isDirectory) continue
            val candidate = if (rule.hasSlash) localRelPath else fileName
            if (rule.regex.matches(candidate)) {
                decision = !rule.negated
            }
        }
        return decision
    }

    companion object {
        internal fun parsePatternLine(rawLine: String): GitIgnoreRule? {
            var line = rawLine.trimEnd('\r')
            if (line.isBlank()) return null
            if (line.startsWith("#")) return null

            var negated = false
            if (line.startsWith("!")) {
                negated = true
                line = line.substring(1)
            } else if (line.startsWith("\\#") || line.startsWith("\\!")) {
                line = line.substring(1)
            }

            line = line.trim()
            if (line.isEmpty()) return null

            var dirOnly = false
            if (line.endsWith("/")) {
                dirOnly = true
                line = line.trimEnd('/')
            }
            if (line.isEmpty()) return null

            val anchored = line.startsWith("/")
            val cleaned = line.trimStart('/')
            val hasSlash = anchored || cleaned.contains('/')
            val regex = globToRegex(cleaned, matchFullPath = hasSlash)
            return GitIgnoreRule(
                negated = negated,
                dirOnly = dirOnly,
                hasSlash = hasSlash,
                regex = regex,
            )
        }

        internal fun globToRegex(pattern: String, matchFullPath: Boolean): Regex {
            val sb = StringBuilder("^")
            var index = 0
            while (index < pattern.length) {
                val ch = pattern[index]
                when {
                    ch == '*' && index + 1 < pattern.length && pattern[index + 1] == '*' -> {
                        val hasSlashBefore = index == 0 || pattern[index - 1] == '/'
                        val hasSlashAfter = index + 2 < pattern.length && pattern[index + 2] == '/'
                        if (hasSlashBefore && hasSlashAfter) {
                            sb.append("(?:.*/)?")
                            index += 3
                        } else {
                            sb.append(".*")
                            index += 2
                        }
                    }
                    ch == '*' -> {
                        sb.append(if (matchFullPath) "[^/]*" else ".*")
                        index++
                    }
                    ch == '?' -> {
                        sb.append("[^/]")
                        index++
                    }
                    ch == '[' -> {
                        val close = pattern.indexOf(']', index + 1)
                        if (close != -1) {
                            sb.append(pattern.substring(index, close + 1))
                            index = close + 1
                        } else {
                            sb.append("\\[")
                            index++
                        }
                    }
                    ch in ".+()|^${'$'}{}\\" -> {
                        sb.append('\\').append(ch)
                        index++
                    }
                    else -> {
                        sb.append(ch)
                        index++
                    }
                }
            }
            sb.append('$')
            return Regex(sb.toString())
        }
    }
}

class GitIgnoreHierarchy(private val matchers: List<GitIgnoreMatcher> = emptyList()) {
    fun withAdditionalMatcher(baseRelativeDir: String, patternsText: String): GitIgnoreHierarchy {
        return GitIgnoreHierarchy(matchers + GitIgnoreMatcher(baseRelativeDir, patternsText))
    }

    fun isIgnored(relativePath: String, isDirectory: Boolean): Boolean {
        val segments = relativePath.trim('/').split('/')
        if (segments.any { it == ".git" }) return true

        var ignored = false
        for (matcher in matchers) {
            val decision = matcher.evaluate(relativePath, isDirectory)
            if (decision != null) {
                ignored = decision
            }
        }
        return ignored
    }
}
