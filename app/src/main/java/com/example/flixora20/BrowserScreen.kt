package com.example.flixora20

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun BrowserScreen(
    onBack: () -> Unit,
    navigationBar: @Composable () -> Unit
) {
    val context = LocalContext.current
    var address by remember { mutableStateOf("https://www.google.com") }
    var currentUrl by remember { mutableStateOf("https://www.google.com") }
    var pageTitle by remember { mutableStateOf("Browser") }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun navigate(raw: String) {
        val value = raw.trim()
        if (value.isBlank()) return
        val target = when {
            value.startsWith("https://", true) || value.startsWith("http://", true) -> value
            value.contains(" ") || !value.contains(".") -> "https://www.google.com/search?q=" +
                java.net.URLEncoder.encode(value, "UTF-8")
            else -> "https://$value"
        }
        address = target
        webViewRef?.loadUrl(target)
    }

    BackHandler(enabled = true) {
        val web = webViewRef
        if (web?.canGoBack() == true) {
            web.goBack()
        } else {
            onBack()
        }
    }

    Column(Modifier.fillMaxSize().background(Color(0xFF080808))) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("‹", color = Color(0xFFE6BC62), fontSize = 27.sp,
                modifier = Modifier.clickable {
                    if (webViewRef?.canGoBack() == true) webViewRef?.goBack() else onBack()
                }.padding(horizontal = 4.dp))
            Box(
                Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFF202020)).padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                BasicTextField(
                    value = address,
                    onValueChange = { address = it },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 12.sp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { navigate(address) }),
                    decorationBox = { inner ->
                        Box {
                            if (address.isBlank()) Text("Search or enter address", color = Color.Gray, fontSize = 12.sp)
                            inner()
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Text("GO", color = Color(0xFFFFD879), fontSize = 11.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { navigate(address) }.padding(5.dp))
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(if (loading) "Loading…" else pageTitle, color = Color(0xFFAAAAAA),
                fontSize = 10.sp, maxLines = 1, modifier = Modifier.weight(1f))
            Text("‹", color = Color.White, modifier = Modifier.clickable {
                webViewRef?.takeIf { it.canGoBack() }?.goBack()
            }.padding(horizontal = 10.dp, vertical = 4.dp))
            Text("›", color = Color.White, modifier = Modifier.clickable {
                webViewRef?.takeIf { it.canGoForward() }?.goForward()
            }.padding(horizontal = 10.dp, vertical = 4.dp))
            Text("↻", color = Color(0xFFE6BC62), modifier = Modifier.clickable {
                webViewRef?.reload()
            }.padding(horizontal = 8.dp, vertical = 4.dp))
        }
        AndroidView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            factory = { viewContext ->
                WebView(viewContext).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.loadsImagesAutomatically = true
                    webChromeClient = object : WebChromeClient() {
                        override fun onReceivedTitle(view: WebView?, title: String?) {
                            pageTitle = title?.takeIf { it.isNotBlank() } ?: "Browser"
                        }

                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            loading = newProgress < 100
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            if (!url.isNullOrBlank()) {
                                currentUrl = url
                                address = url
                            }
                            loading = true
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (!url.isNullOrBlank()) {
                                currentUrl = url
                                address = url
                            }
                            canGoBack = canGoBack()
                            canGoForward = canGoForward()
                            loading = false
                        }
                    }
                    webViewRef = this
                    loadUrl(currentUrl)
                }
            },
            update = { webViewRef = it }
        )
        Box(Modifier.fillMaxWidth().background(Color(0xFF080808)), contentAlignment = Alignment.Center) {
            navigationBar()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                webChromeClient = null
                webViewClient = WebViewClient()
                destroy()
            }
            webViewRef = null
        }
    }
}
