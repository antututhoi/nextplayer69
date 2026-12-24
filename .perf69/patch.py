# test-only changes, the same for the old and the new code: time marks, x86_64, a slow "cloud" folder
import re,glob
p='feature/videopicker/src/main/java/dev/anilbeesetti/nextplayer/feature/videopicker/screens/mediapicker/MediaPickerViewModel.kt'
s=open(p).read()
s=s.replace("getSortedMediaUseCase(folderPath).collect { media ->","getSortedMediaUseCase(folderPath).collect { media ->\n                    android.util.Log.i(\"Perf69\", \"home ${media?.folders?.size} ${media?.videos?.size}\")",1)
open(p,'w').write(s)
p='app/build.gradle.kts'; s=open(p).read()
s=s.replace('include("arm64-v8a")','include("x86_64")').replace('isMinifyEnabled = true','isMinifyEnabled = true')
open(p,'w').write(s)
p='app/src/main/AndroidManifest.xml'; s=open(p).read()
s=s.replace('</application>','<provider android:name=".SlowCloud" android:authorities="slow69.docs" android:exported="false" android:process=":slow" android:grantUriPermissions="true" />\n    </application>')
open(p,'w').write(s)
open('app/src/main/java/dev/anilbeesetti/nextplayer/SlowCloud.kt','w').write('''package dev.anilbeesetti.nextplayer

import android.content.ContentProvider
import android.content.ContentValues
import android.database.MatrixCursor
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.util.Log
import java.io.File
import java.io.RandomAccessFile

/** Behaves like rclone: opening costs 400 ms, a jump 300 ms, 5 MB per second. */
class SlowCloud : ContentProvider() {
    override fun onCreate() = true
    private fun file(uri: Uri) = File("/sdcard/Movies/cloud", uri.lastPathSegment!!)
    override fun getType(uri: Uri) = if (uri.toString().endsWith("mkv")) "video/x-matroska" else "video/mp4"
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) =
        MatrixCursor(arrayOf("_display_name", "_size")).apply { addRow(arrayOf<Any>(file(uri).name, file(uri).length())) }
    override fun insert(uri: Uri, v: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        Log.i("Perf69", "cloud open")
        Thread.sleep(400)
        val raf = RandomAccessFile(file(uri), "r")
        val thread = HandlerThread("slow").apply { start() }
        return context!!.getSystemService(StorageManager::class.java).openProxyFileDescriptor(
            ParcelFileDescriptor.MODE_READ_ONLY,
            object : ProxyFileDescriptorCallback() {
                var last = -1L
                override fun onGetSize() = raf.length()
                override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
                    if (offset != last) { Log.i("Perf69", "cloud jump $offset"); Thread.sleep(300) }
                    raf.seek(offset)
                    val n = raf.read(data, 0, size).coerceAtLeast(0)
                    Thread.sleep(n / 5000L)
                    last = offset + n
                    return n
                }
                override fun onRelease() { raf.close(); thread.quitSafely() }
            },
            Handler(thread.looper),
        )
    }
}
''')

p=glob.glob('app/src/main/java/dev/anilbeesetti/nextplayer/*Application*.kt')[0]; s=open(p).read()
s=s.replace('super.onCreate()','android.util.Log.i("Perf69","app create")\n        super.onCreate()',1)
i=s.index('super.onCreate()'); j=s.index('\n    }',i); s=s[:j]+'\n        android.util.Log.i("Perf69","app created")'+s[j:]
open(p,'w').write(s)
p='app/src/main/java/dev/anilbeesetti/nextplayer/MainActivity.kt'; s=open(p).read()
s=s.replace('super.onCreate(savedInstanceState)','android.util.Log.i("Perf69","activity create")\n        super.onCreate(savedInstanceState)',1)
open(p,'w').write(s)
