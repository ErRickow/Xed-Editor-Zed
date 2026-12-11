package com.rk.git

import com.rk.file.SshFileObject
import com.rk.remote.SshSessionManager
import com.rk.remote.SshShellUtils
import java.util.concurrent.ConcurrentHashMap

data class DiffHunk(
    val header: String,
    val body: String,
    val patch: String,
)

object RemoteSshGitClient {
    private val cachedRepoRoots = ConcurrentHashMap<String, String>()

    fun hasCachedRepo(sshRoot: SshFileObject): Boolean {
        return cachedRepoRoots.containsKey(sshRoot.getAbsolutePath())
    }

    suspend fun findRemoteGitRoot(sshRoot: SshFileObject): SshFileObject? {
        val result =
            runCatching {
                SshSessionManager.exec(
                    sshRoot.hostId,
                    "git rev-parse --show-toplevel",
                    cwd = sshRoot.remotePath,
                )
            }
                .getOrNull() ?: return null
        if (result.exitCode != 0) {
            cachedRepoRoots.remove(sshRoot.getAbsolutePath())
            return null
        }
        val topLevel = result.stdout.trim().lineSequence().firstOrNull()?.takeIf { it.isNotBlank() } ?: return null
        val normalized = SshShellUtils.normalizeRemotePath(topLevel)
        cachedRepoRoots[sshRoot.getAbsolutePath()] = normalized
        return SshFileObject(
            hostId = sshRoot.hostId,
            remotePath = normalized,
            isDir = true,
            hostLabel = sshRoot.hostLabel,
        )
    }

    suspend fun getCurrentBranch(hostId: String, repoRemotePath: String): String {
        val res =
            SshSessionManager.exec(
                hostId,
                "git symbolic-ref --short HEAD 2>/dev/null || git rev-parse --short HEAD 2>/dev/null",
                cwd = repoRemotePath,
            )
        return if (res.exitCode == 0) res.stdout.trim().ifBlank { "HEAD" } else ""
    }

    suspend fun getStatus(hostId: String, repoRemotePath: String): List<GitChange> {
        val res =
            SshSessionManager.exec(
                hostId,
                "git status --porcelain=v1 -uall",
                cwd = repoRemotePath,
            )
        if (res.exitCode != 0) return emptyList()
        return parsePorcelainStatus(res.stdout, hostId, repoRemotePath)
    }

