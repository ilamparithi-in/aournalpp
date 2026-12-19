package dev.ilamparithi.aournalpp.backup.provider

import android.annotation.SuppressLint
import dev.ilamparithi.aournalpp.backup.model.ServiceConfig
import dev.ilamparithi.aournalpp.backup.model.StorageProviderType
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.net.UnknownServiceException
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

object StorageProviderFactory {

    /**
     * Enforces cleartext HTTP strictly for loopback and private LAN hosts.
     * Installed as both an application interceptor (fails before DNS) and a network
     * interceptor (blocks redirects from a LAN host to a public HTTP URL).
     */
    internal object LanOnlyCleartextInterceptor : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val url = chain.request().url
            if (!url.isHttps && !WebDavStorageProvider.isLocalOrPrivateHost(url.host)) {
                throw UnknownServiceException(
                    "Cleartext HTTP is blocked for non-private host '${url.host}'. Use HTTPS or a private LAN address."
                )
            }
            return chain.proceed(chain.request())
        }
    }

    val sharedHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(LanOnlyCleartextInterceptor)
            .addNetworkInterceptor(LanOnlyCleartextInterceptor)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Builds a permissive [X509TrustManager] used strictly when a user explicitly enables
     * `trustSelfSignedCerts` for an individual cloud service.
     */
    @SuppressLint("CustomX509TrustManager")
    fun createTrustAllManager(): X509TrustManager = object : X509TrustManager {
        @SuppressLint("TrustAllX509TrustManager")
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}

        @SuppressLint("TrustAllX509TrustManager")
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    /**
     * Returns an [OkHttpClient] scoped to [config]: uses the strict [sharedHttpClient] by default,
     * and creates a derived client accepting self-signed certificates only when explicitly opted in.
     */
    fun httpClientForConfig(config: ServiceConfig): OkHttpClient {
        if (!config.trustSelfSignedCerts) return sharedHttpClient
        val trustManager = createTrustAllManager()
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(trustManager), SecureRandom())
        }
        return sharedHttpClient.newBuilder()
            .sslSocketFactory(sslContext.socketFactory, trustManager)
            .hostnameVerifier { _, _ -> true }
            .build()
    }

    fun createProvider(
        config: ServiceConfig,
        onTokenRefreshed: ((newAccessToken: String, newRefreshToken: String?, expiryEpochMs: Long) -> Unit)? = null,
        onHostKeyTrusted: ((fingerprint: String) -> Unit)? = null
    ): CloudStorageProvider {
        return when (config.providerType) {
            StorageProviderType.NEXTCLOUD,
            StorageProviderType.WEBDAV -> WebDavStorageProvider(config, httpClientForConfig(config))
            StorageProviderType.GOOGLE_DRIVE -> GoogleDriveProvider(config, sharedHttpClient, onTokenRefreshed)
            StorageProviderType.SFTP -> SftpStorageProvider(config, onHostKeyTrusted)
            StorageProviderType.SMB3 -> SmbStorageProvider(config)
            StorageProviderType.FTP -> FtpStorageProvider(config)
        }
    }
}
