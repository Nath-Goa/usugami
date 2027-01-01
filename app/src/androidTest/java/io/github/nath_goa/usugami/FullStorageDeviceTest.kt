package io.github.nath_goa.usugami

import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import androidx.test.platform.app.InstrumentationRegistry
import io.github.nath_goa.usugami.core.isOutOfSpace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** The file refuses each write with an error number. Android gives the writer the reason in words. */
class FullStorageDeviceTest {

    @Test fun aFullStorageIsKnownWhicheverWayTheFileIsWritten() {
        writes(OsConstants.ENOSPC, full = true)
    }

    @Test fun aWriteThatFailsForAnotherReasonDoesntCount() {
        writes(OsConstants.EIO, full = false)
    }

    private fun writes(errno: Int, full: Boolean) {
        val refused = AtomicInteger()
        var checked = 0
        fun checkFailure(method: String, failure: Throwable) {
            val chain = generateSequence(failure) { it.cause }.joinToString("\n") { "${it.javaClass.name}: ${it.message}" }
            val detail = "$method with errno $errno\n$chain"
            // The write got as far as the file, which refused it.
            assertEquals(detail, ++checked, refused.get())
            generateSequence(failure) { it.cause }.filterIsInstance<ErrnoException>().forEach { assertEquals(detail, errno, it.errno) }
            assertEquals(detail, full, failure.isOutOfSpace())
        }

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val storage = checkNotNull(context.getSystemService(StorageManager::class.java))
        val released = CountDownLatch(1)
        val callback = object : ProxyFileDescriptorCallback() {
            override fun onGetSize(): Long = 0
            override fun onWrite(offset: Long, size: Int, data: ByteArray): Int {
                refused.incrementAndGet()
                throw ErrnoException("write", errno)
            }
            override fun onRelease() = released.countDown()
        }
        // The writer waits for onWrite, so the file must answer on another thread.
        val thread = HandlerThread("FullStorage").apply { start() }
        try {
            storage.openProxyFileDescriptor(ParcelFileDescriptor.MODE_WRITE_ONLY, callback, Handler(thread.looper)).use { pfd ->
                val fd = pfd.fileDescriptor
                val bytes = byteArrayOf(1)
                FileOutputStream(fd).use { out ->
                    checkFailure("FileOutputStream", assertThrows(IOException::class.java) { out.write(bytes) })
                    checkFailure("FileChannel", assertThrows(IOException::class.java) { out.channel.write(ByteBuffer.wrap(bytes)) })
                    checkFailure("Os.write", assertThrows(ErrnoException::class.java) { Os.write(fd, bytes, 0, bytes.size) })
                }
            }
            // Android can send onRelease after close returns. Give it time before stopping the thread.
            released.await(5, TimeUnit.SECONDS)
        } finally {
            thread.quitSafely()
            thread.join()
        }
    }
}
