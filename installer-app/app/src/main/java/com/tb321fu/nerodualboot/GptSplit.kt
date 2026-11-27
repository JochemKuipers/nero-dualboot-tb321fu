package com.tb321fu.nerodualboot

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.zip.CRC32

/** Offline GPT split matching tools/gpt_split.py (4096-byte LBA). */
object GptSplit {
    private const val BS = 4096
    private val ESP_TYPE = uuidBytes("c12a7328-f81f-11d2-ba4b-00a0c93ec93b")
    private val LINUX_TYPE = uuidBytes("0fc63daf-8483-4772-8e79-3d69d8477de4")

    data class Result(
        val userdata: String,
        val esp: String,
        val root: String,
        val backupBlock: Long
    )

    fun split(
        primary: ByteArray,
        backup: ByteArray,
        androidGib: Int,
        espMib: Int,
        minRootGib: Int = 32
    ): Pair<ByteArray, ByteArray> {
        require(primary.size == 6 * BS) { "expected 6-block primary" }
        require(backup.size == 5 * BS) { "expected 5-block backup" }

        val h = parseHeader(primary, BS)
        require(h.sig.contentEquals("EFI PART".toByteArray())) { "primary GPT signature invalid" }
        require(headerCrcOk(primary, BS)) { "primary GPT header CRC invalid" }
        require(h.elba == 2L && h.esz == 128 && h.n * h.esz <= 4 * BS) { "unexpected GPT geometry" }

        val ents = primary.copyOfRange(2 * BS, 2 * BS + h.n * h.esz)
        require(crc32(ents) == h.ecrc) { "primary entry CRC mismatch" }
        require(backup.copyOfRange(4 * BS, 4 * BS + 8).contentEquals("EFI PART".toByteArray())) {
            "backup GPT signature invalid"
        }
        require(backup.copyOfRange(0, h.n * h.esz).contentEquals(ents)) { "backup GPT does not match primary" }

        val list = listEntries(ents, h.n, h.esz)
        val names = list.map { it.name }
        require("debian_esp" !in names && "debian_root" !in names) { "already split" }
        val ud = list.filter { it.name == "userdata" }
        require(ud.size == 1) { "userdata not found exactly once" }
        val (idx, _, first, last) = ud[0]
        require(last == h.last && list.maxOf { it.last } == last) { "userdata is not the last partition" }

        val udEnd = first + ((androidGib.toLong() shl 30) / BS) - 1
        val espF = (udEnd + 1 + 255) / 256 * 256
        val espL = espF + ((espMib.toLong() shl 20) / BS) - 1
        val rootF = espL + 1
        val rootL = h.last
        val rootGib = (rootL - rootF + 1) * BS / (1L shl 30).toDouble()
        require(rootGib >= minRootGib) { "debian_root would be only %.1f GiB".format(rootGib) }

        val E = ents.copyOf()
        putLong(E, idx * 128 + 40, udEnd)
        val used = list.map { it.index }.toSet()
        val free = (0 until h.n).filter { it !in used }
        require(free.size >= 2) { "no free GPT entries" }
        makeEntry(ESP_TYPE, espF, espL, "debian_esp").copyInto(E, free[0] * 128)
        makeEntry(LINUX_TYPE, rootF, rootL, "debian_root").copyInto(E, free[1] * 128)
        val ecrc = crc32(E)

        fun header(cur: Long, alt: Long, elba: Long): ByteArray {
            val hd = primary.copyOfRange(BS, BS + 92).copyOf()
            putLong(hd, 24, cur)
            putLong(hd, 32, alt)
            putLong(hd, 72, elba)
            putInt(hd, 88, ecrc)
            putInt(hd, 16, 0)
            putInt(hd, 16, crc32(hd))
            return hd.copyOf(BS)
        }

        val blk = ByteArray(4 * BS).also { E.copyInto(it) }
        val outPrim = ByteArray(6 * BS)
        primary.copyInto(outPrim, 0, 0, BS)
        header(h.cur, h.alt, 2).copyInto(outPrim, BS)
        blk.copyInto(outPrim, 2 * BS)

        val outBak = ByteArray(5 * BS)
        blk.copyInto(outBak, 0)
        header(h.alt, h.cur, h.alt - 4).copyInto(outBak, 4 * BS)

        return outPrim to outBak
    }