    suspend fun getBranches(hostId: String, repoRemotePath: String): List<String> {
        val res =
            SshSessionManager.exec(
                hostId,
                "git branch -a --format='%(refname:short)'",
                cwd = repoRemotePath,
            )
        if (res.exitCode != 0) return emptyList()
        return res.stdout.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && it != "origin/HEAD" }.toList()
    }

    suspend fun checkout(hostId: String, repoRemotePath: String, branchName: String) {
        val cmd =
            if (branchName.startsWith("origin/")) {
                val local = branchName.removePrefix("origin/")
                "git checkout ${SshShellUtils.shellQuote(local)} 2>/dev/null || git checkout -b ${SshShellUtils.shellQuote(local)} ${SshShellUtils.shellQuote(branchName)}"
            } else {
                "git checkout ${SshShellUtils.shellQuote(branchName)}"
            }
        val res = SshSessionManager.exec(hostId, cmd, cwd = repoRemotePath)
        if (res.exitCode != 0) throw IllegalStateException(res.stderr.ifBlank { res.stdout }.trim())
    }

    suspend fun checkoutNew(hostId: String, repoRemotePath: String, branchName: String, branchBase: String) {
        val res =
            SshSessionManager.exec(
                hostId,
                "git checkout -b ${SshShellUtils.shellQuote(branchName)} ${SshShellUtils.shellQuote(branchBase)}",
                cwd = repoRemotePath,
            )
        if (res.exitCode != 0) throw IllegalStateException(res.stderr.ifBlank { res.stdout }.trim())
    }

    suspend fun deleteBranch(hostId: String, repoRemotePath: String, branchName: String) {
        val res =
            SshSessionManager.exec(
                hostId,
                "git branch -D ${SshShellUtils.shellQuote(branchName)}",
                cwd = repoRemotePath,
            )
        if (res.exitCode != 0) throw IllegalStateException(res.stderr.ifBlank { res.stdout }.trim())
    }

    suspend fun renameBranch(hostId: String, repoRemotePath: String, oldName: String, newName: String) {
        val res =
            SshSessionManager.exec(
                hostId,
                "git branch -m ${SshShellUtils.shellQuote(oldName)} ${SshShellUtils.shellQuote(newName)}",
                cwd = repoRemotePath,
            )
        if (res.exitCode != 0) throw IllegalStateException(res.stderr.ifBlank { res.stdout }.trim())
    }

    suspend fun merge(hostId: String, repoRemotePath: String, branchName: String) {
        val res =
            SshSessionManager.exec(
                hostId,
                "git merge ${SshShellUtils.shellQuote(branchName)}",
                cwd = repoRemotePath,
            )
        if (res.exitCode != 0) throw IllegalStateException(res.stderr.ifBlank { res.stdout }.trim())
    }

    suspend fun rebase(hostId: String, repoRemotePath: String, branchName: String) {
        val res =
            SshSessionManager.exec(
                hostId,
                "git rebase ${SshShellUtils.shellQuote(branchName)}",
                cwd = repoRemotePath,
            )
        if (res.exitCode != 0) throw IllegalStateException(res.stderr.ifBlank { res.stdout }.trim())
    }

    suspend fun commit(
        hostId: String,
        repoRemotePath: String,
        checkedChanges: List<GitChange>,
        message: String,
        amend: Boolean,
    ) {
        val pathsToStage =
            checkedChanges.filter { it.type != ChangeType.DELETED }.map { SshShellUtils.shellQuote(it.path) }
        val pathsToRemove =
            checkedChanges.filter { it.type == ChangeType.DELETED }.map { SshShellUtils.shellQuote(it.path) }

        if (pathsToStage.isNotEmpty()) {
            val addRes =
                SshSessionManager.exec(hostId, "git add -- ${pathsToStage.joinToString(" ")}", cwd = repoRemotePath)
            if (addRes.exitCode != 0) throw IllegalStateException(addRes.stderr.ifBlank { addRes.stdout }.trim())
        }
        if (pathsToRemove.isNotEmpty()) {
            val rmRes =
                SshSessionManager.exec(hostId, "git rm -- ${pathsToRemove.joinToString(" ")}", cwd = repoRemotePath)
            if (rmRes.exitCode != 0) throw IllegalStateException(rmRes.stderr.ifBlank { rmRes.stdout }.trim())
        }

        val amendFlag = if (amend) "--amend " else ""
        val commitRes =
            SshSessionManager.exec(
                hostId,
                "git commit ${amendFlag}-F -",
                cwd = repoRemotePath,
                stdinText = message,
            )
        if (commitRes.exitCode != 0) {
            throw IllegalStateException(commitRes.stderr.ifBlank { commitRes.stdout }.trim())
        }
    }

    suspend fun push(hostId: String, repoRemotePath: String, force: Boolean) {
        val forceFlag = if (force) "--force " else ""
        val res = SshSessionManager.exec(hostId, "git push ${forceFlag}origin HEAD", cwd = repoRemotePath)
        if (res.exitCode != 0) throw IllegalStateException(res.stderr.ifBlank { res.stdout }.trim())
    }

    suspend fun pull(hostId: String, repoRemotePath: String) {
        val res = SshSessionManager.exec(hostId, "git pull", cwd = repoRemotePath)
        if (res.exitCode != 0) throw IllegalStateException(res.stderr.ifBlank { res.stdout }.trim())
    }

    suspend fun fetch(hostId: String, repoRemotePath: String) {
        val res = SshSessionManager.exec(hostId, "git fetch --all --prune", cwd = repoRemotePath)
        if (res.exitCode != 0) throw IllegalStateException(res.stderr.ifBlank { res.stdout }.trim())
    }

    suspend fun discard(hostId: String, repoRemotePath: String, change: GitChange) {
        val quoted = SshShellUtils.shellQuote(change.path)
        val cmd =
            when (change.type) {
                ChangeType.UNTRACKED -> "rm -f -- $quoted"
                ChangeType.ADDED -> "git reset HEAD -- $quoted && rm -f -- $quoted"
                else -> "git checkout -- $quoted"
            }
        val res = SshSessionManager.exec(hostId, cmd, cwd = repoRemotePath)
        if (res.exitCode != 0) throw IllegalStateException(res.stderr.ifBlank { res.stdout }.trim())
    }

    suspend fun getFileDiff(
        hostId: String,
        repoRemotePath: String,
        change: GitChange,
        commitHash: String? = null,
    ): String {
        val quotedPath = SshShellUtils.shellQuote(change.path)
        val cmd =
            if (commitHash != null) {
                "git show --format= ${SshShellUtils.shellQuote(commitHash)} -- $quotedPath"
            } else if (change.type == ChangeType.UNTRACKED) {
                "git diff --no-index /dev/null $quotedPath || true"
            } else {
                "git diff HEAD -- $quotedPath"
            }
        val res = SshSessionManager.exec(hostId, cmd, cwd = repoRemotePath)
        return res.stdout
    }

    suspend fun stageHunk(hostId: String, repoRemotePath: String, patchText: String) {
        val res =
            SshSessionManager.exec(
                hostId,
                "git apply --cached --unidiff-zero -",
                cwd = repoRemotePath,
                stdinText = patchText,
            )
        if (res.exitCode != 0) {
            throw IllegalStateException(res.stderr.ifBlank { res.stdout }.trim())
        }
    }

    suspend fun getAheadBehind(hostId: String, repoRemotePath: String): Pair<Int, Int> {
        val res =
            SshSessionManager.exec(
                hostId,
                "git rev-list --left-right --count HEAD...@{upstream} 2>/dev/null || echo '0 0'",
                cwd = repoRemotePath,
            )
        return parseAheadBehind(res.stdout)
    }

    suspend fun getCommitHistory(hostId: String, repoRemotePath: String): List<GitCommit> {
        val res =
            SshSessionManager.exec(
                hostId,
                "git log -n 80 --format=%H%x1f%an%x1f%ct%x1f%s%x1f%P%x1e",
                cwd = repoRemotePath,
            )
        if (res.exitCode != 0) return emptyList()
        return parseCommitLog(res.stdout)
    }

    suspend fun getCommitChanges(
        hostId: String,
        repoRemotePath: String,
        commitHash: String,
    ): List<GitChange> {
        val res =
            SshSessionManager.exec(
                hostId,
                "git diff-tree --no-commit-id --name-status -r ${SshShellUtils.shellQuote(commitHash)}",
                cwd = repoRemotePath,
            )
        if (res.exitCode != 0) return emptyList()
        val rootPrefix = repoRemotePath.trimEnd('/')
        return res.stdout
            .lineSequence()
            .mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size < 2) return@mapNotNull null
                val statusCode = parts[0]
                val path = parts.last().trim()
                val type =
                    when {
                        statusCode.startsWith("A") -> ChangeType.ADDED
                        statusCode.startsWith("D") -> ChangeType.DELETED
                        statusCode.startsWith("R") -> ChangeType.RENAMED
                        else -> ChangeType.MODIFIED
                    }
                GitChange(
                    path = path,
                    absolutePath = "ssh://$hostId${if (rootPrefix.isEmpty()) "" else rootPrefix}/$path",
                    type = type,
                    isChecked = false,
                )
            }
            .toList()
    }

    suspend fun getHeadFileContent(hostId: String, repoRemotePath: String, relPath: String): ByteArray {
        val res =
            SshSessionManager.exec(
                hostId,
                "git show ${SshShellUtils.shellQuote("HEAD:$relPath")} 2>/dev/null || true",
                cwd = repoRemotePath,
            )
        return res.stdout.toByteArray(Charsets.UTF_8)
    }

    internal fun parsePorcelainStatus(output: String, hostId: String, remoteRoot: String): List<GitChange> {
        val rootPrefix = remoteRoot.trimEnd('/')
        return output.split('\n').mapNotNull { rawLine ->
            val line = rawLine.trimEnd('\r')
            if (line.length < 4 || line[2] != ' ') return@mapNotNull null
            val x = line[0]
            val y = line[1]
            var relPath = line.substring(3).trim()
            if (relPath.contains(" -> ")) {
                relPath = relPath.substringAfter(" -> ")
            }
            if (relPath.startsWith("\"") && relPath.endsWith("\"") && relPath.length >= 2) {
                relPath = relPath.substring(1, relPath.length - 1)
            }
            if (relPath.isEmpty()) return@mapNotNull null

            val type =
                when {
                    x == '?' && y == '?' -> ChangeType.UNTRACKED
                    x == 'U' || y == 'U' || (x == 'A' && y == 'A') || (x == 'D' && y == 'D') -> ChangeType.CONFLICTING
                    x == 'R' || y == 'R' -> ChangeType.RENAMED
                    x == 'A' || y == 'A' -> ChangeType.ADDED
                    x == 'D' || y == 'D' -> ChangeType.DELETED
                    else -> ChangeType.MODIFIED
                }
            GitChange(
                path = relPath,
                absolutePath = "ssh://$hostId${if (rootPrefix.isEmpty()) "" else rootPrefix}/$relPath",
                type = type,
            )
        }
    }

    internal fun parseAheadBehind(output: String): Pair<Int, Int> {
        val tokens = output.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.size < 2) return 0 to 0
        val ahead = tokens[0].toIntOrNull() ?: 0
        val behind = tokens[1].toIntOrNull() ?: 0
        return ahead to behind
    }

    internal fun parseCommitLog(output: String): List<GitCommit> {
        return output.split('\u001E').mapNotNull { rawRecord ->
            val record = rawRecord.trim('\r', '\n')
            if (record.isEmpty()) return@mapNotNull null
            val fields = record.split('\u001F')
            if (fields.size < 4) return@mapNotNull null
            val hash = fields[0].trim()
            if (hash.isEmpty()) return@mapNotNull null
            val author = fields[1]
            val timestampMs = (fields[2].trim().toLongOrNull() ?: 0L) * 1000L
            val message = fields[3]
            val parents = fields.getOrNull(4)?.trim()?.split(' ')?.filter { it.isNotEmpty() }.orEmpty()
            GitCommit(
                hash = hash,
                author = author,
                date = timestampMs,
                message = message,
                parentHashes = parents,
                lane = 0,
            )
        }
    }

    fun splitUnifiedDiffHunks(diffText: String): List<DiffHunk> {
        val lines = diffText.lines()
        val firstHunkIdx = lines.indexOfFirst { it.startsWith("@@ ") }
        if (firstHunkIdx == -1) return emptyList()

        val headerLines = lines.subList(0, firstHunkIdx).joinToString("\n")
        val hunks = mutableListOf<DiffHunk>()
        var currentHeader: String? = null
        val currentBody = mutableListOf<String>()

        fun flush() {
            val hHeader = currentHeader ?: return
            val bodyText = currentBody.joinToString("\n").trimEnd('\n')
            val patch = buildString {
                if (headerLines.isNotBlank()) {
                    append(headerLines)
                    append('\n')
                }
                append(bodyText)
                append('\n')
            }
            hunks.add(DiffHunk(header = hHeader, body = bodyText, patch = patch))
        }

        for (i in firstHunkIdx until lines.size) {
            val line = lines[i]
            if (line.startsWith("diff --git ")) {
                flush()
                currentHeader = null
                currentBody.clear()
                break
            }
            if (line.startsWith("@@ ")) {
                flush()
                currentHeader = line
                currentBody.clear()
                currentBody.add(line)
            } else if (currentHeader != null) {
                currentBody.add(line)
            }
        }
        flush()
        return hunks
    }
}
