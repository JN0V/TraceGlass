package io.github.jn0v.traceglass.feature.tracing

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.File

/** The stored picture's name: reference_image_<millis><ext>, the extension rule kept. */
class ImageFileHelperNamingTest {

    @TempDir
    lateinit var tempDir: File

    private lateinit var context: Context
    private lateinit var resolver: ContentResolver
    private val source: Uri = mockk(name = "content://picker/A")
    private val stored = mutableListOf<File>()

    @BeforeEach
    fun setUp() {
        resolver = mockk()
        context = mockk {
            every { contentResolver } returns resolver
            every { filesDir } returns tempDir
        }
        every { resolver.openInputStream(source) } answers { ByteArrayInputStream(byteArrayOf(1, 2, 3)) }
        mockkStatic(Uri::class)
        every { Uri.fromFile(any()) } answers { stored.add(firstArg()); mockk() }
    }

    @AfterEach
    fun tearDown() = unmockkStatic(Uri::class)

    @Test
    fun `a jpeg is stored as reference_image_n jpg`() = storesAs("image/jpeg", ".jpg")

    @Test
    fun `a png is stored as reference_image_n png`() = storesAs("image/png", ".png")

    @Test
    fun `a webp is stored as reference_image_n webp`() = storesAs("image/webp", ".webp")

    @Test
    fun `another type is stored as reference_image_n jpg`() = storesAs("image/gif", ".jpg")

    private fun storesAs(mime: String, ext: String) {
        every { resolver.getType(source) } returns mime
        val before = System.currentTimeMillis()

        ImageFileHelper.copyImageToInternal(context, source)

        val file = stored.single()
        val match = Regex("""reference_image_(\d+)\Q$ext\E""").matchEntire(file.name)
        assertTrue(match != null, "unexpected name ${file.name}")
        assertTrue(match!!.groupValues[1].toLong() >= before)
        assertEquals(listOf(file.name), tempDir.list()!!.toList(), "no temporary file is left")
        assertEquals(listOf<Byte>(1, 2, 3), file.readBytes().toList())
    }
}
