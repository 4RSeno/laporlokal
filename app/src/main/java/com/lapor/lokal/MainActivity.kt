package com.lapor.lokal

import android.Manifest
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.AppBarConfiguration
import androidx.navigation.ui.setupActionBarWithNavController
import androidx.navigation.ui.setupWithNavController
import com.lapor.lokal.databinding.ActivityMainBinding
import com.lapor.lokal.model.UserRole
import com.lapor.lokal.util.hasLocationPermission
import com.lapor.lokal.util.openAppSettings
import com.lapor.lokal.util.shouldShowLocationRationale
import com.lapor.lokal.viewmodel.MainViewModel
import com.lapor.lokal.worker.SyncNotificationsWorker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Activity host tunggal berbasis Navigation Component (nav_graph.xml) + ViewBinding.
 * Seluruh state & logika data berada di MainViewModel + LaporRepository (tidak ada HTTP/DB di Activity).
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var navController: NavController
    private val viewModel: MainViewModel by viewModels()

    private val topLevelDestinations = setOf(
        R.id.homeFragment,
        R.id.mapFragment,
        R.id.historyFragment,
        R.id.adminFragment
    )

    private var notifBadgeView: TextView? = null
    private var hasPromptedLocationAtStartup = false

    private val startupLocationLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (!granted && !shouldShowLocationRationale(this)) {
            showLocationSettingsDialog()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)

        val navHost = supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        navController = navHost.navController

        val appBarConfig = AppBarConfiguration(topLevelDestinations)
        setupActionBarWithNavController(navController, appBarConfig)
        binding.bottomNav.setupWithNavController(navController)

        binding.fabCreateReport.setOnClickListener {
            if (navController.currentDestination?.id != R.id.createReportFragment) {
                navController.navigate(R.id.action_global_to_create_report)
            }
        }

        navController.addOnDestinationChangedListener { _, destination, _ ->
            if (destination.id != R.id.mapFragment && viewModel.isMapFullScreen.value == true) {
                viewModel.setMapFullScreen(false)
            }
            updateChromeVisibility(destination.id)
        }

        observeViewModel()
    }

    private fun observeViewModel() {
        viewModel.isRestoringSession.observe(this) { restoring ->
            binding.startupOverlay.visibility = if (restoring) View.VISIBLE else View.GONE
            if (!restoring) {
                syncNavigationWithAuth()
            }
        }

        viewModel.currentUser.observe(this) { user ->
            binding.bottomNav.menu.findItem(R.id.adminFragment)?.isVisible =
                user?.role == UserRole.ADMIN
            if (viewModel.isRestoringSession.value == false) {
                syncNavigationWithAuth()
            }
            updateChromeVisibility(navController.currentDestination?.id ?: R.id.loginFragment)
            if (user != null) {
                promptLocationPermissionSafely()
            }
        }

        viewModel.bannedSessionReason.observe(this) { reason ->
            if (!reason.isNullOrBlank()) {
                AlertDialog.Builder(this)
                    .setTitle("Akun Diblokir")
                    .setMessage("Sesi Anda dihentikan karena akun diblokir oleh Admin.\n\nAlasan: $reason")
                    .setCancelable(false)
                    .setPositiveButton("Mengerti") { _, _ ->
                        viewModel.clearBannedNotice()
                    }
                    .show()
            }
        }

        viewModel.unreadNotificationCount.observe(this) { count ->
            updateNotifBadge(count)
        }

        viewModel.isMapFullScreen.observe(this) {
            updateChromeVisibility(navController.currentDestination?.id ?: R.id.homeFragment)
        }
    }

    private fun syncNavigationWithAuth() {
        val user = viewModel.currentUser.value
        val currentId = navController.currentDestination?.id
        if (user != null) {
            if (currentId == R.id.loginFragment) {
                navController.navigate(R.id.action_login_to_home)
            }
        } else {
            if (currentId != null && currentId != R.id.loginFragment) {
                navController.navigate(R.id.action_global_to_login)
            }
        }
    }

    private fun updateChromeVisibility(destinationId: Int) {
        val user = viewModel.currentUser.value
        val fullScreenMap = viewModel.isMapFullScreen.value == true
        val isLogin = destinationId == R.id.loginFragment || user == null

        if (isLogin || fullScreenMap) {
            binding.appBarLayout.visibility = View.GONE
            binding.bottomNav.visibility = View.GONE
            binding.fabCreateReport.visibility = View.GONE
            return
        }

        binding.appBarLayout.visibility = View.VISIBLE
        val isTopLevel = topLevelDestinations.contains(destinationId)
        binding.bottomNav.visibility = if (isTopLevel) View.VISIBLE else View.GONE
        binding.fabCreateReport.visibility = if (
            destinationId == R.id.homeFragment ||
            destinationId == R.id.mapFragment ||
            destinationId == R.id.historyFragment
        ) {
            View.VISIBLE
        } else {
            View.GONE
        }

        supportActionBar?.subtitle = if (isTopLevel && user != null) {
            "${user.name} (${user.role.label})"
        } else {
            null
        }
        invalidateOptionsMenu()
    }

    /**
     * Meminta izin lokasi setelah startup stabil agar tidak bentrok dengan dialog OS di Android 13-16.
     */
    private fun promptLocationPermissionSafely() {
        if (hasPromptedLocationAtStartup || hasLocationPermission(this)) return
        hasPromptedLocationAtStartup = true
        lifecycleScope.launch {
            delay(450L)
            if (!isFinishing && !hasLocationPermission(this@MainActivity)) {
                startupLocationLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            }
        }
    }

    private fun showLocationSettingsDialog() {
        AlertDialog.Builder(this)
            .setTitle("Izin Lokasi Diperlukan")
            .setMessage("Aktifkan izin lokasi di Pengaturan agar peta otomatis terpusat pada lokasi HP Anda.")
            .setPositiveButton("Buka Pengaturan") { _, _ ->
                openAppSettings(this)
            }
            .setNegativeButton("Nanti", null)
            .show()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        val currentId = navController.currentDestination?.id
        if (currentId == R.id.loginFragment || viewModel.currentUser.value == null) {
            return false
        }
        menuInflater.inflate(R.menu.top_app_bar_menu, menu)
        val notifItem = menu.findItem(R.id.action_notifications)
        notifItem?.setActionView(R.layout.view_notif_badge)
        val actionView = notifItem?.actionView
        notifBadgeView = actionView?.findViewById(R.id.tvNotifBadgeCount)
        actionView?.setOnClickListener {
            onOptionsItemSelected(notifItem)
        }
        updateNotifBadge(viewModel.unreadNotificationCount.value ?: 0)
        return true
    }

    private fun updateNotifBadge(unreadCount: Int) {
        val badge = notifBadgeView ?: return
        if (unreadCount > 0) {
            badge.visibility = View.VISIBLE
            badge.text = if (unreadCount > 99) "99+" else unreadCount.toString()
        } else {
            badge.visibility = View.GONE
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_notifications -> {
                if (navController.currentDestination?.id != R.id.notificationFragment) {
                    navController.navigate(R.id.action_global_to_notifications)
                }
                true
            }
            R.id.action_sync_now -> {
                SyncNotificationsWorker.enqueueNow(this, showSummaryNotification = true)
                viewModel.refreshReports()
                viewModel.refreshNotifications()
                Toast.makeText(
                    this,
                    "Sinkronisasi background (WorkManager) berjalan...",
                    Toast.LENGTH_SHORT
                ).show()
                true
            }
            R.id.action_logout -> {
                AlertDialog.Builder(this)
                    .setTitle("Keluar Akun")
                    .setMessage("Apakah Anda yakin ingin keluar dari Lapor Lokal?")
                    .setPositiveButton("Keluar") { _, _ ->
                        viewModel.logout()
                    }
                    .setNegativeButton("Batal", null)
                    .show()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        return navController.navigateUp() || super.onSupportNavigateUp()
    }
}
