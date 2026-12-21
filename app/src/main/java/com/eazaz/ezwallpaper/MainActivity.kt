package com.eazaz.ezwallpaper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import com.eazaz.ezwallpaper.ui.AppRoot
import com.eazaz.ezwallpaper.wall.WallService

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    /** The wallpaper changed its photo while the app is open. */
    private val changed = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, i: Intent) { vm.reload() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AppRoot(vm, this) }
    }

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(this, changed, IntentFilter(WallService.ACTION_STATE), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStop() {
        unregisterReceiver(changed)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
    }
}
