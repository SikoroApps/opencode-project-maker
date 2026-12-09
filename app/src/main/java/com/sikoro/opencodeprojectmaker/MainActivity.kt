package com.sikoro.opencodeprojectmaker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.sikoro.opencodeprojectmaker.ui.nav.AppNav
import com.sikoro.opencodeprojectmaker.ui.theme.OpenCodeTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            OpenCodeTheme {
                AppNav()
            }
        }
    }
}
