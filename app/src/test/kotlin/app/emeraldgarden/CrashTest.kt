package app.emeraldgarden

import org.junit.Assert.assertEquals
import org.junit.Test

class CrashTest {
    @Test fun findsTheNamesInACrashRecord() {
        val record = byteArrayOf(8, 1, 18, 7) + "SIGSEGV".toByteArray() + byteArrayOf(0, 34) + "/data/app/lib/libblastem_core.so".toByteArray() + byteArrayOf(3) + "vdp_run_context".toByteArray() + byteArrayOf(0) + "some other text".toByteArray()
        assertEquals("SIGSEGV\n/data/app/lib/libblastem_core.so\nvdp_run_context", Crash.places(record).replace("\"/data", "/data"))
    }
}
