package com.pasa.lift

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.pasa.lift.data.AppDatabase
import com.pasa.lift.data.RoomSnapshotStore
import com.pasa.lift.ui.PasaLiftApp
import com.pasa.lift.ui.PasaLiftViewModel
import com.pasa.lift.domain.ExerciseJsonSource
import com.pasa.lift.domain.RpeJsonSource
import com.pasa.lift.ui.theme.PasaLiftTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ExerciseJsonSource.text = assets.open("exercises.json").bufferedReader().use { it.readText() }
        RpeJsonSource.text = assets.open("rpe.json").bufferedReader().use { it.readText() }
        val store = RoomSnapshotStore(AppDatabase.create(applicationContext).appStateDao())
        val viewModel = ViewModelProvider(
            this,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return PasaLiftViewModel(store) as T
                }
            },
        )[PasaLiftViewModel::class.java]
        setContent {
            PasaLiftTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                ) {
                    PasaLiftApp(viewModel)
                }
            }
        }
    }
}
