package com.tb321fu.nerodualboot

import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Android sparse image → raw (simg2img). */
object SparseImage {
    private const val MAGIC = 0xED26FF3A.toInt()

    fun isSparse(file: File): Boolean {
        if (!file.isFile || file.length() < 28) return false
        FileInputStream(file).use { input ->
            val hdr = ByteArray(4)
            if (input.read(hdr) != 4) return false
            return ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN).int == MAGIC
        }
    }

    fun unsparse(input: File, output: File, onProgress: ((Long, Long) -> Unit)? = null) {
        FileInputStream(input).use { fis ->
            val hdr = ByteArray(28)
            check(fis.read(hdr) == 28) { "short sparse header" }
            val bb = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN)
            check(bb.int == MAGIC) { "not a sparse image" }
            bb.short; bb.short // major/minor
            val fileHdrSz = bb.short.toInt() and 0xffff
            val chunkHdrSz = bb.short.toInt() and 0xffff
            val blkSz = bb.int
            val totalBlocks = bb.int.toLong() and 0xffffffffL
            val totalChunks = bb.int
            require(fileHdrSz >= 28 && chunkHdrSz >= 12) { "bad sparse header sizes" }
            if (fileHdrSz > 28) fis.skip((fileHdrSz - 28).toLong())

            output.parentFile?.mkdirs()
            RandomAccessFile(output, "rw").use { raf ->
                raf.setLength(totalBlocks * blkSz)
                var outBlock = 0L
                val rawBuf = ByteArray(minOf(blkSz * 64, 8 * 1024 * 1024))
                repeat(totalChunks) {
                    val ch = ByteArray(chunkHdrSz)
                    check(fis.read(ch) == chunkHdrSz) { "short chunk header" }
                    val cb = ByteBuffer.wrap(ch).order(ByteOrder.LITTLE_ENDIAN)
                    val type = cb.short.toInt() and 0xffff
                    cb.short
                    val chunkBlocks = cb.int.toLong() and 0xffffffffL
                    val totalSz = cb.int.toLong() and 0xffffffffL
                    val dataBytes = totalSz - chunkHdrSz
                    when (type) {
                        0xCAC1 -> { // RAW
                            var left = dataBytes
                            raf.seek(outBlock * blkSz)
                            while (left > 0) {
                                val n = fis.read(rawBuf, 0, minOf(rawBuf.size.toLong(), left).toInt())
                                check(n > 0) { "EOF in RAW chunk" }
                                raf.write(rawBuf, 0, n)
                                left -= n
                            }
                        }
                        0xCAC2 -> { // FILL
                            check(dataBytes == 4L) { "bad FILL" }
                            val fill = ByteArray(4)
                            check(fis.read(fill) == 4)
                            raf.seek(outBlock * blkSz)
                            val chunk = ByteArray(blkSz)
                            for (i in 0 until blkSz step 4) {
                                fill.copyInto(chunk, i)
                            }
                            repeat(chunkBlocks.toInt()) { raf.write(chunk) }
                        }
                        0xCAC3 -> { // DONT_CARE
                            // already zero from setLength
                        }
                        0xCAC4 -> { // CRC32 — skip payload
                            if (dataBytes > 0) fis.skip(dataBytes)
                        }
                        else -> error("unknown sparse chunk 0x${type.toString(16)}")
                    }
                    outBlock += chunkBlocks
                    onProgress?.invoke(outBlock, totalBlocks)
                }
                check(outBlock == totalBlocks) { "sparse block count mismatch" }
            }
        }
    }

    /** If sparse, unsparse to sibling .raw; else return input. */
    fun ensureRaw(file: File, workDir: File, log: (String) -> Unit): File {
        if (!isSparse(file)) return file
        val out = File(workDir, file.nameWithoutExtension + ".raw")
        log("Unsparsing ${file.name} → ${out.name}…")
        unsparse(file, out) { done, total ->
            if (done % 1024L == 0L || done == total) {
                log("  sparse %d/%d blocks".format(done, total))
            }
        }
        return out
    }
}
