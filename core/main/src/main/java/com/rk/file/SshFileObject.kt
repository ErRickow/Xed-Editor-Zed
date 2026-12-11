package com.rk.file

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.SftpException
import com.rk.remote.SshRegistry
import com.rk.remote.SshSessionManager
import com.rk.remote.SshShellUtils
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.Charset
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

class SshFileObject(
    val hostId: String,
    remotePath: String,
    private val isDir: Boolean,
    private val symlink: Boolean = false,
    val hostLabel: String = "",
) : FileObject {

    val remotePath: String = SshShellUtils.normalizeRemotePath(remotePath)

    companion object {
        private const val serialVersionUID = 1L

        fun fromAbsolutePath(absolutePath: String, isDir: Boolean = false): SshFileObject? {
            val (hostId, path) = SshShellUtils.parseSshUri(absolutePath) ?: return null
            val label = SshRegistry.find(hostId)?.displayLabel().orEmpty()
            return SshFileObject(
                hostId = hostId,
                remotePath = path,
                isDir = isDir,
                hostLabel = label,
            )
        }
    }

    fun resolvedHostLabel(): String {
        return hostLabel.ifBlank { SshRegistry.find(hostId)?.displayLabel() ?: hostId }
    }

    override suspend fun listFiles(): List<FileObject> {
        if (!isDir) return emptyList()
        return SshSessionManager.withSftp(hostId) { sftp ->
            val entries = sftp.ls(remotePath)
            val result = mutableListOf<FileObject>()
            val basePrefix = if (remotePath == "/") "" else remotePath
            for (rawEntry in entries) {
                val entry = rawEntry as? ChannelSftp.LsEntry ?: continue
                val name = entry.filename
                if (name == "." || name == "..") continue
                val attrs = entry.attrs ?: continue
                val isLink = attrs.isLink
                val childPath = "$basePrefix/$name"
                val childIsDir =
                    if (isLink) {
                        runCatching { sftp.stat(childPath).isDir }.getOrDefault(attrs.isDir)
                    } else {
                        attrs.isDir
                    }
                result.add(
                    SshFileObject(
                        hostId = hostId,
                        remotePath = childPath,
                        isDir = childIsDir,
                        symlink = isLink,
                        hostLabel = hostLabel,
                    )
                )
            }
            result
        }
    }

    override fun isDirectory(): Boolean = isDir

    override fun isFile(): Boolean = !isDir

    override fun getName(): String {
        if (remotePath == "/") return "/"
        return remotePath.substringAfterLast('/', "")
    }

    override fun getExtension(): String {
        if (isDir) return ""
        val name = getName()
        val dot = name.lastIndexOf('.')
        return if (dot > 0 && dot < name.length - 1) name.substring(dot + 1) else ""
    }

    override suspend fun getParentFile(): FileObject? {
        if (remotePath == "/") return null
        val parentPath = remotePath.substringBeforeLast('/', "").ifEmpty { "/" }
        return SshFileObject(
            hostId = hostId,
            remotePath = parentPath,
            isDir = true,
            hostLabel = hostLabel,
        )
    }

    override suspend fun exists(): Boolean {
        return runCatching {
                SshSessionManager.withSftp(hostId) { sftp ->
                    try {
                        sftp.lstat(remotePath)
                        true
                    } catch (e: SftpException) {
                        if (e.id == ChannelSftp.SSH_FX_NO_SUCH_FILE) false else throw e
                    }
                }
            }
            .getOrDefault(false)
    }

    override suspend fun createNewFile(): Boolean {
        if (exists()) return false
        return SshSessionManager.withSftp(hostId) { sftp ->
            sftp.put(ByteArrayInputStream(ByteArray(0)), remotePath, ChannelSftp.OVERWRITE)
            true
        }
    }

    override suspend fun getCanonicalPath(): String = getAbsolutePath()

    override suspend fun mkdir(): Boolean {
        return runCatching {
                SshSessionManager.withSftp(hostId) { sftp ->
                    sftp.mkdir(remotePath)
                    true
                }
            }
            .getOrDefault(false)
    }

    override suspend fun mkdirs(): Boolean {
        if (remotePath == "/") return true
        return SshSessionManager.withSftp(hostId) { sftp ->
            val segments = remotePath.trim('/').split('/').filter { it.isNotEmpty() }
            var current = ""
            for (segment in segments) {
                current += "/$segment"
                val alreadyExists =
                    try {
                        sftp.stat(current)
                        true
                    } catch (e: SftpException) {
                        if (e.id == ChannelSftp.SSH_FX_NO_SUCH_FILE) false else throw e
                    }
                if (!alreadyExists) {
                    sftp.mkdir(current)
                }
            }
            true
        }
    }

    override suspend fun writeText(text: String) {
        writeText(text, Charsets.UTF_8)
    }

    override suspend fun getInputStream(): InputStream {
        val bytes =
            SshSessionManager.withSftp(hostId) { sftp ->
                val out = ByteArrayOutputStream()
                sftp.get(remotePath, out)
                out.toByteArray()
            }
        return ByteArrayInputStream(bytes)
    }

    override suspend fun <R> useInputStream(block: suspend (InputStream) -> R): R {
        return getInputStream().use { stream -> block(stream) }
    }

    override suspend fun getOutputStream(append: Boolean): OutputStream {
        return object : ByteArrayOutputStream() {
            private val closed = AtomicBoolean(false)

            override fun close() {
                if (!closed.compareAndSet(false, true)) return
                super.close()
                val data = toByteArray()
                runBlocking(Dispatchers.IO) {
                    SshSessionManager.withSftp(hostId) { sftp ->
                        val mode = if (append) ChannelSftp.APPEND else ChannelSftp.OVERWRITE
                        sftp.put(ByteArrayInputStream(data), remotePath, mode)
                    }
                }
            }
        }
    }

    override fun getAbsolutePath(): String = "ssh://$hostId$remotePath"

    override suspend fun length(): Long {
        return runCatching { SshSessionManager.withSftp(hostId) { sftp -> sftp.stat(remotePath).size } }
            .getOrDefault(0L)
    }

    override suspend fun delete(): Boolean {
        return if (isDir) {
            val result =
                SshSessionManager.exec(
                    hostId,
                    "rm -rf -- ${SshShellUtils.shellQuote(remotePath)}",
                )
            result.exitCode == 0
        } else {
            runCatching {
                    SshSessionManager.withSftp(hostId) { sftp ->
                        sftp.rm(remotePath)
                        true
                    }
                }
                .getOrDefault(false)
        }
    }

    override suspend fun toUri(): Uri = Uri.parse(getAbsolutePath())

    override suspend fun getMimeType(context: Context): String? {
        val ext = getExtension().lowercase(Locale.ROOT)
        if (ext.isEmpty()) return null
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
    }

    override suspend fun renameTo(string: String): Boolean {
        val cleanName = string.trim().removePrefix("/")
        if (cleanName.isEmpty() || cleanName.contains('/')) return false
        val parentPath = remotePath.substringBeforeLast('/', "").ifEmpty { "/" }
        val targetPath = if (parentPath == "/") "/$cleanName" else "$parentPath/$cleanName"
        return runCatching {
                SshSessionManager.withSftp(hostId) { sftp ->
                    sftp.rename(remotePath, targetPath)
                    true
                }
            }
            .getOrDefault(false)
    }

    override suspend fun hasChild(name: String): Boolean = getChild(name) != null

    override suspend fun createChild(createFile: Boolean, name: String): FileObject? {
        val cleanName = name.trim()
        if (cleanName.isEmpty() || cleanName.contains('/')) {
            throw IllegalArgumentException("Invalid child name: $name")
        }
        val childPath = if (remotePath == "/") "/$cleanName" else "$remotePath/$cleanName"
        val child =
            SshFileObject(
                hostId = hostId,
                remotePath = childPath,
                isDir = !createFile,
                hostLabel = hostLabel,
            )
        SshSessionManager.withSftp(hostId) { sftp ->
            if (createFile) {
                sftp.put(ByteArrayInputStream(ByteArray(0)), childPath, ChannelSftp.OVERWRITE)
            } else {
                sftp.mkdir(childPath)
            }
        }
        return child
    }

    override fun canWrite(): Boolean = true

    override fun canRead(): Boolean = true

    override fun canExecute(): Boolean = isDir

    override suspend fun lastModified(): Long? {
        return runCatching {
            SshSessionManager.withSftp(hostId) { sftp -> sftp.stat(remotePath).mTime.toLong() * 1000L }
        }
            .getOrNull()
    }

    override suspend fun getChild(name: String): FileObject? {
        val cleanName = name.trim().trim('/')
        if (cleanName.isEmpty() || cleanName.contains('/')) return null
        val childPath = if (remotePath == "/") "/$cleanName" else "$remotePath/$cleanName"
        return SshSessionManager.withSftp(hostId) { sftp ->
            val lstat =
                try {
                    sftp.lstat(childPath)
                } catch (e: SftpException) {
                    if (e.id == ChannelSftp.SSH_FX_NO_SUCH_FILE) return@withSftp null
                    throw IOException("SFTP error inspecting $childPath: ${e.message}", e)
                }
            val isLink = lstat.isLink
            val childIsDir =
                if (isLink) {
                    runCatching { sftp.stat(childPath).isDir }.getOrDefault(lstat.isDir)
                } else {
                    lstat.isDir
                }
            SshFileObject(
                hostId = hostId,
                remotePath = childPath,
                isDir = childIsDir,
                symlink = isLink,
                hostLabel = hostLabel,
            )
        }
    }

    override suspend fun readText(): String = readText(Charsets.UTF_8)

    override suspend fun readText(charset: Charset): String {
        val bytes =
            SshSessionManager.withSftp(hostId) { sftp ->
                val out = ByteArrayOutputStream()
                sftp.get(remotePath, out)
                out.toByteArray()
            }
        return withContext(Dispatchers.Default) { String(bytes, charset) }
    }

    override suspend fun writeText(content: String, charset: Charset): Boolean {
        val bytes = content.toByteArray(charset)
        SshSessionManager.withSftp(hostId) { sftp ->
            sftp.put(ByteArrayInputStream(bytes), remotePath, ChannelSftp.OVERWRITE)
        }
        return true
    }

    override fun isSymlink(): Boolean = symlink

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SshFileObject) return false
        return hostId == other.hostId && remotePath == other.remotePath
    }

    override fun hashCode(): Int {
        var result = hostId.hashCode()
        result = 31 * result + remotePath.hashCode()
        return result
    }

    override fun toString(): String = getAbsolutePath()
}
