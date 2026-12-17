package com.music.bitchord.ui.components

import android.annotation.SuppressLint
import android.graphics.Color
import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.sources.SourceKind
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.data.sources.monochrome.MonochromeClient
import com.music.bitchord.data.sources.monochrome.MonochromeEndpoints
import com.music.bitchord.data.sources.monochrome.MonochromeSession
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Coordinates startup/expiry verification prompts and hosts [MonochromeVerifyAlert]
 * in its own composable scope to keep `BitChordApp`'s bytecode size small.
 */
@Composable
fun MonochromeVerificationHost(hazeState: HazeState) {
    val sourceConfigs by SourceRegistry.configs.collectAsStateWithLifecycle()
    val needsVerify by MonochromeSession.needsVerification.collectAsStateWithLifecycle()
    val verified by MonochromeSession.verified.collectAsStateWithLifecycle()
    val verifyRequested by MonochromeSession.verifyRequested.collectAsStateWithLifecycle()
    var promptedThisLaunch by rememberSaveable { mutableStateOf(false) }
    var lastNeedsVerify by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(sourceConfigs, needsVerify, verified) {
        val newlyExpired = needsVerify && !lastNeedsVerify
        lastNeedsVerify = needsVerify
        val hasActiveMonochromeSt = sourceConfigs.any {
            it.enabled &&
                it.kind == SourceKind.MONOCHROME &&
                MonochromeClient.isMonochromeStBase(it.baseUrl)
        }
        if (!hasActiveMonochromeSt) return@LaunchedEffect
        val missingOrExpired = needsVerify || MonochromeSession.currentSession() == null
        if (missingOrExpired && (!promptedThisLaunch || newlyExpired) && !verifyRequested) {
            promptedThisLaunch = true
            MonochromeSession.requestVerification()
        }
    }

    BackHandler(enabled = verifyRequested) { MonochromeSession.clearVerificationRequest() }

    if (verifyRequested) {
        MonochromeVerifyAlert(
            hazeState = hazeState,
            onVerified = {
                promptedThisLaunch = false
                MonochromeSession.clearVerificationRequest()
            },
            onDismiss = { MonochromeSession.clearVerificationRequest() },
        )
    }
}

