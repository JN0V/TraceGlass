package io.github.jn0v.traceglass.feature.tracing

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import android.util.Size
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException

/**
 * Issue #98: a file that copies but is no readable picture is checked before it replaces the
 * copy stored before ([ImageFileHelper.copyImageToInternal]'s isPicture), and
 * [ImageFileHelper.isDecodablePicture] answers what Android's decoder says of it.
 */
class ImageFileHelperDecodeCheckTest {

    @TempDir
    lateinit var tempDir: File

    private lateinit var context: Context
    private lateinit var resolver: ContentResolver
    private val good: Uri = mockk(name = "content://picker/good.jpg")
    private val damaged: Uri = mockk(name = "content://picker/damaged.jpg")
    private val stored = mutableListOf<File>()

    @BeforeEach
    fun setUp() {
        resolver = mockk()
        context = mockk {
            every { contentResolver } returns resolver
            every { filesDir } returns tempDir
        }
        every { resolver.getType(any()) } returns "image/jpeg"
        every { resolver.openInputStream(good) } answers { ByteArrayInputStream(byteArrayOf(1, 2)) }
        every { resolver.openInputStream(damaged) } answers { ByteArrayInputStream(byteArrayOf(9)) }
        mockkStatic(Uri::class)
        mockkStatic(Log::class)
        mockkStatic(ImageDecoder::class)
        every { Log.w(any(), any<String>()) } returns 0
        every { Log.w(any(), any<String>(), any()) } returns 0
        every { Uri.fromFile(any()) } answers { stored.add(firstArg()); mockk(name = "file://${firstArg<File>().name}") }
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(Uri::class)
        unmockkStatic(Log::class)
        unmockkStatic(ImageDecoder::class)
    }

    @Test
    fun `a copy that is no picture is refused and the copy before stays`() {
        val isPicture = { file: File -> file.readBytes().toList() == listOf<Byte>(1, 2) }
        val first = ImageFileHelper.copyImageToInternal(context, good, isPicture)
        assertNotNull(first)
        val firstFile = stored.single()

        val second = ImageFileHelper.copyImageToInternal(context, damaged, isPicture)

        assertNull(second)
        assertEquals(1, stored.size, "no address is made for a file that is no picture")
        assertTrue(firstFile.exists())
        assertEquals(listOf<Byte>(1, 2), firstFile.readBytes().toList())
        assertEquals(listOf(firstFile.name), tempDir.list()!!.toList(), "no temporary file is left")
    }

    @Test
    fun `the check reads the copied bytes before the rename`() {
        val seen = mutableListOf<List<Byte>>()
        ImageFileHelper.copyImageToInternal(context, damaged) { file -> seen.add(file.readBytes().toList()); false }

        assertEquals(listOf(listOf<Byte>(9)), seen)
        assertTrue(stored.isEmpty())
    }

    @Test
    fun `a file the decoder refuses is no readable picture`() {
        val file = File(tempDir, "cut.jpg").apply { writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte())) }
        val source = mockk<ImageDecoder.Source>()
        every { ImageDecoder.createSource(file) } returns source
        every { ImageDecoder.decodeBitmap(source, any()) } throws IOException("incomplete image")

        assertFalse(ImageFileHelper.isDecodablePicture(file))
    }

    @Test
    fun `a file the decoder cannot open is no readable picture`() {
        val file = File(tempDir, "empty.jpg").apply { writeBytes(byteArrayOf()) }
        every { ImageDecoder.createSource(file) } throws IllegalArgumentException("no data")

        assertFalse(ImageFileHelper.isDecodablePicture(file))
    }

    @Test
    fun `a file the decoder reads whole is a picture, decoded small`() {
        val file = File(tempDir, "good.jpg").apply { writeBytes(byteArrayOf(1)) }
        val source = mockk<ImageDecoder.Source>()
        val bitmap = mockk<Bitmap>(relaxed = true)
        val listener = slot<ImageDecoder.OnHeaderDecodedListener>()
        every { ImageDecoder.createSource(file) } returns source
        every { ImageDecoder.decodeBitmap(source, capture(listener)) } returns bitmap

        assertTrue(ImageFileHelper.isDecodablePicture(file))

        val decoder = mockk<ImageDecoder>(relaxed = true)
        val info = mockk<ImageDecoder.ImageInfo> {
            every { size } returns mockk<Size> {
                every { width } returns 4000
                every { height } returns 3000
            }
        }
        listener.captured.onHeaderDecoded(decoder, info, source)
        verify { decoder.setTargetSampleSize(4) }
        verify { bitmap.recycle() }
    }
}
