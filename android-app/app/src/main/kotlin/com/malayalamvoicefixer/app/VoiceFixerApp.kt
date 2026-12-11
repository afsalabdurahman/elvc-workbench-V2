package com.malayalamvoicefixer.app

import android.app.Application
import com.malayalamvoicefixer.app.data.AppConfigStore
import com.malayalamvoicefixer.app.network.ElevenLabsApi
import com.malayalamvoicefixer.app.network.GeminiApi
import okhttp3.OkHttpClient

class VoiceFixerApp : Application() {
    lateinit var configStore: AppConfigStore
        private set
    lateinit var httpClient: OkHttpClient
        private set
    lateinit var elevenLabsApi: ElevenLabsApi
        private set
    lateinit var geminiApi: GeminiApi
        private set

    override fun onCreate() {
        super.onCreate()
        configStore = AppConfigStore(this)
        httpClient = ElevenLabsApi.defaultHttpClient()
        elevenLabsApi = ElevenLabsApi(httpClient)
        geminiApi = GeminiApi(httpClient)
    }
}
