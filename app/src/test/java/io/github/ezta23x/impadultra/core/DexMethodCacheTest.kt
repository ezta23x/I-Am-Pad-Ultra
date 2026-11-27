package io.github.ezta23x.impadultra.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DexMethodCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun cache_persistsAcrossInstancesAndInvalidatesOnFingerprintChange() {
        val cacheDir = tempFolder.newFolder("code_cache")
        val cacheV1 = DexMethodCache.forTesting(cacheDir, "100_1000_18")
        cacheV1.putRaw("m_q1", "Lcom/example/A;->foo()V")
        assertEquals("Lcom/example/A;->foo()V", cacheV1.getRaw("m_q1"))

        val cacheFile = File(cacheDir, DexMethodCache.CACHE_FILE_NAME)
        assertTrue(cacheFile.isFile)

        val cacheV1Reloaded = DexMethodCache.forTesting(cacheDir, "100_1000_18")
        assertEquals("Lcom/example/A;->foo()V", cacheV1Reloaded.getRaw("m_q1"))

        val cacheV2 = DexMethodCache.forTesting(cacheDir, "101_2000_18")
        assertNull(cacheV2.getRaw("m_q1"))
    }
}
