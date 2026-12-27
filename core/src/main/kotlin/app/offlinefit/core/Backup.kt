package app.offlinefit.core

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** The key made from a password, with what is needed to make it again. */
class BackupKey(val salt: ByteArray, val key: ByteArray) {
    companion object {
        private const val ROUNDS = 600_000
        fun make(password: String, salt: ByteArray = ByteArray(16).also { SecureRandom().nextBytes(it) }) =
            BackupKey(salt, SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password.toCharArray(), salt, ROUNDS, 256)).encoded)
    }
}

class WrongPassword : Exception()
class PasswordNeeded : Exception()

/**
 * A backup is a zip with data.json and the pictures. With a password the zip is cut into pieces of 256 KB, each encrypted with AES-GCM.
 * The number of the piece and whether it is the last one are part of the check, so pieces cannot be left out or swapped.
 */
object Backup {
    private val MAGIC = "OFFIT1".toByteArray()
    private const val PIECE = 256 * 1024
    private const val MOST = 60L * 1024 * 1024
    private val ALLOWED = Regex("progress/\\d{1,7}-(FRONT|SIDE|BACK)\\.jpg|pictures/[\\w-]{1,120}\\.jpg")

    fun write(out: OutputStream, json: String, root: File, key: BackupKey?) {
        val target = if (key == null) out else { out.write(MAGIC); out.write(key.salt); Sealed(out, key) }
        ZipOutputStream(target).use { zip ->
            // The pictures are compressed already.
            zip.setLevel(1)
            zip.putNextEntry(ZipEntry("data.json")); zip.write(json.toByteArray()); zip.closeEntry()
            listOf("progress", "pictures").flatMap { d -> File(root, d).listFiles().orEmpty().filter { ALLOWED.matches("$d/${it.name}") }.sortedBy { it.name }.map { "$d/${it.name}" to it } }.forEach { (name, f) ->
                zip.putNextEntry(ZipEntry(name)); f.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
            }
        }
    }

    /** Reads a backup of any version into the empty folder [to] and returns its data. Nothing outside of [to] changes. */
    fun read(source: InputStream, password: String?, to: File): AppData {
        val input = PushbackInputStream(source.buffered(), 6)
        val head = ByteArray(6); val n = input.readNBytesCompat(head); input.unread(head, 0, n)
        if (n > 0 && (head[0] == '{'.code.toByte() || head[0].toInt().toChar().isWhitespace())) return AppData.fromJson(input.readBytes().decodeToString())
        val plain = if (n == 6 && head.contentEquals(MAGIC)) {
            input.skipNBytesCompat(6)
            val salt = ByteArray(16); require(input.readNBytesCompat(salt) == 16)
            Opened(input, BackupKey.make(password ?: throw PasswordNeeded(), salt))
        } else input
        var data: AppData? = null
        ZipInputStream(plain).use { zip ->
            generateSequence { zip.nextEntry }.forEach { e ->
                if (e.name == "data.json") data = AppData.fromJson(ByteArrayOutputStream().also { zip.copyAtMost(it) }.toByteArray().decodeToString())
                else if (ALLOWED.matches(e.name)) File(to, e.name).apply { parentFile!!.mkdirs() }.outputStream().use { zip.copyAtMost(it) }
            }
        }
        return data ?: error("no data in this file")
    }

    private fun InputStream.copyAtMost(out: OutputStream) { val b = ByteArray(64 * 1024); var all = 0L; while (true) { val n = read(b); if (n < 0) break; all += n; require(all <= MOST); out.write(b, 0, n) } }
    private fun InputStream.readNBytesCompat(b: ByteArray): Int { var at = 0; while (at < b.size) { val n = read(b, at, b.size - at); if (n < 0) break; at += n }; return at }
    private fun InputStream.skipNBytesCompat(n: Int) { readNBytesCompat(ByteArray(n)) }

    private fun cipher(mode: Int, key: BackupKey, iv: ByteArray, number: Int, last: Boolean) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, SecretKeySpec(key.key, "AES"), GCMParameterSpec(128, iv)); updateAAD(ByteBuffer.allocate(5).putInt(number).put(if (last) 1 else 0).array())
    }

    private class Sealed(out: OutputStream, private val key: BackupKey) : OutputStream() {
        private val out = DataOutputStream(out); private val random = SecureRandom()
        private val piece = ByteArray(PIECE); private var at = 0; private var number = 0; private var closed = false
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
        override fun write(b: ByteArray, off: Int, len: Int) { var i = off; while (i < off + len) { if (at == PIECE) flushPiece(false); val n = minOf(PIECE - at, off + len - i); b.copyInto(piece, at, i, i + n); at += n; i += n } }
        private fun flushPiece(last: Boolean) {
            val iv = ByteArray(12).also { random.nextBytes(it) }; val sealed = cipher(Cipher.ENCRYPT_MODE, key, iv, number++, last).doFinal(piece, 0, at)
            out.writeByte(if (last) 1 else 0); out.writeInt(sealed.size); out.write(iv); out.write(sealed); at = 0
        }
        override fun close() { if (!closed) { closed = true; flushPiece(true); out.close() } }
    }

    private class Opened(input: InputStream, private val key: BackupKey) : InputStream() {
        private val input = DataInputStream(input); private var piece = ByteArray(0); private var at = 0; private var number = 0; private var done = false
        private fun fill(): Boolean {
            while (at == piece.size) {
                if (done) return false
                val last = input.readByte().toInt() == 1; val size = input.readInt(); require(size in 16..PIECE + 16)
                val iv = ByteArray(12).also { input.readFully(it) }; val sealed = ByteArray(size).also { input.readFully(it) }
                piece = try { cipher(Cipher.DECRYPT_MODE, key, iv, number, last).doFinal(sealed) } catch (e: AEADBadTagException) { throw if (number == 0) WrongPassword() else IllegalStateException("damaged") }
                at = 0; number++; done = last
            }
            return true
        }
        override fun read(): Int = if (fill()) piece[at++].toInt() and 255 else -1
        override fun read(b: ByteArray, off: Int, len: Int): Int { if (len == 0) return 0; if (!fill()) return -1; val n = minOf(len, piece.size - at); piece.copyInto(b, off, at, at + n); at += n; return n }
    }
}
