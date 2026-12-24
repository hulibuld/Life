package com.hulibuld.healthhub

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.hulibuld.healthhub.ui.LifeNavHost

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as LifeApplication).container
        setContent {
            LifeNavHost(container = container, activity = this)
        }
    }
}
