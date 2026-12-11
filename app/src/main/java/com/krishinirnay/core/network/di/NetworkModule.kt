package com.krishinirnay.core.network.di

import android.content.Context
import android.net.ConnectivityManager
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import com.krishinirnay.BuildConfig
import com.krishinirnay.core.llm.ChatApiService
import com.krishinirnay.core.llm.local.LocalLlmApiService
import com.krishinirnay.core.ml.PhonePhotoCheck
import com.krishinirnay.core.network.DeviceLocator
import com.krishinirnay.core.network.DiseaseApiService
import com.krishinirnay.core.network.HealthApiService
import com.krishinirnay.core.network.IrrigationApiService
import com.krishinirnay.core.network.LocalNetworkSocketFactory
import com.krishinirnay.core.network.MarketApiService
import com.krishinirnay.core.network.OpenMeteoDirect
import com.krishinirnay.core.network.PestApiService
import com.krishinirnay.core.network.SensorApiService
import com.krishinirnay.core.network.ServerLocator
import com.krishinirnay.core.network.ServerRedirectInterceptor
import com.krishinirnay.core.network.WeatherApiService
import com.krishinirnay.core.network.or
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit

/**
 * Tags the client/Retrofit used *only* for the Local LLM: a streamed answer may
 * take up to a minute in total, as long as words keep arriving.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class LocalLlmClient

/**
 * Tags the client used to download the on-device LLM model file (500MB+) —
 * needs a much longer read timeout than any other request in the app (a slow
 * connection downloading hundreds of MB can easily exceed 15s between
 * progress, even though it is still succeeding), and no API-key header is
 * strictly required here, but reusing the same base client keeps this
 * consistent with every other request this app makes to its own server.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ModelDownloadClient

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    private const val DEFAULT_TIMEOUT_SECONDS = 15L
    // The server is on the local network: it answers at once or not at all, and
    // a fast failure lets ServerLocator find it on Wi-Fi without a long wait.
    private const val CONNECT_TIMEOUT_SECONDS = 5L
    // The server gives up on the model after 10 silent seconds and says so; this only has to outlast that.
    private const val LOCAL_LLM_READ_TIMEOUT_SECONDS = 15L
    private const val LOCAL_LLM_CALL_TIMEOUT_SECONDS = 60L

    // A 500MB+ model over a slow/unreliable connection can legitimately take
    // many minutes — this is a one-time explicit download the farmer
    // triggers, not a request that should ever "time out" while still making
    // progress. Connect timeout stays short since a dead server should fail
    // fast either way.
    private const val MODEL_DOWNLOAD_READ_TIMEOUT_MINUTES = 30L

    @Provides
    @Singleton
    fun provideJson(): Json {
        return Json {
            ignoreUnknownKeys = true
        }
    }

    @Provides
    @Singleton
    fun provideApiKeyInterceptor(): Interceptor {
        return Interceptor { chain ->

            val request = chain.request()
                .newBuilder()
                .addHeader(
                    "X-API-Key",
                    BuildConfig.SERVER_API_KEY,
                )
                .build()

            chain.proceed(request)
        }
    }

    @Provides
    @Singleton
    fun provideOkHttpClient(
        apiKeyInterceptor: Interceptor,
        serverLocator: ServerLocator,
        deviceLocator: DeviceLocator,
        @ApplicationContext context: Context,
    ): OkHttpClient {

        val builder = OkHttpClient.Builder()
            // Sensors and pump: the ESP32 itself. The rest: USB (adb reverse) first, else the laptop found over Wi-Fi.
            .addInterceptor(ServerRedirectInterceptor(serverLocator, deviceLocator))
            .addInterceptor(apiKeyInterceptor)
            .socketFactory(LocalNetworkSocketFactory(context.getSystemService(ConnectivityManager::class.java)))
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(DEFAULT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(DEFAULT_TIMEOUT_SECONDS, TimeUnit.SECONDS)

        if (BuildConfig.DEBUG) {
            builder.addInterceptor(
                HttpLoggingInterceptor().apply {
                    level = HttpLoggingInterceptor.Level.BASIC
                },
            )
        }

        return builder.build()
    }

    /**
     * Same interceptors as the default client, but with a read timeout sized
     * for local model inference rather than for a network API. Only the Local
     * LLM service uses it, so a slow model can never make weather/market/
     * sensor calls hang.
     */
    @Provides
    @Singleton
    @LocalLlmClient
    fun provideLocalLlmOkHttpClient(
        okHttpClient: OkHttpClient,
    ): OkHttpClient {
        return okHttpClient.newBuilder()
            .readTimeout(LOCAL_LLM_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(LOCAL_LLM_CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    /**
     * No read/call timeout at all (0 = infinite in OkHttp) — a large download
     * must be judged by whether bytes are still arriving, not by a fixed
     * clock. [OnDeviceModelManager] is what actually protects the farmer
     * from a truly stalled connection, by checking real storage space first
     * and reporting a clear failure if the stream ends short of the
     * server's declared size.
     */
    @Provides
    @Singleton
    @ModelDownloadClient
    fun provideModelDownloadOkHttpClient(
        okHttpClient: OkHttpClient,
    ): OkHttpClient {
        return okHttpClient.newBuilder()
            .readTimeout(MODEL_DOWNLOAD_READ_TIMEOUT_MINUTES, TimeUnit.MINUTES)
            .callTimeout(0, TimeUnit.MINUTES)
            .build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(
        okHttpClient: OkHttpClient,
        json: Json,
    ): Retrofit {

        val contentType =
            "application/json".toMediaType()

        return Retrofit.Builder()
            .baseUrl(
                BuildConfig.SERVER_BASE_URL
            )
            .client(okHttpClient)
            .addConverterFactory(
                json.asConverterFactory(
                    contentType
                )
            )
            .build()
    }

    @Provides
    @Singleton
    fun provideDiseaseApiService(
        retrofit: Retrofit,
        phone: PhonePhotoCheck,
    ): DiseaseApiService {

        return retrofit.create(
            DiseaseApiService::class.java
        ).or(phone)
    }

    @Provides
    @Singleton
    fun provideHealthApiService(retrofit: Retrofit): HealthApiService = retrofit.create(HealthApiService::class.java)

    @Provides
    @Singleton
    fun provideSensorApiService(
        retrofit: Retrofit,
    ): SensorApiService {

        return retrofit.create(
            SensorApiService::class.java
        )
    }

    @Provides
    @Singleton
    fun provideIrrigationApiService(
        retrofit: Retrofit,
    ): IrrigationApiService {

        return retrofit.create(
            IrrigationApiService::class.java
        )
    }

    @Provides
    @Singleton
    fun providePestApiService(
        retrofit: Retrofit,
        phone: PhonePhotoCheck,
    ): PestApiService {

        return retrofit.create(
            PestApiService::class.java
        ).or(phone)
    }

    @Provides
    @Singleton
    fun provideChatApiService(
        retrofit: Retrofit,
    ): ChatApiService {

        return retrofit.create(
            ChatApiService::class.java
        )
    }

    @Provides
    @Singleton
    fun provideWeatherApiService(
        retrofit: Retrofit,
        direct: OpenMeteoDirect,
    ): WeatherApiService {

        return retrofit.create(
            WeatherApiService::class.java
        ).or(direct)
    }

    @Provides
    @Singleton
    fun provideMarketApiService(
        retrofit: Retrofit,
    ): MarketApiService {

        return retrofit.create(
            MarketApiService::class.java
        )
    }

    @Provides
    @Singleton
    @LocalLlmClient
    fun provideLocalLlmRetrofit(
        @LocalLlmClient okHttpClient: OkHttpClient,
        json: Json,
    ): Retrofit {

        return Retrofit.Builder()
            .baseUrl(
                BuildConfig.SERVER_BASE_URL
            )
            .client(okHttpClient)
            .addConverterFactory(
                json.asConverterFactory(
                    "application/json".toMediaType()
                )
            )
            .build()
    }

    @Provides
    @Singleton
    fun provideLocalLlmApiService(
        @LocalLlmClient retrofit: Retrofit,
    ): LocalLlmApiService {

        return retrofit.create(
            LocalLlmApiService::class.java
        )
    }
}