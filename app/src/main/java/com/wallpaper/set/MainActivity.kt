package com.hilamalu.oshiwall

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.hilamalu.oshiwall.ui.navigation.SetWallpaperNavGraph
import com.hilamalu.oshiwall.ui.theme.SetWallpaperTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SetWallpaperTheme {
                SetWallpaperNavGraph()
            }
        }
    }
}
