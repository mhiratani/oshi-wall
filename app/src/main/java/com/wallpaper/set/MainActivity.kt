package com.wallpaper.set

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.wallpaper.set.ui.navigation.SetWallpaperNavGraph
import com.wallpaper.set.ui.theme.SetWallpaperTheme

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
