package com.riderapp.app

import android.app.Application
import com.riderapp.app.di.initKoinAndroid

/**
 * Android composition root: the single documented Koin start for Android
 * (D-017). Registered in the manifest via android:name=".RiderAppApplication".
 */
class RiderAppApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        initKoinAndroid(this)
    }
}
