package com.sikoro.opencodeprojectmaker

import android.app.Application
import com.sikoro.opencodeprojectmaker.di.AppContainer

class OpenCodeApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
