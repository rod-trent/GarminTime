package com.rodtrent.garmintime

import android.app.Application

class GarminTimeApp : Application() {
    lateinit var bridge: ConnectBridge
        private set

    override fun onCreate() {
        super.onCreate()
        bridge = ConnectBridge(this)
    }
}
