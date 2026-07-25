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
        // localStorage for file:// assets needs this on some devices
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
                injectAndroidBridgeHelper()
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
                if (newProgress in 1..99) {
                    progressBar.visibility = View.VISIBLE
                } else {
                    progressBar.visibility = View.GONE
                }
            }
        }
    }

    /**
     * Patch HTML download paths so Blob downloads go through AndroidBridge
     * (WebView cannot reliably download blob: URLs).
     */
    private fun injectAndroidBridgeHelper() {
        val js = """
            (function(){
              if (window.__cjAndroidPatched || !window.AndroidBridge) return;
              window.__cjAndroidPatched = true;

              function saveBlob(blob, filename) {
                var reader = new FileReader();
                reader.onloadend = function() {
                  try {
                    var result = reader.result || '';
                    var base64 = String(result).split(',')[1] || '';
                    var mime = blob.type || 'application/octet-stream';
                    AndroidBridge.saveBase64File(base64, filename, mime);
                  } catch (e) {
                    alert('파일 저장 실패: ' + e);
                  }
                };
                reader.readAsDataURL(blob);
              }

              window.saveBlobViaAndroid = saveBlob;

              // Hook common export helpers if present
              if (typeof exportCsv === 'function') {
                var _exportCsv = exportCsv;
                window.exportCsv = function() {
                  var name = (document.getElementById('userName') && document.getElementById('userName').value || '').trim();
                  if (!name) {
                    if (!confirm('사용자 이름이 비어 있습니다. 그래도 내보내시겠습니까?')) return;
                  }
                  if (typeof getSelectedRows !== 'function') { return _exportCsv(); }
                  var rows = getSelectedRows();
                  if (!rows.length) {
                    alert('체크된 품목이 없습니다. 품목을 체크하고 수량을 입력해 주세요.');
                    return;
                  }
                  var note = (document.getElementById('userNote') && document.getElementById('userNote').value || '').trim();
                  var date = (document.getElementById('orderDate') && document.getElementById('orderDate').value) || new Date().toISOString().slice(0,10);
                  var total = 0;
                  function csvCell(v) {
                    var s = String(v == null ? '' : v);
                    if (/[",\n\r]/.test(s)) return '"' + s.replace(/"/g, '""') + '"';
                    return s;
                  }
                  var lines = [];
                  lines.push(['사용자','부서/비고','주문일자','품목코드','품목이름','규격/원산지','단위','단가','수량','금액','대분류','중분류','면세/과세','보관'].map(csvCell).join(','));
                  for (var i = 0; i < rows.length; i++) {
                    var r = rows[i];
                    total += r.amount;
                    lines.push([
                      name, note, date, r.code, r.name, r.spec, r.unit,
                      r.price, r.qty, r.amount,
                      (r.cat || '').replace(/\n/g, ' '),
                      (r.sub || '').replace(/\n/g, ' '),
                      r.tax, r.storage
                    ].map(csvCell).join(','));
                  }
                  lines.push(['합계','','','','','','','','', total,'','','',''].map(csvCell).join(','));
                  var bom = '\uFEFF';
                  var blob = new Blob([bom + lines.join('\r\n')], { type: 'text/csv;charset=utf-8' });
                  var safeName = (name || 'order').replace(/[\\/:*?"<>|]/g, '_');
                  saveBlob(blob, 'CJ프레시웨이_주문_' + safeName + '_' + date + '.csv');
                };
              }

              if (typeof downloadDraftFile === 'function') {
                window.downloadDraftFile = function(draft) {
                  draft = draft || (typeof collectDraft === 'function' ? collectDraft() : null);
                  if (!draft) return;
                  var name = (draft.userName || '작업').replace(/[\\/:*?"<>|]/g, '_');
                  var date = draft.orderDate || new Date().toISOString().slice(0, 10);
                  var blob = new Blob([JSON.stringify(draft, null, 2)], { type: 'application/json;charset=utf-8' });
                  saveBlob(blob, 'CJ프레시웨이_작업저장_' + name + '_' + date + '.json');
                };
              }

              // Generic interception for <a download> blob clicks
              document.addEventListener('click', function(e) {
                var a = e.target;
                while (a && a.tagName !== 'A') a = a.parentElement;
                if (!a || !a.download) return;
                var href = a.getAttribute('href') || '';
                if (href.indexOf('blob:') !== 0) return;
                e.preventDefault();
                e.stopPropagation();
                fetch(href).then(function(res) { return res.blob(); }).then(function(blob) {
                  saveBlob(blob, a.download || 'download.bin');
                }).catch(function(err) {
                  alert('다운로드 실패: ' + err);
                });
              }, true);
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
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

    inner class WebAppInterface {
        @JavascriptInterface
        fun saveBase64File(base64Data: String, filename: String, mimeType: String) {
            runOnUiThread {
                try {
                    val bytes = Base64.decode(base64Data, Base64.DEFAULT)
                    val safeName = filename.replace(Regex("""[\\/:*?"<>|]"""), "_")
                    val mime = mimeType.ifBlank { guessMime(safeName) }
                    val uri = saveToDownloads(safeName, mime, bytes)
                    if (uri != null) {
                        Toast.makeText(
                            this@MainActivity,
                            getString(R.string.saved_toast, safeName),
                            Toast.LENGTH_LONG
                        ).show()
                        // Optionally notify media scanner / open share
                        tryShareHint(uri, mime, safeName)
                    } else {
                        Toast.makeText(
                            this@MainActivity,
                            R.string.save_fail,
                            Toast.LENGTH_SHORT
                        ).show()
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

    private fun guessMime(name: String): String = when {
        name.endsWith(".csv", true) -> "text/csv"
        name.endsWith(".json", true) -> "application/json"
        name.endsWith(".txt", true) -> "text/plain"
        else -> "application/octet-stream"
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
            resolver.openOutputStream(itemUri)?.use { it.write(bytes) }
                ?: return null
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
            // Also keep a copy in app external files for FileProvider sharing
            val appCopy = File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), filename)
            appCopy.parentFile?.mkdirs()
            FileOutputStream(appCopy).use { it.write(bytes) }
            Uri.fromFile(outFile)
        }
    }

    private fun tryShareHint(uri: Uri, mime: String, filename: String) {
        // No auto-open; user can find file in Downloads.
        // Keep method for future share sheet if needed.
        try {
            if (uri.scheme == "file") {
                // ensure FileProvider path exists if we later share
                FileProvider.getUriForFile(
                    this,
                    "${packageName}.fileprovider",
                    File(uri.path ?: return)
                )
            }
        } catch (_: Exception) {
        }
    }
}
