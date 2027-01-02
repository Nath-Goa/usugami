package io.github.nath_goa.usugami

import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import androidx.core.graphics.createBitmap
import androidx.test.platform.app.InstrumentationRegistry
import io.github.nath_goa.usugami.core.isOutOfSpace
import io.github.nath_goa.usugami.data.files.synced
import io.github.nath_goa.usugami.data.image.ImageFormat
import io.github.nath_goa.usugami.data.image.PageCropper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** The file refuses a write or a sync with an error number. Android gives the writer the reason in words. */
class FullStorageDeviceTest {

    @Test fun aFullStorageIsKnownWhicheverWayTheFileIsWritten() {
        writes(OsConstants.ENOSPC, full = true)
    }

    @Test fun aWriteThatFailsForAnotherReasonDoesntCount() {
        writes(OsConstants.EIO, full = false)
    }

    @Test fun aFullStorageIsKnownEvenWhenOnlyTheSyncFails() {
        sync(OsConstants.ENOSPC, full = true)
        sync(OsConstants.EIO, full = false)
    }

    private fun writes(errno: Int, full: Boolean) = withFile(errno) { out, refused ->
        val bytes = byteArrayOf(1)
        fun checkWrite(method: String, failure: Throwable) {
            assertEquals(method, 1, refused.getAndSet(0))
            checkFailure(method, failure, errno, full)
        }
        checkWrite("FileOutputStream", assertThrows(IOException::class.java) { out.write(bytes) })
        checkWrite("FileChannel", assertThrows(IOException::class.java) { out.channel.write(ByteBuffer.wrap(bytes)) })
        checkWrite("Os.write", assertThrows(ErrnoException::class.java) { Os.write(out.fd, bytes, 0, bytes.size) })

        val page = createBitmap(8, 8)
        try {
            for (format in ImageFormat.entries) {
                val failure = assertThrows(IOException::class.java) { PageCropper.writePage(out, page, format) }
                // The encoder can write the picture in parts.
                assertTrue("No $format write reached the file", refused.getAndSet(0) > 0)
                checkFailure("PageCropper $format", failure, errno, full)
            }
        } finally {
            page.recycle()
        }
    }

    private fun sync(errno: Int, full: Boolean) = withFile(errno, refuseSync = true) { out, refused ->
        val failure = assertThrows(IOException::class.java) { out.synced() }
        assertEquals(1, refused.get())
        checkFailure("fsync", failure, errno, full)
    }

    private fun checkFailure(method: String, failure: Throwable, errno: Int, full: Boolean) {
        val chain = generateSequence(failure) { it.cause }.joinToString("\n") { "${it.javaClass.name}: ${it.message}" }
        val detail = "$method with errno $errno\n$chain"
        generateSequence(failure) { it.cause }.filterIsInstance<ErrnoException>().forEach { assertEquals(detail, errno, it.errno) }
        assertEquals(detail, full, failure.isOutOfSpace())
    }

    private fun withFile(errno: Int, refuseSync: Boolean = false, test: (FileOutputStream, AtomicInteger) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val storage = checkNotNull(context.getSystemService(StorageManager::class.java))
        val released = CountDownLatch(1)
        val written = AtomicInteger()
        val refused = AtomicInteger()
        val callback = object : ProxyFileDescriptorCallback() {
            override fun onGetSize(): Long = written.get().toLong()
            override fun onWrite(offset: Long, size: Int, data: ByteArray): Int {
                if (refuseSync) {
                    written.addAndGet(size)
                    return size
                }
                refused.incrementAndGet()
                throw ErrnoException("write", errno)
            }
            override fun onFsync() {
                if (refuseSync) {
                    refused.incrementAndGet()
                    throw ErrnoException("fsync", errno)
                }
            }
            override fun onRelease() = released.countDown()
        }
        // The writer waits for each callback, so the file must answer on another thread.
        val thread = HandlerThread("FullStorage").apply { start() }
        try {
            storage.openProxyFileDescriptor(ParcelFileDescriptor.MODE_WRITE_ONLY, callback, Handler(thread.looper)).use { pfd ->
                val fd = pfd.fileDescriptor
                if (refuseSync) {
                    val bytes = byteArrayOf(1)
                    assertEquals(bytes.size, Os.write(fd, bytes, 0, bytes.size))
                    assertEquals(bytes.size, written.get())
                }
                FileOutputStream(fd).use { test(it, refused) }
            }
            // Android can send onRelease after close returns. Give it time before stopping the thread.
            released.await(5, TimeUnit.SECONDS)
        } finally {
            thread.quitSafely()
            thread.join()
        }
    }
}
