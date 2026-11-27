package com.tb321fu.nerodualboot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GptSplitTest {
    @Test
    fun splitsFixtureDump() {
        val fixtures = File("../tests/fixtures")
        // When run from installer-app/, fixtures live next door
        val root = sequenceOf(
            File("tests/fixtures"),
            File("../tests/fixtures"),
            File("../../tests/fixtures")
        ).firstOrNull { File(it, "gpt_primary.bin").isFile } ?: return

        val prim = File(root, "gpt_primary.bin").readBytes().copyOf(6 * 4096)
        val bak = File(root, "gpt_backup.bin").readBytes().copyOf(5 * 4096)
        val (outP, outB) = GptSplit.split(prim, bak, 128, 288)
        assertEquals(6 * 4096, outP.size)
        assertEquals(5 * 4096, outB.size)
        assertTrue(outP.copyOfRange(4096, 4104).contentEquals("EFI PART".toByteArray()))
    }
}
