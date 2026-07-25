package com.victualing.cjorder

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar
    private var filePathCallback: ValueCallback<Array<Uri>>? = null

    /** Pending bytes for "Save As" document picker */
    private var pendingSaveBytes: ByteArray? = null
    private var pendingSaveMime: String = "application/octet-stream"
    private var pendingSaveName: String = "export.bin"

    private val fileChooserLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val callback = filePathCallback
            filePathCallback = null
            if (callback == null) return@registerForActivityResult

            val uris: Array<Uri>? =
                if (result.resultCode == Activity.RESULT_OK) {
                    val data = result.data
                    when {
                        data?.clipData != null -> {
                            val clip = data.clipData!!
                            Array(clip.itemCount) { i -> clip.getItemAt(i).uri }
                        }
                        data?.data != null -> arrayOf(data.data!!)
                        else -> null
                    }
                } else {
                    null
                }
            callback.onReceiveValue(uris)
        }

    private val createDocumentLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val bytes = pendingSaveBytes
            pendingSaveBytes = null
            if (result.resultCode != Activity.RESULT_OK || bytes == null) {
                if (result.resultCode != Activity.RESULT_OK) {
                    Toast.makeText(this, "저장이 취소되었습니다.", Toast.LENGTH_SHORT).show()
                }
                return@registerForActivityResult
            }
            val uri = result.data?.data
            if (uri == null) {
                Toast.makeText(this, R.string.save_fail, Toast.LENGTH_SHORT).show()
                return@registerForActivityResult
            }
            try {
                contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: throw IllegalStateException("output stream null")
                Toast.makeText(
                    this,
                    getString(R.string.saved_toast, pendingSaveName),
                    Toast.LENGTH_LONG
                ).show()
            } catch (e: Exception) {
                Toast.makeText(
                    this,
                    getString(R.string.save_fail) + " " + (e.message ?: ""),
                    Toast.LENGTH_LONG
                ).show()
            }
        }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.webView)
        progressBar = findViewById(R.id.progressBar)

        setupWebView()
        setupBackHandler()

        webView.loadUrl("file:///android_asset/www/index.html")
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.allowFileAccess = true
        settings.allowContentAccess = true
        settings.loadsImagesAutomatically = true
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.setSupportZoom(true)
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            @Suppress("DEPRECATION")
            settings.allowFileAccessFromFileURLs = true
            @Suppress("DEPRECATION")
            settings.allowUniversalAccessFromFileURLs = true
        }

        if (BuildConfig.DEBUG) {
            WebView.setWebContentsDebuggingEnabled(true)
        }

        webView.addJavascriptInterface(WebAppInterface(), "AndroidBridge")

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val url = request?.url?.toString().orEmpty()
                return if (url.startsWith("file://") || url.startsWith("javascript:")) {
                    false
                } else {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    } catch (_: ActivityNotFoundException) {
                    }
                    true
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                progressBar.visibility = View.VISIBLE
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                progressBar.visibility = View.GONE
                // Ensure Android bridge flags are visible to page scripts
                webView.evaluateJavascript(
                    """
                    (function(){
                      if (!window.AndroidBridge) return;
                      window.__isAndroidApp = true;
                    })();
                    """.trimIndent(),
                    null
                )
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                this@MainActivity.filePathCallback?.onReceiveValue(null)
                this@MainActivity.filePathCallback = filePathCallback

                val intent = fileChooserParams?.createIntent()
                    ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                    }
                return try {
                    fileChooserLauncher.launch(intent)
                    true
                } catch (e: Exception) {
                    this@MainActivity.filePathCallback = null
                    Toast.makeText(
                        this@MainActivity,
                        "파일 선택기를 열 수 없습니다.",
                        Toast.LENGTH_SHORT
                    ).show()
                    false
                }
            }

            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progressBar.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
            }
        }
    }

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // close export sheet via JS if open
                webView.evaluateJavascript(
                    """
                    (function(){
                      var b = document.getElementById('exportBackdrop');
                      if (b && b.classList.contains('show') && typeof closeExportSheet === 'function') {
                        closeExportSheet();
                        return true;
                      }
                      return false;
                    })();
                    """.trimIndent()
                ) { result ->
                    if (result == "true") return@evaluateJavascript
                    if (webView.canGoBack()) {
                        webView.goBack()
                    } else {
                        AlertDialog.Builder(this@MainActivity)
                            .setMessage(R.string.exit_confirm)
                            .setPositiveButton(R.string.yes) { _, _ -> finish() }
                            .setNegativeButton(R.string.no, null)
                            .show()
                    }
                }
            }
        })
    }

    override fun onDestroy() {
        webView.apply {
            loadUrl("about:blank")
            stopLoading()
            clearHistory()
            removeAllViews()
            destroy()
        }
        super.onDestroy()
    }

    private fun decodeBase64(base64Data: String): ByteArray =
        Base64.decode(base64Data, Base64.DEFAULT)

    private fun safeFileName(filename: String): String =
        filename.replace(Regex("""[\\/:*?"<>|]"""), "_")

    private fun guessMime(name: String): String = when {
        name.endsWith(".csv", true) -> "text/csv"
        name.endsWith(".json", true) -> "application/json"
        name.endsWith(".png", true) -> "image/png"
        name.endsWith(".jpg", true) || name.endsWith(".jpeg", true) -> "image/jpeg"
        name.endsWith(".txt", true) -> "text/plain"
        else -> "application/octet-stream"
    }

    private fun writeCacheFile(filename: String, bytes: ByteArray): File {
        val dir = File(cacheDir, "share").apply { mkdirs() }
        // clean old share files
        dir.listFiles()?.forEach { f ->
            if (System.currentTimeMillis() - f.lastModified() > 24 * 60 * 60 * 1000L) {
                f.delete()
            }
        }
        val out = File(dir, filename)
        FileOutputStream(out).use { it.write(bytes) }
        return out
    }

    private fun shareFile(filename: String, mime: String, bytes: ByteArray) {
        val file = writeCacheFile(filename, bytes)
        val uri = FileProvider.getUriForFile(
            this,
            "${packageName}.fileprovider",
            file
        )
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, filename)
            putExtra(Intent.EXTRA_TEXT, "식자재 주문 내역: $filename")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = android.content.ClipData.newUri(contentResolver, filename, uri)
        }
        try {
            startActivity(Intent.createChooser(send, "메신저로 공유"))
        } catch (e: Exception) {
            Toast.makeText(this, "공유할 앱을 찾을 수 없습니다.", Toast.LENGTH_LONG).show()
        }
    }

    private fun saveAsDocument(filename: String, mime: String, bytes: ByteArray) {
        pendingSaveBytes = bytes
        pendingSaveMime = mime
        pendingSaveName = filename
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = mime
            putExtra(Intent.EXTRA_TITLE, filename)
        }
        try {
            createDocumentLauncher.launch(intent)
        } catch (e: Exception) {
            pendingSaveBytes = null
            Toast.makeText(this, "저장 위치 선택 화면을 열 수 없습니다.", Toast.LENGTH_LONG).show()
        }
    }

    private fun saveToDownloads(filename: String, mime: String, bytes: ByteArray): Uri? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, filename)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = contentResolver
            val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val itemUri = resolver.insert(collection, values) ?: return null
            resolver.openOutputStream(itemUri)?.use { it.write(bytes) } ?: return null
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(itemUri, values, null, null)
            itemUri
        } else {
            @Suppress("DEPRECATION")
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!dir.exists()) dir.mkdirs()
            val outFile = File(dir, filename)
            FileOutputStream(outFile).use { it.write(bytes) }
            Uri.fromFile(outFile)
        }
    }

    inner class WebAppInterface {
        @JavascriptInterface
        fun shareBase64File(base64Data: String, filename: String, mimeType: String) {
            runOnUiThread {
                try {
                    val safeName = safeFileName(filename)
                    val mime = mimeType.ifBlank { guessMime(safeName) }
                    val bytes = decodeBase64(base64Data)
                    shareFile(safeName, mime, bytes)
                } catch (e: Exception) {
                    Toast.makeText(
                        this@MainActivity,
                        "공유 실패: ${e.message ?: ""}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        @JavascriptInterface
        fun saveBase64FileAs(base64Data: String, filename: String, mimeType: String) {
            runOnUiThread {
                try {
                    val safeName = safeFileName(filename)
                    val mime = mimeType.ifBlank { guessMime(safeName) }
                    val bytes = decodeBase64(base64Data)
                    saveAsDocument(safeName, mime, bytes)
                } catch (e: Exception) {
                    Toast.makeText(
                        this@MainActivity,
                        "저장 실패: ${e.message ?: ""}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        @JavascriptInterface
        fun saveBase64File(base64Data: String, filename: String, mimeType: String) {
            runOnUiThread {
                try {
                    val safeName = safeFileName(filename)
                    val mime = mimeType.ifBlank { guessMime(safeName) }
                    val bytes = decodeBase64(base64Data)
                    val uri = saveToDownloads(safeName, mime, bytes)
                    if (uri != null) {
                        Toast.makeText(
                            this@MainActivity,
                            getString(R.string.saved_toast, safeName),
                            Toast.LENGTH_LONG
                        ).show()
                    } else {
                        Toast.makeText(this@MainActivity, R.string.save_fail, Toast.LENGTH_SHORT)
                            .show()
                    }
                } catch (e: Exception) {
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.save_fail) + " " + (e.message ?: ""),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        @JavascriptInterface
        fun showToast(message: String) {
            runOnUiThread {
                Toast.makeText(this@MainActivity, message, Toast.LENGTH_SHORT).show()
            }
        }
    }
}
