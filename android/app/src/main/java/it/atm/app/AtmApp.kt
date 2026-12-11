package it.atm.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import dagger.hilt.android.HiltAndroidApp
import it.atm.app.auth.AuthConstants
import it.atm.app.data.local.TokenDataStore
import it.atm.app.auth.AccountManager
import it.atm.app.util.AppLogger
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import javax.inject.Inject

@HiltAndroidApp
class AtmApp : Application(), ImageLoaderFactory {

    @Inject lateinit var accountManager: AccountManager
    @Inject lateinit var tokenDataStore: TokenDataStore
    @Inject lateinit var httpClient: OkHttpClient

    override fun onCreate() {
        super.onCreate()
        AppLogger.init(BuildConfig.DEBUG)
        AppLogger.d("APP", "AtmApp onCreate")
        runBlocking { accountManager.load() }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient {
                httpClient.newBuilder()
                    .addInterceptor { chain ->
                        val request = chain.request()
                        val host = request.url.host
                        val isAtmHost = host == "atm.it" || host.endsWith(".atm.it")
                        // These are API credentials: never send them to arbitrary
                        // image hosts (profile image URLs can point anywhere).
                        if (!isAtmHost) {
                            return@addInterceptor chain.proceed(request)
                        }
                        val userId = tokenDataStore.getUserId()
                        val builder = request.newBuilder()
                        builder.addHeader("ocp-apim-subscription-key", AuthConstants.APIM_KEY)
                        builder.addHeader("datadog-device-guid", tokenDataStore.getDeviceGuid())
                        if (userId != null) {
                            builder.addHeader("datadog-userid", userId)
                            builder.addHeader("Cache-Control", "no-cache, no-store")
                        }
                        chain.proceed(builder.build())
                    }
                    .build()
            }
            .crossfade(true)
            .build()
    }
}
