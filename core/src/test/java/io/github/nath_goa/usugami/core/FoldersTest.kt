package io.github.nath_goa.usugami.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.AccessDeniedException
import java.nio.file.FileSystemException

class FoldersTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun aMissingFolderIsMadeAlongWithTheFoldersAboveIt() {
        val parent = File(folder.root, "one/two")
        val child = File(parent, "three")
        assertSame(child, child.made())
        assertTrue(parent.isDirectory)
        assertTrue(child.isDirectory)
    }

    @Test
    fun aFolderThatIsThereIsReturnedAsItIs() {
        val dir = folder.newFolder()
        assertSame(dir, dir.made())
        assertTrue(dir.isDirectory)
    }

    @Test
    fun aFileInTheWayIsLeftForTheCaller() {
        val file = folder.newFile()
        assertSame(file, file.made())
        assertFalse(file.isDirectory)
        assertTrue(file.isFile)
    }

    @Test
    fun aFullStorageGivesTheCallerTheSystemsOwnException() {
        val file = folder.newFile()
        val full = FileSystemException(file.path, null, "No space left on device")
        val failure = assertThrows(FileSystemException::class.java) {
            file.made {
                assertEquals(file.toPath(), it)
                throw full
            }
        }
        assertSame(full, failure)
        assertTrue(failure.isOutOfSpace())
    }

    @Test
    fun aRefusalOfAccessIsLeftForTheCaller() {
        val file = folder.newFile()
        var asked = false
        assertSame(file, file.made {
            asked = true
            throw AccessDeniedException(it.toString())
        })
        assertTrue(asked)
        assertTrue(file.isFile)
    }

    @Test
    fun onlyAFolderThatCannotBeMadeNeedsAReason() {
        val dir = File(folder.root, "pictures")
        assertSame(dir, dir.made { error("The folder can be made") })
        assertTrue(dir.isDirectory)
        assertSame(dir, dir.made { error("The folder is there") })
    }
}
