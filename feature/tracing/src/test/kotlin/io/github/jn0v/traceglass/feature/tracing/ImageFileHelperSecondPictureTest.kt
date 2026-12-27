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
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.File

/** The issue's reproduction (#66): two JPEGs stored the way the picker's result is stored. */
class ImageFileHelperSecondPictureTest {

    @TempDir
    lateinit var filesDir: File

    private lateinit var context: Context
    private lateinit var resolver: ContentResolver
    private val pickedA: Uri = mockk(name = "content://picker/A")
    private val pickedB: Uri = mockk(name = "content://picker/B")
    /** Like android.net.Uri: two addresses of the same file are equal. */
    private val addresses = mutableMapOf<String, Uri>()
    private val storedPaths = mutableListOf<String>()

    @BeforeEach
    fun setUp() {
        resolver = mockk()
        context = mockk {
            every { contentResolver } returns resolver
            every { filesDir } returns this@ImageFileHelperSecondPictureTest.filesDir
        }
        every { resolver.getType(any()) } returns "image/jpeg"
        every { resolver.openInputStream(pickedA) } answers { ByteArrayInputStream(byteArrayOf(0xA)) }
        every { resolver.openInputStream(pickedB) } answers { ByteArrayInputStream(byteArrayOf(0xB)) }
        mockkStatic(Uri::class)
        every { Uri.fromFile(any()) } answers {
            val path = firstArg<File>().absolutePath
            storedPaths.add(path)
            addresses.getOrPut(path) { mockk(name = "file://$path") }
        }
    }

    @AfterEach
    fun tearDown() = unmockkStatic(Uri::class)

    @Test
    fun `a second jpeg picture gets an address of its own`() {
        val first = ImageFileHelper.copyImageToInternal(context, pickedA)
        val second = ImageFileHelper.copyImageToInternal(context, pickedB)

        assertEquals(0xB.toByte(), File(storedPaths[1]).readBytes().single(), "the second picture's bytes are stored")
        assertNotEquals(first, second, "second picture stored at ${storedPaths[1]}, first at ${storedPaths[0]}")
        assertEquals(listOf(File(storedPaths[1]).name), filesDir.list()!!.toList(), "only the second picture's file is kept")
    }
}
