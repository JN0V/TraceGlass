package io.github.jn0v.traceglass.feature.tracing

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.util.Log
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException

class ImageFileHelperTest {

    @TempDir
    lateinit var tempDir: File

    private lateinit var context: Context
    private lateinit var contentResolver: ContentResolver
    private val sourceUri: Uri = mockk(name = "sourceUri")

    /** Every File handed to Uri.fromFile, in order. */
    private val storedFiles = mutableListOf<File>()
    /** Like android.net.Uri: two addresses of the same file are equal. */
    private val addresses = mutableMapOf<String, Uri>()

    @BeforeEach
    fun setUp() {
        contentResolver = mockk()
        context = mockk {
            every { this@mockk.contentResolver } returns this@ImageFileHelperTest.contentResolver
            every { filesDir } returns tempDir
        }
        every { contentResolver.getType(any()) } returns "image/jpeg"
        mockkStatic(Uri::class)
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>(), any()) } returns 0
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(Uri::class)
        unmockkStatic(Log::class)
    }

    @Test
    fun `copies image bytes to internal storage file`() {
        val imageBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47) // PNG magic bytes
        every { contentResolver.openInputStream(sourceUri) } returns ByteArrayInputStream(imageBytes)
        val expectedUri = mockk<Uri>(name = "fileUri")
        every { Uri.fromFile(any()) } returns expectedUri

        val result = ImageFileHelper.copyImageToInternal(context, sourceUri)

        assertEquals(expectedUri, result)
        val outputFile = File(tempDir, "reference_image.jpg")
        assertTrue(outputFile.exists())
        assertEquals(imageBytes.toList(), outputFile.readBytes().toList())
    }

    @Test
    fun `returns null when openInputStream returns null`() {
        every { contentResolver.openInputStream(sourceUri) } returns null

        val result = ImageFileHelper.copyImageToInternal(context, sourceUri)

        assertNull(result)
    }

    @Test
    fun `returns null when openInputStream throws IOException`() {
        every { contentResolver.openInputStream(sourceUri) } throws IOException("permission denied")

        val result = ImageFileHelper.copyImageToInternal(context, sourceUri)

        assertNull(result)
    }

    @Test
    fun `returns null when openInputStream throws SecurityException`() {
        every { contentResolver.openInputStream(sourceUri) } throws SecurityException("no access")

        val result = ImageFileHelper.copyImageToInternal(context, sourceUri)

        assertNull(result)
    }

    @Test
    fun `overwrites existing reference image file`() {
        // Pre-create a file with old content
        val oldFile = File(tempDir, "reference_image.jpg")
        oldFile.writeBytes(byteArrayOf(0x01, 0x02))

        val newBytes = byteArrayOf(0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte())
        every { contentResolver.openInputStream(sourceUri) } returns ByteArrayInputStream(newBytes)
        val expectedUri = mockk<Uri>(name = "fileUri")
        every { Uri.fromFile(any()) } returns expectedUri

        val result = ImageFileHelper.copyImageToInternal(context, sourceUri)

        assertEquals(expectedUri, result)
        assertEquals(newBytes.toList(), oldFile.readBytes().toList())
    }

    @Test
    fun `uses png extension for png mime type`() {
        every { contentResolver.getType(sourceUri) } returns "image/png"
        val imageBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
        every { contentResolver.openInputStream(sourceUri) } returns ByteArrayInputStream(imageBytes)
        val expectedUri = mockk<Uri>(name = "fileUri")
        every { Uri.fromFile(any()) } returns expectedUri

        ImageFileHelper.copyImageToInternal(context, sourceUri)

        val outputFile = File(tempDir, "reference_image.png")
        assertTrue(outputFile.exists())
    }

    /** Uri.fromFile records each File and returns one address per path, as android.net.Uri compares. */
    private fun recordAddresses() {
        every { Uri.fromFile(any()) } answers {
            val file = firstArg<File>()
            storedFiles.add(file)
            addresses.getOrPut(file.absolutePath) { mockk(name = "file://${file.absolutePath}") }
        }
    }

    /** A JPEG the picker hands back, readable as many times as it is opened. */
    private fun pickedJpeg(name: String, bytes: ByteArray): Uri {
        val uri = mockk<Uri>(name = name)
        every { contentResolver.openInputStream(uri) } answers { ByteArrayInputStream(bytes) }
        return uri
    }

    private fun folderNames(): List<String> = tempDir.listFiles()!!.map { it.name }.sorted()

    /*
     * Second picture.
     * Given a JPEG picture shown over the camera (picture A stored first),
     * When I pick another JPEG picture (picture B), and then another (picture C),
     * Then the screen is told to show a new address, different from the first.
     * Clauses:
     * - both JPEG: the resolver answers image/jpeg for all (setup).
     * - a new address: the File handed to Uri.fromFile the second time is not
     *   the first one, and the returned Uris differ (assertNotEquals).
     * - new as in never used before: a third pick (C) gets a path different
     *   from both earlier ones, and the three Uris are pairwise different.
     *   A two-name toggle sends C back to A's path (and to its cached image).
     * - it is the picture picked: right after B is stored, its File holds B's
     *   bytes (checked before C is picked, since storing C may delete B's file);
     *   after C, the third File holds C's bytes.
     * Picks are a few milliseconds apart, as a person's picks are: a name
     * taken from the clock is new on each pick.
     * Cheapest cheat: return a fresh Uri object for the same file; refused, the
     * File handed to Uri.fromFile must differ, as android.net.Uri compares by path.
     */
    @Test
    fun `a second jpeg picture is stored under a new address`() {
        recordAddresses()
        val pictureA = pickedJpeg("content://picker/A", byteArrayOf(0x0A))
        val pictureB = pickedJpeg("content://picker/B", byteArrayOf(0x0B))
        val pictureC = pickedJpeg("content://picker/C", byteArrayOf(0x0C))

        val first = ImageFileHelper.copyImageToInternal(context, pictureA)
        Thread.sleep(5)
        val second = ImageFileHelper.copyImageToInternal(context, pictureB)

        assertEquals(2, storedFiles.size, "each picture is handed to Uri.fromFile")
        assertNotEquals(
            storedFiles[0].absolutePath, storedFiles[1].absolutePath,
            "the second picture must be stored under a file name not used by the first"
        )
        assertNotNull(second)
        assertNotEquals(first, second)
        assertEquals(listOf<Byte>(0x0B), storedFiles[1].readBytes().toList())

        Thread.sleep(5)
        val third = ImageFileHelper.copyImageToInternal(context, pictureC)

        assertEquals(3, storedFiles.size, "each picture is handed to Uri.fromFile")
        assertNotEquals(
            storedFiles[0].absolutePath, storedFiles[2].absolutePath,
            "the third picture must not reuse the first picture's file name"
        )
        assertNotEquals(
            storedFiles[1].absolutePath, storedFiles[2].absolutePath,
            "the third picture must not reuse the second picture's file name"
        )
        assertNotNull(third)
        assertNotEquals(first, third)
        assertNotEquals(second, third)
        assertEquals(listOf<Byte>(0x0C), storedFiles[2].readBytes().toList())
    }

    /*
     * Same picture again.
     * Given a picture shown (picture A stored),
     * When I pick the same file again,
     * Then it is stored and shown under a new address.
     * Clauses:
     * - same file: one picker Uri, the same bytes, picked twice (setup).
     * - stored: the second File exists and holds A's bytes.
     * - a new address: the second File's path differs from the first's,
     *   the returned Uris differ.
     * Cheapest cheat: skip the copy when the source is the same; refused, the
     * address must change.
     */
    @Test
    fun `the same picture picked again is stored under a new address`() {
        recordAddresses()
        val pictureA = pickedJpeg("content://picker/A", byteArrayOf(0x0A, 0x1A))

        val first = ImageFileHelper.copyImageToInternal(context, pictureA)
        val again = ImageFileHelper.copyImageToInternal(context, pictureA)

        assertEquals(2, storedFiles.size, "each pick is handed to Uri.fromFile")
        assertNotEquals(
            storedFiles[0].absolutePath, storedFiles[1].absolutePath,
            "picking the same file again must store it under a new file name"
        )
        assertNotNull(again)
        assertNotEquals(first, again)
        assertTrue(storedFiles[1].exists())
        assertEquals(listOf<Byte>(0x0A, 0x1A), storedFiles[1].readBytes().toList())
    }

    /*
     * One file kept.
     * Given two pictures picked one after the other (A then B),
     * When the second is stored,
     * Then the app's storage holds the second picture's file and no file of the first.
     * Clauses:
     * - holds the second's file: the folder lists exactly the File handed to
     *   Uri.fromFile for B (no temporary file either), holding B's bytes.
     * - no file of the first: the File handed to Uri.fromFile for A is gone.
     * Cheapest cheat: give B a new name but never delete A's file; refused by
     * the folder listing and by A's file being gone.
     */
    @Test
    fun `storing a second picture keeps its file only`() {
        recordAddresses()
        val pictureA = pickedJpeg("content://picker/A", byteArrayOf(0x0A))
        val pictureB = pickedJpeg("content://picker/B", byteArrayOf(0x0B))

        ImageFileHelper.copyImageToInternal(context, pictureA)
        ImageFileHelper.copyImageToInternal(context, pictureB)

        assertEquals(2, storedFiles.size, "each picture is handed to Uri.fromFile")
        assertEquals(listOf(storedFiles[1].name), folderNames())
        assertFalse(storedFiles[0].exists(), "the first picture's file ${storedFiles[0].name} must be deleted")
        assertEquals(listOf<Byte>(0x0B), storedFiles[1].readBytes().toList())
    }

    /*
     * Picture from the walkthrough.
     * Given a picture stored by the first-run walkthrough as reference_image.jpg,
     * When I pick another JPEG on the tracing screen,
     * Then the new picture has a new address and the walkthrough's file is gone.
     * Clauses:
     * - walkthrough's picture: reference_image.jpg written in filesDir (setup).
     * - a new address: the File handed to Uri.fromFile is not reference_image.jpg.
     * - the walkthrough's file is gone: reference_image.jpg no longer exists,
     *   the folder lists the new file alone, holding the new picture's bytes.
     * Cheapest cheat: keep overwriting reference_image.jpg; refused by the path check.
     */
    @Test
    fun `a picture after the walkthrough's gets a new address and replaces its file`() {
        recordAddresses()
        val walkthroughFile = File(tempDir, "reference_image.jpg")
        walkthroughFile.writeBytes(byteArrayOf(0x01, 0x02))
        val pictureB = pickedJpeg("content://picker/B", byteArrayOf(0x0B))

        val result = ImageFileHelper.copyImageToInternal(context, pictureB)

        assertNotNull(result)
        val stored = storedFiles.single()
        assertNotEquals(
            walkthroughFile.absolutePath, stored.absolutePath,
            "the new picture must not reuse the walkthrough's file name"
        )
        assertFalse(walkthroughFile.exists(), "the walkthrough's reference_image.jpg must be deleted")
        assertEquals(listOf(stored.name), folderNames())
        assertEquals(listOf<Byte>(0x0B), stored.readBytes().toList())
    }

    /*
     * Unreadable picture (kept).
     * Given a picture that cannot be read (picture A shown before it),
     * When I pick it,
     * Then nothing is stored and the picture shown before stays.
     * Clauses:
     * - cannot be read: openInputStream throws IOException (setup).
     * - nothing stored: the result is null, Uri.fromFile is not called again,
     *   the folder lists A's file alone.
     * - the picture before stays: A's file still exists with A's bytes.
     * Guard: the base already does this; it must keep doing it.
     */
    @Test
    fun `an unreadable picture stores nothing and keeps the picture before`() {
        recordAddresses()
        val pictureA = pickedJpeg("content://picker/A", byteArrayOf(0x0A))
        val unreadable = mockk<Uri>(name = "content://picker/unreadable")
        every { contentResolver.openInputStream(unreadable) } throws IOException("cannot read")

        assertNotNull(ImageFileHelper.copyImageToInternal(context, pictureA))
        val result = ImageFileHelper.copyImageToInternal(context, unreadable)

        assertNull(result)
        val before = storedFiles.single()
        assertEquals(listOf(before.name), folderNames())
        assertEquals(listOf<Byte>(0x0A), before.readBytes().toList())
    }
}