    fun describe(primary: ByteArray, androidGib: Int, espMib: Int): Result {
        val h = parseHeader(primary, BS)
        val ents = primary.copyOfRange(2 * BS, 2 * BS + h.n * h.esz)
        val ud = listEntries(ents, h.n, h.esz).first { it.name == "userdata" }
        val udEnd = ud.first + ((androidGib.toLong() shl 30) / BS) - 1
        val espF = (udEnd + 1 + 255) / 256 * 256
        val espL = espF + ((espMib.toLong() shl 20) / BS) - 1
        val rootF = espL + 1
        val rootL = h.last
        fun gib(a: Long, b: Long) = (b - a + 1) * BS / (1L shl 30).toDouble()
        fun mib(a: Long, b: Long) = (b - a + 1) * BS / (1L shl 20).toDouble()
        return Result(
            userdata = "%.3f GiB".format(gib(ud.first, udEnd)),
            esp = "%.0f MiB".format(mib(espF, espL)),
            root = "%.3f GiB".format(gib(rootF, rootL)),
            backupBlock = h.alt - 4
        )
    }

    fun writeFiles(outPrimary: File, outBackup: File, primary: ByteArray, backup: ByteArray) {
        outPrimary.writeBytes(primary)
        outBackup.writeBytes(backup)
    }

    private data class Hdr(
        val sig: ByteArray, val cur: Long, val alt: Long, val first: Long, val last: Long,
        val elba: Long, val n: Int, val esz: Int, val ecrc: Int, val hsz: Int
    )

    private data class Ent(val index: Int, val name: String, val first: Long, val last: Long)

    private fun parseHeader(blob: ByteArray, off: Int): Hdr {
        val b = ByteBuffer.wrap(blob, off, 92).order(ByteOrder.LITTLE_ENDIAN)
        val sig = ByteArray(8).also { b.get(it) }
        b.int // rev
        val hsz = b.int
        b.int // header crc (validated separately)
        b.int // reserved
        val cur = b.long
        val alt = b.long
        val first = b.long
        val last = b.long
        b.position(b.position() + 16) // disk guid
        val elba = b.long
        val n = b.int
        val esz = b.int
        val ecrc = b.int
        return Hdr(sig, cur, alt, first, last, elba, n, esz, ecrc, hsz)
    }

    private fun headerCrcOk(blob: ByteArray, off: Int): Boolean {
        val h = blob.copyOfRange(off, off + 92)
        val stored = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN).getInt(16)
        putInt(h, 16, 0)
        return crc32(h) == stored
    }

    private fun listEntries(ents: ByteArray, n: Int, esz: Int): List<Ent> {
        val out = ArrayList<Ent>()
        for (i in 0 until n) {
            val e = ents.copyOfRange(i * esz, (i + 1) * esz)
            if (e.copyOfRange(0, 16).all { it == 0.toByte() }) continue
            val bb = ByteBuffer.wrap(e).order(ByteOrder.LITTLE_ENDIAN)
            bb.position(32)
            val first = bb.long
            val last = bb.long
            val name = e.copyOfRange(56, 128).toString(Charsets.UTF_16LE).trimEnd('\u0000')
            out += Ent(i, name, first, last)
        }
        return out
    }

    private fun makeEntry(type: ByteArray, first: Long, last: Long, name: String): ByteArray {
        val buf = ByteArray(128)
        val bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
        bb.put(type)
        bb.put(uuidBytes(UUID.randomUUID().toString()))
        bb.putLong(first)
        bb.putLong(last)
        bb.putLong(0)
        val nb = name.toByteArray(Charsets.UTF_16LE)
        nb.copyInto(buf, 56, 0, minOf(nb.size, 72))
        return buf
    }

    private fun uuidBytes(s: String): ByteArray {
        val u = UUID.fromString(s)
        val bb = ByteBuffer.allocate(16).order(ByteOrder.BIG_ENDIAN)
        bb.putLong(u.mostSignificantBits)
        bb.putLong(u.leastSignificantBits)
        // GPT uses mixed-endian UUID (bytes_le for first 3 fields)
        val b = bb.array()
        fun swap(i: Int, j: Int) { val t = b[i]; b[i] = b[j]; b[j] = t }
        swap(0, 3); swap(1, 2); swap(4, 5); swap(6, 7)
        return b
    }

    private fun crc32(data: ByteArray): Int {
        val c = CRC32()
        c.update(data)
        return c.value.toInt()
    }

    private fun putInt(a: ByteArray, off: Int, v: Int) {
        ByteBuffer.wrap(a, off, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(v)
    }

    private fun putLong(a: ByteArray, off: Int, v: Long) {
        ByteBuffer.wrap(a, off, 8).order(ByteOrder.LITTLE_ENDIAN).putLong(v)
    }
}
