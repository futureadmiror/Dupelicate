package com.example.dupelicate

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.dupelicate.ui.theme.DupelicateTheme // change to match your package and project name
import androidx.compose.material3.MaterialTheme
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DupelicateTheme {
                MaterialTheme(typography = MaterialTheme.typography.withFont(AppFontFamily)) {
                    AppNavigation()
                }
            }
        }
    }
}