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

    @Test
    fun tinkerStamp_changesWhenHotPatchDirectoryMutates() {
        val dataDir = tempFolder.newFolder("host_data")
        val initialStamp = DexMethodCache.computeTinkerStamp(dataDir)
        assertEquals("0", initialStamp)

        val tinkerDir = File(dataDir, "tinker").apply { mkdirs() }
        val patchInfo = File(tinkerDir, "patch.info").apply { writeText("old=0\nnew=abc\n") }
        val patchedStamp = DexMethodCache.computeTinkerStamp(dataDir)
        assertTrue(patchedStamp != initialStamp)

        patchInfo.writeText("old=abc\nnew=def12345\n")
        patchInfo.setLastModified(patchInfo.lastModified() + 5_000L)
        val updatedStamp = DexMethodCache.computeTinkerStamp(dataDir)
        assertTrue(updatedStamp != patchedStamp)
    }

    @Test
    fun executableDescriptorCodec_preservesSemicolonsAndEmptySentinel() {
        val descriptors = listOf(
            "Lcom/tencent/mm/ui/LauncherUI;->onCreate(Landroid/os/Bundle;)V",
            "Lcom/tencent/mm/app/Worker;-><init>(Ljava/lang/String;)V",
        )
        val encoded = DexMethodCache.encodeExecutableDescriptors(descriptors)
        assertEquals(descriptors, DexMethodCache.decodeExecutableDescriptors(encoded))

        val emptyEncoded = DexMethodCache.encodeExecutableDescriptors(emptyList())
        assertEquals(DexMethodCache.EMPTY_LIST_SENTINEL, emptyEncoded)
        assertEquals(emptyList<String>(), DexMethodCache.decodeExecutableDescriptors(emptyEncoded))
        assertNull(DexMethodCache.decodeExecutableDescriptors(""))
    }

    @Test
    fun optionalAbsentSentinel_persistsUntilFingerprintChange() {
        val cacheDir = tempFolder.newFolder("code_cache_opt")
        val cacheV1 = DexMethodCache.forTesting(cacheDir, "200_1000_25")
        cacheV1.putRaw("m_w3", DexMethodCache.OPTIONAL_ABSENT_SENTINEL)

        val reloaded = DexMethodCache.forTesting(cacheDir, "200_1000_25")
        assertEquals(DexMethodCache.OPTIONAL_ABSENT_SENTINEL, reloaded.getRaw("m_w3"))
        assertNull(reloaded.tryLoadCached("m_w3", DexMethodCacheTest::class.java.classLoader))
        assertEquals(DexMethodCache.OPTIONAL_ABSENT_SENTINEL, reloaded.getRaw("m_w3"))

        val invalidated = DexMethodCache.forTesting(cacheDir, "201_2000_25")
        assertNull(invalidated.getRaw("m_w3"))
    }

    @Test
    fun tryLoadCached_preservesUnresolvedEntryWhenInvalidateOnFailureIsFalse() {
        val cacheDir = tempFolder.newFolder("code_cache_defer")
        val descriptor = "Lcom/example/SecondaryDexMissing;->foo()V"
        val writer = DexMethodCache.forTesting(cacheDir, "300_1000_25")
        writer.putRaw("m_w1", descriptor)

        val reader = DexMethodCache.forTesting(cacheDir, "300_1000_25")
        val cl = DexMethodCacheTest::class.java.classLoader!!

        assertNull(reader.tryLoadCached("m_w1", cl, invalidateOnFailure = false))
        assertEquals(descriptor, reader.getRaw("m_w1"))

        assertNull(reader.tryLoadCached("m_w1", cl, invalidateOnFailure = true))
        assertNull(reader.getRaw("m_w1"))
    }

    @Test
    fun findOrLoadBatch_returnsCachedRequiredAndOptionalMethodsWithoutDexKit() {
        val cacheDir = tempFolder.newFolder("code_cache_batch")
        val writer = DexMethodCache.forTesting(cacheDir, "400_1000_25")
        val targetDescriptor =
            "Lio/github/ezta23x/impadultra/core/DexMethodCacheTest\$BatchFixture;->sample()Z"
        writer.putRaw("m_req", targetDescriptor)
        writer.putRaw("m_opt_absent", DexMethodCache.OPTIONAL_ABSENT_SENTINEL)

        val reader = DexMethodCache.forTesting(cacheDir, "400_1000_25")
        val cl = DexMethodCacheTest::class.java.classLoader!!
        val resolved = reader.findOrLoadBatch(
            classLoader = cl,
            finders = mapOf("m_req" to { error("required finder must not run on cache hit") }),
            optionalFinders = mapOf(
                "m_opt_absent" to { error("optional finder must not run on absent sentinel hit") },
            ),
        )

        assertEquals(
            BatchFixture::class.java.getDeclaredMethod("sample"),
            resolved.methods.getValue("m_req"),
        )
        assertNull(resolved.optionalMethods.getValue("m_opt_absent"))
        assertTrue(resolved.optionalMethods.containsKey("m_opt_absent"))
    }

    @Suppress("unused")
    private class BatchFixture {
        fun sample(): Boolean = true
    }
}
