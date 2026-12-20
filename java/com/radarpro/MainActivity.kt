
package com.radarpro

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceError
import android.webkit.WebResourceResponse

class MainActivity : Activity() {

    private lateinit var webView: WebView
    private lateinit var statusText: TextView

    private fun showStatus(message: String) {
        runOnUiThread {
            statusText.text = message
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        try {
            val layout = LinearLayout(this)
            layout.orientation = LinearLayout.VERTICAL
            layout.setBackgroundColor(Color.BLACK)

            statusText = TextView(this)
            statusText.text = "RADAR PRO: Ишга туширилмоқда..."
            statusText.setTextColor(Color.WHITE)
            statusText.textSize = 14f
            statusText.setPadding(16, 16, 16, 16)

            layout.addView(
                statusText,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )

            webView = WebView(this)
            webView.settings.javaScriptEnabled = true
            webView.settings.domStorageEnabled = true
            webView.settings.setGeolocationEnabled(true)

            webView.webChromeClient = WebChromeClient()

            webView.webViewClient = object : WebViewClient() {

                override fun onPageStarted(
                    view: WebView?,
                    url: String?,
                    favicon: android.graphics.Bitmap?
                ) {
                    showStatus("Саҳифа очилмоқда:\n$url")
                }

                override fun onPageFinished(
                    view: WebView?,
                    url: String?
                ) {
                    showStatus("Саҳифа юкланди.\n$url")
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    if (request?.isForMainFrame == true) {
                        showStatus(
                            "WEBVIEW ХАТОСИ:\n" +
                            "Код: ${error?.errorCode}\n" +
                            "Сабаб: ${error?.description}"
                        )
                    }
                }

                override fun onReceivedHttpError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    errorResponse: WebResourceResponse?
                ) {
                    if (request?.isForMainFrame == true) {
                        showStatus(
                            "HTTP ХАТОСИ:\n" +
                            "Код: ${errorResponse?.statusCode}"
                        )
                    }
                }
            }

            layout.addView(
                webView,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                )
            )

            setContentView(layout)

            showStatus("WebView ишга туширилмоқда...")

            webView.loadUrl(
                "https://donish256-a22y.github.io/project-radar-pro/"
            )

        } catch (e: Exception) {
            val errorView = TextView(this)
            errorView.setTextColor(Color.RED)
            errorView.textSize = 16f
            errorView.setPadding(20, 20, 20, 20)
            errorView.text = "ANDROID ХАТОСИ:\n${e.stackTraceToString()}"
            setContentView(errorView)
        }
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.destroy()
        }
        super.onDestroy()
    }
}
