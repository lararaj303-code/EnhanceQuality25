package com.enhancequality.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.enhancequality.app.ui.EnhanceScreen
import com.enhancequality.app.ui.theme.EnhanceQuality25Theme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            EnhanceQuality25Theme {
                EnhanceScreen()
            }
        }
    }
}
