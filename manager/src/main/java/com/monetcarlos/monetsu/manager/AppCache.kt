package com.monetcarlos.monetsu.manager

import android.content.Context
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

internal object AppCache {
    data class Scan(val bytes: Long, val complete: Boolean)

    fun scan(context: Context, clear: Boolean = false): Scan {
        val roots = (listOf(context.cacheDir) + context.externalCacheDirs.filterNotNull())
            .map { it.toPath() }.distinct()
        var bytes = 0L
        var complete = true

        fun delete(path: Path) {
            try {
                Files.deleteIfExists(path)
            } catch (_: IOException) {
                complete = false
            } catch (_: SecurityException) {
                complete = false
            }
        }

        for (root in roots) {
            try {
                if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) continue
                Files.walkFileTree(root, object : SimpleFileVisitor<Path>() {
                    override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                        if (attrs.isRegularFile) bytes += attrs.size()
                        if (clear) delete(file)
                        return FileVisitResult.CONTINUE
                    }

                    override fun visitFileFailed(file: Path, error: IOException): FileVisitResult {
                        if (error !is NoSuchFileException) complete = false
                        return FileVisitResult.CONTINUE
                    }

                    override fun postVisitDirectory(dir: Path, error: IOException?): FileVisitResult {
                        if (error != null) {
                            if (error !is NoSuchFileException) complete = false
                        } else if (clear && dir != root) {
                            delete(dir)
                        }
                        return FileVisitResult.CONTINUE
                    }
                })
            } catch (_: IOException) {
                complete = false
            } catch (_: SecurityException) {
                complete = false
            }
        }
        return Scan(bytes, complete)
    }
}