/**
 * Visible WebView dialog for `monochrome.st`'s interactive Cloudflare Turnstile
 * check (`https://monochrome.st/challenge`).
 *
 * The user completes the check directly in the visible WebView; BitChord never
 * automates or bypasses it. On completion, the Turnstile token is exchanged
 * for a temporary `?s=` session token via [MonochromeSession.exchangeTurnstileToken].
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MonochromeVerifyAlert(
    hazeState: HazeState,
    onVerified: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var exchanging by remember { mutableStateOf(false) }
    var retryNonce by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val loadingMsg = stringResource(R.string.monochrome_verify_loading)
    val interactiveMsg = stringResource(R.string.monochrome_verify_interactive)
    val exchangingMsg = stringResource(R.string.monochrome_verify_exchanging)
    val failedMsg = stringResource(R.string.monochrome_verify_failed)

    LaunchedEffect(retryNonce) {
        if (loading && !statusIsError && !exchanging) {
            delay(CHALLENGE_TIMEOUT_MS)
            if (loading && !exchanging && !statusIsError) {
                loading = false
                statusIsError = true
                status = failedMsg
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                removeJavascriptInterface("MonochromeBridge")
                destroy()
            }
            webViewRef = null
        }
    }

    fun loadChallenge(webView: WebView) {
        loading = true
        statusIsError = false
        status = loadingMsg
        webView.loadDataWithBaseURL(
            MonochromeSession.CHALLENGE_EMBED_ORIGIN,
            challengeWrapperHtml(
                challengeUrl = MonochromeEndpoints.challengeUrl(),
                challengeOrigin = MonochromeEndpoints.challengeOrigin(),
            ),
            "text/html",
            "utf-8",
            null,
        )
    }

    AlertScaffold(
        hazeState = hazeState,
        onDismiss = { if (!exchanging) onDismiss() },
        width = 336.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.monochrome_verify_title),
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.W600),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Row(
                modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if ((loading || exchanging) && !statusIsError) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = status ?: stringResource(R.string.monochrome_verify_description),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
                    color = if (statusIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
            }

            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(108.dp),
                factory = { context ->
                    WebView(context).apply {
                        setBackgroundColor(Color.TRANSPARENT)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.javaScriptCanOpenWindowsAutomatically = false
                        settings.setSupportMultipleWindows(false)
                        settings.cacheMode = WebSettings.LOAD_NO_CACHE
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean {
                                val target = request?.url ?: return true
                                // Keep the dialog pinned to the challenge wrapper; never let links
                                // or redirects open the full monochrome.st web app inside this box.
                                return !isAllowedChallengeNavigation(
                                    uri = target,
                                    isMainFrame = request.isForMainFrame,
                                    challengeOrigin = MonochromeEndpoints.challengeOrigin(),
                                )
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?,
                            ) {
                                if (request == null || request.isForMainFrame ||
                                    request.url?.toString()?.startsWith(MonochromeEndpoints.challengeUrl()) == true
                                ) {
                                    loading = false
                                    statusIsError = true
                                    status = error?.description?.toString()?.takeIf { it.isNotBlank() } ?: failedMsg
                                }
                            }

                            override fun onReceivedHttpError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                errorResponse: WebResourceResponse?,
                            ) {
                                if (request?.url?.toString()?.startsWith(MonochromeEndpoints.challengeUrl()) == true &&
                                    (errorResponse?.statusCode ?: 200) >= 400
                                ) {
                                    loading = false
                                    statusIsError = true
                                    status = failedMsg
                                }
                            }
                        }
                        addJavascriptInterface(
                            object {
                                @JavascriptInterface
                                fun onChallenge(state: String, token: String) {
                                    post {
                                        when (state) {
                                            "interactive" -> {
                                                loading = false
                                                statusIsError = false
                                                status = interactiveMsg
                                            }
                                            "idle" -> {
                                                if (!exchanging && !statusIsError) {
                                                    status = loadingMsg
                                                }
                                            }
                                            "error" -> {
                                                loading = false
                                                statusIsError = true
                                                status = failedMsg
                                            }
                                            "done" -> {
                                                if (token.isNotBlank() && !exchanging) {
                                                    loading = false
                                                    exchanging = true
                                                    statusIsError = false
                                                    status = exchangingMsg
                                                    scope.launch {
                                                        val res = MonochromeSession.exchangeTurnstileToken(token)
                                                        exchanging = false
                                                        res.onSuccess {
                                                            SourceRegistry.clearCompletedAddonTrackCalls()
                                                            onVerified()
                                                        }.onFailure { err ->
                                                            statusIsError = true
                                                            status = err.message ?: failedMsg
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            },
                            "MonochromeBridge",
                        )
                        webViewRef = this
                        loadChallenge(this)
                    }
                },
            )
        }
        if (statusIsError && !exchanging) {
            AlertRule()
            AlertAction(
                label = stringResource(R.string.monochrome_verify_retry),
                emphasised = true,
                onClick = {
                    webViewRef?.let {
                        retryNonce++
                        loadChallenge(it)
                    }
                },
            )
        }
        AlertRule()
        AlertAction(
            label = stringResource(R.string.cancel),
            emphasised = false,
            onClick = { if (!exchanging) onDismiss() },
        )
    }
}

private const val CHALLENGE_TIMEOUT_MS = 45_000L

internal fun isAllowedChallengeNavigation(
    uri: Uri,
    isMainFrame: Boolean,
    challengeOrigin: String,
): Boolean {
    val scheme = uri.scheme?.lowercase().orEmpty()
    if (scheme != "https" && scheme != "http") return false
    val host = uri.host?.lowercase().orEmpty()
    val embedHost = Uri.parse(MonochromeSession.CHALLENGE_EMBED_ORIGIN).host?.lowercase()
    if (isMainFrame) return host == embedHost
    val challengeHost = Uri.parse(challengeOrigin).host?.lowercase()
    val path = uri.encodedPath.orEmpty().trimEnd('/')
    if (host == challengeHost && path == "/challenge") return true
    return host == "challenges.cloudflare.com" ||
        host.endsWith(".cloudflare.com") ||
        host.endsWith(".cloudflareinsights.com")
}

private fun challengeWrapperHtml(challengeUrl: String, challengeOrigin: String): String = """
<!doctype html>
<html>
  <head>
    <meta charset="utf-8" />
    <meta name="viewport" content="width=device-width,initial-scale=1" />
  </head>
  <body style="margin:0;background:transparent;display:flex;justify-content:center;align-items:center;min-height:100px;">
    <iframe
      src="$challengeUrl"
      title="Monochrome Verification"
      style="border:0;width:100%;max-width:300px;height:96px;background:transparent;overflow:hidden;"
      scrolling="no"
    ></iframe>
    <script>
      window.addEventListener('message', function(e) {
        if (e.origin !== '$challengeOrigin') return;
        var d = e.data;
        if (!d || d.type !== 'monochrome-challenge') return;
        if (window.MonochromeBridge) {
          window.MonochromeBridge.onChallenge(String(d.state || ''), d.token ? String(d.token) : '');
        }
      });
    </script>
  </body>
</html>
"""
