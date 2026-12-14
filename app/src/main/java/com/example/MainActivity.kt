package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException

private const val LOCAL_APP_HOST = "synapse.local"
private const val LOCAL_APP_ENTRY_URL = "https://$LOCAL_APP_HOST/index.html"

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(AndroidColor.BLACK),
      navigationBarStyle = SystemBarStyle.dark(AndroidColor.BLACK)
    )
    setContent {
      SynapsePagesHost(modifier = Modifier.fillMaxSize())
    }
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SynapsePagesHost(modifier: Modifier = Modifier) {
  val context = LocalContext.current
  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var canGoBack by remember { mutableStateOf(false) }
  var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
  var pendingPermissionRequest by remember { mutableStateOf<PermissionRequest?>(null) }
  var showFileSourceDialog by remember { mutableStateOf(false) }
  var pendingAcceptTypes by remember { mutableStateOf(arrayOf("*/*")) }
  var pendingAllowMultiple by remember { mutableStateOf(false) }
  var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

  val fileChooserLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenMultipleDocuments()
  ) { uris ->
    pendingFileCallback?.onReceiveValue(uris.toTypedArray())
    pendingFileCallback = null
  }

  val singleVisualMediaLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri ->
    pendingFileCallback?.onReceiveValue(if (uri != null) arrayOf(uri) else emptyArray())
    pendingFileCallback = null
  }

  val multiVisualMediaLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickMultipleVisualMedia()
  ) { uris ->
    pendingFileCallback?.onReceiveValue(uris.toTypedArray())
    pendingFileCallback = null
  }

  val cameraLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.TakePicture()
  ) { success ->
    val captured = pendingCameraUri
    pendingCameraUri = null
    if (success && captured != null) {
      pendingFileCallback?.onReceiveValue(arrayOf(captured))
    } else {
      pendingFileCallback?.onReceiveValue(emptyArray())
    }
    pendingFileCallback = null
  }

  fun launchCameraCapture() {
    val launched = runCatching {
      val cameraDir = File(context.cacheDir, "camera").apply { mkdirs() }
      val tempFile = File.createTempFile("synapse_foto_", ".jpg", cameraDir)
      val uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        tempFile
      )
      pendingCameraUri = uri
      cameraLauncher.launch(uri)
      true
    }.getOrDefault(false)
    if (!launched) {
      pendingCameraUri = null
      runCatching {
        fileChooserLauncher.launch(pendingAcceptTypes)
      }.onFailure {
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = null
      }
    }
  }

  fun launchGalleryPicker() {
    val acceptsVideo = pendingAcceptTypes.any { it.contains("video", ignoreCase = true) || it == "*/*" }
    val acceptsImage = pendingAcceptTypes.any { it.contains("image", ignoreCase = true) || it == "*/*" }
    val mediaType = when {
      acceptsImage && acceptsVideo -> ActivityResultContracts.PickVisualMedia.ImageAndVideo
      acceptsVideo -> ActivityResultContracts.PickVisualMedia.VideoOnly
      else -> ActivityResultContracts.PickVisualMedia.ImageOnly
    }
    val request = PickVisualMediaRequest(mediaType)
    val launched = runCatching {
      if (pendingAllowMultiple) {
        multiVisualMediaLauncher.launch(request)
      } else {
        singleVisualMediaLauncher.launch(request)
      }
      true
    }.getOrDefault(false)
    if (!launched) {
      runCatching {
        fileChooserLauncher.launch(pendingAcceptTypes)
      }.onFailure {
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = null
      }
    }
  }

  val audioPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission()
  ) { granted ->
    val request = pendingPermissionRequest
    pendingPermissionRequest = null
    if (request != null) {
      if (granted) {
        request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
      } else {
        request.deny()
      }
    }
  }

  BackHandler(enabled = canGoBack) {
    webViewRef?.takeIf { it.canGoBack() }?.goBack()
  }

  DisposableEffect(Unit) {
    onDispose {
      pendingFileCallback?.onReceiveValue(null)
      pendingFileCallback = null
      pendingCameraUri = null
      showFileSourceDialog = false
      pendingPermissionRequest?.deny()
      pendingPermissionRequest = null
      webViewRef?.destroy()
      webViewRef = null
    }
  }

  Box(
    modifier = modifier
      .background(Color.Black)
      .windowInsetsPadding(WindowInsets.safeDrawing)
  ) {
    AndroidView(
      modifier = Modifier
        .fillMaxSize()
        .testTag("synapse_pages_webview"),
      factory = { viewContext ->
        WebView(viewContext).apply {
          layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
          )
          setBackgroundColor(AndroidColor.BLACK)

          settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = false
            allowContentAccess = true
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
          }

          val webView = this
          CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
          }

          webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
              view: WebView?,
              request: WebResourceRequest?
            ): WebResourceResponse? {
              val url = request?.url ?: return null
              if (url.host != LOCAL_APP_HOST) return null
              val rawPath = url.path?.trimStart('/').orEmpty()
              val assetPath = if (rawPath.isEmpty()) "index.html" else rawPath
              if (assetPath.contains("..")) {
                return WebResourceResponse(
                  "text/plain",
                  "UTF-8",
                  403,
                  "Forbidden",
                  emptyMap(),
                  ByteArrayInputStream(ByteArray(0))
                )
              }
              return try {
                val stream = context.assets.open(assetPath)
                WebResourceResponse(mimeTypeForPath(assetPath), "UTF-8", stream)
              } catch (_: IOException) {
                WebResourceResponse(
                  "text/plain",
                  "UTF-8",
                  404,
                  "Not Found",
                  emptyMap(),
                  ByteArrayInputStream(ByteArray(0))
                )
              }
            }

            override fun shouldOverrideUrlLoading(
              view: WebView?,
              request: WebResourceRequest?
            ): Boolean {
              val url = request?.url ?: return false
              if (url.host == LOCAL_APP_HOST) return false
              val scheme = url.scheme?.lowercase()
              if (scheme == "http" || scheme == "https") {
                return false
              }
              return runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, url))
                true
              }.getOrDefault(false)
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
              super.doUpdateVisitedHistory(view, url, isReload)
              canGoBack = view?.canGoBack() == true
            }

            override fun onPageFinished(view: WebView?, url: String?) {
              super.onPageFinished(view, url)
              canGoBack = view?.canGoBack() == true
            }
          }

          webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
              webView: WebView?,
              filePathCallback: ValueCallback<Array<Uri>>?,
              fileChooserParams: FileChooserParams?
            ): Boolean {
              pendingFileCallback?.onReceiveValue(null)
              pendingFileCallback = filePathCallback
              val acceptTypes = fileChooserParams?.acceptTypes
                ?.filter { it.isNotBlank() }
                ?.toTypedArray()
                ?.takeIf { it.isNotEmpty() }
                ?: arrayOf("*/*")
              pendingAcceptTypes = acceptTypes
              pendingAllowMultiple = fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE

              val captureEnabled = fileChooserParams?.isCaptureEnabled == true
              val onlyDocumentOrAudio = acceptTypes.none {
                it.contains("image", ignoreCase = true) ||
                  it.contains("video", ignoreCase = true) ||
                  it == "*/*"
              }

              return if (captureEnabled) {
                launchCameraCapture()
                true
              } else if (onlyDocumentOrAudio) {
                try {
                  fileChooserLauncher.launch(acceptTypes)
                  true
                } catch (_: Exception) {
                  pendingFileCallback?.onReceiveValue(null)
                  pendingFileCallback = null
                  false
                }
              } else {
                showFileSourceDialog = true
                true
              }
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
              if (request == null) return
              if (request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
                val granted = ContextCompat.checkSelfPermission(
                  context,
                  Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) {
                  request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                } else {
                  pendingPermissionRequest?.deny()
                  pendingPermissionRequest = request
                  audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
              } else {
                request.deny()
              }
            }

            override fun onCreateWindow(
              view: WebView?,
              isDialog: Boolean,
              isUserGesture: Boolean,
              resultMsg: Message?
            ): Boolean {
              val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
              val tempWebView = WebView(viewContext).apply {
                webViewClient = object : WebViewClient() {
                  override fun shouldOverrideUrlLoading(
                    innerView: WebView?,
                    request: WebResourceRequest?
                  ): Boolean {
                    val targetUrl = request?.url ?: return true
                    runCatching {
                      context.startActivity(Intent(Intent.ACTION_VIEW, targetUrl))
                    }
                    innerView?.destroy()
                    return true
                  }
                }
              }
              transport.webView = tempWebView
              resultMsg.sendToTarget()
              return true
            }
          }

          loadUrl(LOCAL_APP_ENTRY_URL)
          webViewRef = this
        }
      }
    )

    if (showFileSourceDialog) {
      AlertDialog(
        onDismissRequest = {
          showFileSourceDialog = false
          pendingFileCallback?.onReceiveValue(null)
          pendingFileCallback = null
        },
        containerColor = Color(0xFF12141C),
        titleContentColor = Color.White,
        textContentColor = Color(0xFFCBD5E1),
        title = {
          Text(
            text = "Enviar Arquivos",
            fontWeight = FontWeight.Bold
          )
        },
        text = {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(text = "Escolha como deseja selecionar ou enviar:")
            OutlinedButton(
              onClick = {
                showFileSourceDialog = false
                launchCameraCapture()
              },
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("file_chooser_camera_button"),
              colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
            ) {
              Text("📷 Câmera")
            }
            OutlinedButton(
              onClick = {
                showFileSourceDialog = false
                launchGalleryPicker()
              },
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("file_chooser_gallery_button"),
              colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
            ) {
              Text("🖼️ Galeria de Fotos")
            }
            OutlinedButton(
              onClick = {
                showFileSourceDialog = false
                runCatching {
                  fileChooserLauncher.launch(pendingAcceptTypes)
                }.onFailure {
                  pendingFileCallback?.onReceiveValue(null)
                  pendingFileCallback = null
                }
              },
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("file_chooser_documents_button"),
              colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
            ) {
              Text("📁 Arquivos do Dispositivo")
            }
          }
        },
        confirmButton = {},
        dismissButton = {
          TextButton(
            onClick = {
              showFileSourceDialog = false
              pendingFileCallback?.onReceiveValue(null)
              pendingFileCallback = null
            },
            modifier = Modifier
              .heightIn(min = 48.dp)
              .testTag("file_chooser_cancel_button")
          ) {
            Text("Cancelar", color = Color(0xFF94A3B8))
          }
        }
      )
    }
  }
}

private fun mimeTypeForPath(path: String): String {
  val lower = path.lowercase()
  return when {
    lower.endsWith(".html") || lower.endsWith(".htm") -> "text/html"
    lower.endsWith(".js") || lower.endsWith(".mjs") -> "application/javascript"
    lower.endsWith(".json") -> "application/json"
    lower.endsWith(".css") -> "text/css"
    lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
    lower.endsWith(".png") -> "image/png"
    lower.endsWith(".svg") -> "image/svg+xml"
    lower.endsWith(".webp") -> "image/webp"
    else -> "application/octet-stream"
  }
}
