package com.lifora.core.security

import com.lifora.core.security.vault.VaultCrypto
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password encryption for full backups, streamed in 1 MiB chunks so large backups never sit in memory.
 *
 * File: "LFBK" | version | iterations | salt(16) | nonce prefix(8) | chunks.
 * Chunk: length(int) | AES-256-GCM(chunk), nonce = prefix + counter, AAD = counter + last-chunk flag.
 * A cut-off, reordered or changed file fails to open.
 */
object BackupCrypto {
    private val MAGIC = byteArrayOf('L'.code.toByte(), 'F'.code.toByte(), 'B'.code.toByte(), 'K'.code.toByte())
    private const val VERSION = 1
    const val CHUNK = 1 shl 20

    /** A key made from the backup password (kept on the phone, encrypted, so automatic backups need no typing). */
    class Key(val key: ByteArray, val salt: ByteArray, val iterations: Int) {
        fun encode(): ByteArray = ByteBuffer.allocate(4 + 16 + 32).putInt(iterations).put(salt).put(key).array()

        companion object {
            fun decode(b: ByteArray): Key = ByteBuffer.wrap(b).let { bb ->
                val it = bb.int
                val salt = ByteArray(16).also { s -> bb.get(s) }
                val key = ByteArray(32).also { k -> bb.get(k) }
                Key(key, salt, it)
            }
        }
    }

    class WrongPasswordException : Exception("wrong password or damaged backup")

    fun newKey(password: CharArray, iterations: Int = VaultCrypto.PASSWORD_ITERATIONS): Key {
        val salt = VaultCrypto.randomBytes(16)
        return Key(VaultCrypto.deriveKey(password, salt, iterations), salt, iterations)
    }

    fun encrypt(key: Key, input: InputStream, output: OutputStream) {
        val out = DataOutputStream(output)
        out.write(MAGIC)
        out.writeByte(VERSION)
        out.writeInt(key.iterations)
        out.write(key.salt)
        val prefix = VaultCrypto.randomBytes(8)
        out.write(prefix)
        val buf = ByteArray(CHUNK)
        var counter = 0
        var current = readFully(input, buf)
        while (true) {
            // Look ahead one chunk so the last one can be marked.
            val next = ByteArray(CHUNK)
            val nextLen = if (current == CHUNK) readFully(input, next) else 0
            val last = nextLen == 0
            val sealed = cipher(Cipher.ENCRYPT_MODE, key.key, prefix, counter, last).doFinal(buf, 0, current)
            out.writeInt(sealed.size)
            out.write(sealed)
            if (last) break
            System.arraycopy(next, 0, buf, 0, nextLen)
            current = nextLen
            counter++
        }
        out.flush()
    }

    /** Reads the salt and iteration count so the key can be derived from the typed password. */
    fun header(input: InputStream): Pair<ByteArray, Int> {
        val inp = DataInputStream(input)
        val magic = ByteArray(4).also { inp.readFully(it) }
        if (!magic.contentEquals(MAGIC) || inp.readUnsignedByte() != VERSION) throw WrongPasswordException()
        val iterations = inp.readInt()
        val salt = ByteArray(16).also { inp.readFully(it) }
        return salt to iterations
    }

    /** [input] must be positioned after [header]. */
    fun decrypt(key: ByteArray, input: InputStream, output: OutputStream) {
        val inp = DataInputStream(input)
        val prefix = ByteArray(8).also { inp.readFully(it) }
        var counter = 0
        while (true) {
            val len = try { inp.readInt() } catch (e: EOFException) { throw WrongPasswordException() }
            if (len < 16 || len > CHUNK + 16) throw WrongPasswordException()
            val sealed = ByteArray(len).also { inp.readFully(it) }
            // A chunk is the last one only if it says so; try "last" when the stream ends here.
            val atEnd = inp.available() == 0 && peekEnd(inp)
            val plain = try {
                cipher(Cipher.DECRYPT_MODE, key, prefix, counter, atEnd).doFinal(sealed)
            } catch (e: Exception) {
                throw WrongPasswordException()
            }
            output.write(plain)
            if (atEnd) break
            counter++
        }
        output.flush()
    }

    private fun peekEnd(inp: DataInputStream): Boolean {
        inp.mark(1)
        val b = inp.read()
        if (b == -1) return true
        inp.reset()
        return false
    }

    private fun cipher(mode: Int, key: ByteArray, prefix: ByteArray, counter: Int, last: Boolean): Cipher {
        val nonce = ByteBuffer.allocate(12).put(prefix).putInt(counter).array()
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            updateAAD(ByteBuffer.allocate(5).putInt(counter).put(if (last) 1 else 0).array())
        }
    }

    private fun readFully(input: InputStream, buf: ByteArray): Int {
        var n = 0
        while (n < buf.size) {
            val r = input.read(buf, n, buf.size - n)
            if (r < 0) break
            n += r
        }
        return n
    }
}
