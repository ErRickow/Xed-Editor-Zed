package com.rk.search

import kotlin.math.max

data class FuzzyMatch(val score: Int, val matchedIndices: List<Int>)

object FuzzyMatcher {
    private fun isWordBoundary(text: String, index: Int): Boolean {
        if (index == 0) return true
        val previous = text[index - 1]
        val current = text[index]
        return previous == '/' ||
            previous == '\\' ||
            previous == '_' ||
            previous == '-' ||
            previous == '.' ||
            previous == ' ' ||
            previous == ':' ||
            (previous.isLowerCase() && current.isUpperCase())
    }

    fun match(query: String, candidate: String): FuzzyMatch? {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isEmpty()) {
            return FuzzyMatch(score = 0, matchedIndices = emptyList())
        }
        if (trimmedQuery.length > candidate.length) {
            return null
        }

        val indices = ArrayList<Int>(trimmedQuery.length)
        var candidateIndex = 0
        var queryIndex = 0

        while (queryIndex < trimmedQuery.length && candidateIndex < candidate.length) {
            if (trimmedQuery[queryIndex].equals(candidate[candidateIndex], ignoreCase = true)) {
                indices.add(candidateIndex)
                queryIndex++
            }
            candidateIndex++
        }

        if (queryIndex < trimmedQuery.length) {
            return null
        }

        val lastSlash = candidate.lastIndexOf('/')
        var score = 100
        var previousIndex = -1

        for (i in indices.indices) {
            val matchedIndex = indices[i]
            val queryChar = trimmedQuery[i]
            val candidateChar = candidate[matchedIndex]

            if (queryChar == candidateChar) {
                score += 4
            }
            if (matchedIndex == 0) {
                score += 18
            }
            if (isWordBoundary(candidate, matchedIndex)) {
                score += 24
            }
            if (lastSlash != -1 && matchedIndex > lastSlash) {
                score += 14
            }
            if (previousIndex != -1) {
                if (matchedIndex == previousIndex + 1) {
                    score += 22
                } else {
                    val gap = matchedIndex - previousIndex - 1
                    score -= gap.coerceAtMost(12) * 2
                }
            }
            previousIndex = matchedIndex
        }

        if (candidate.startsWith(trimmedQuery, ignoreCase = true)) {
            score += 45
        }
        score -= (candidate.length - trimmedQuery.length).coerceAtMost(80) / 3

        return FuzzyMatch(score = score, matchedIndices = indices)
    }

    fun matchPath(query: String, relativePath: String): FuzzyMatch? {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isEmpty()) {
            return FuzzyMatch(score = 0, matchedIndices = emptyList())
        }

        val fullMatch = match(trimmedQuery, relativePath)
        val lastSlash = relativePath.lastIndexOf('/')
        if (lastSlash == -1) {
            return fullMatch
        }

        val fileNameStart = lastSlash + 1
        val fileName = relativePath.substring(fileNameStart)
        val fileNameMatch = match(trimmedQuery, fileName) ?: return fullMatch

        val shiftedIndices = fileNameMatch.matchedIndices.map { it + fileNameStart }
        val boostedScore = fileNameMatch.score + 60
        return if (fullMatch == null || boostedScore >= fullMatch.score) {
            FuzzyMatch(score = max(boostedScore, fullMatch?.score ?: boostedScore), matchedIndices = shiftedIndices)
        } else {
            fullMatch
        }
    }
}
