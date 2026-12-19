package com.hizpo.launcher

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object LauncherPrefs {
    const val NAME = "launcher_prefs"
    const val KEY_CAR_ANGLE = "car_angle"
}

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferences

    private lateinit var speedometer: SpeedometerView
    private lateinit var roadLines: RoadLinesView
    private lateinit var groundView: GroundShadowView
    private lateinit var ivCar: ImageView
    private lateinit var ivRotate: ImageView
    private lateinit var tvClock: TextView
    private lateinit var tvDate: TextView
    private lateinit var tvTemp: TextView
    private lateinit var ivWeather: ImageView
    private lateinit var ivWifi: ImageView
    private lateinit var ivAlbum: ImageView
    private lateinit var tvSong: TextView
    private lateinit var tvArtist: TextView
    private lateinit var tvPos: TextView
    private lateinit var tvDur: TextView
    private lateinit var sbProgress: SeekBar
    private lateinit var btnPlay: ImageView

    private lateinit var gps: GpsSpeedManager
    private lateinit var weather: WeatherManager
    private lateinit var music: MusicControllerHelper
    private lateinit var dock: AppDockManager

    private val trLocale = Locale("tr", "TR")
    private val timeFmt = SimpleDateFormat("HH:mm", trLocale)
    private val dateFmt = SimpleDateFormat("d MMM EEE", trLocale)

    private val carViews = intArrayOf(
        R.drawable.car_view_0, R.drawable.car_view_1, R.drawable.car_view_2, R.drawable.car_view_3
    )
    private var carIndex = 0

    private var lastLat: Double? = null
    private var lastLon: Double? = null
    private var lastWeatherAttempt = 0L
    private var lastWeatherOk = false

    private var wasMoving = false
    private var userSeeking = false
    private var currentDuration = 0L

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { gps.start() }

    private val netReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = updateWifi()
    }

    // ------------------------------------------------------------------ yaşam döngüsü

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = getSharedPreferences(LauncherPrefs.NAME, MODE_PRIVATE)

        bindViews()
        setupCar()
        setupMusic()
        setupDock()
        setupGps()
        startLoops()

        // Ana ekranda Geri tuşu hiçbir şey yapmaz
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {}
        })

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter().apply {
            @Suppress("DEPRECATION")
            addAction(ConnectivityManager.CONNECTIVITY_ACTION)
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
        }
        registerReceiver(netReceiver, filter)
        updateWifi()
    }

    override fun onStop() {
        try {
            unregisterReceiver(netReceiver)
        } catch (_: IllegalArgumentException) {
        }
        super.onStop()
    }

    override fun onDestroy() {
        dock.dismissDialog()
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUi()
    }

    private fun hideSystemUi() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val c = WindowInsetsControllerCompat(window, window.decorView)
        c.hide(WindowInsetsCompat.Type.systemBars())
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    // ------------------------------------------------------------------ kurulum

    private fun bindViews() {
        speedometer = findViewById(R.id.speedometer)
        roadLines = findViewById(R.id.roadLines)
        groundView = findViewById(R.id.groundView)
        ivCar = findViewById(R.id.ivCar)
        ivRotate = findViewById(R.id.ivRotate)
        tvClock = findViewById(R.id.tvClock)
        tvDate = findViewById(R.id.tvDate)
        tvTemp = findViewById(R.id.tvTemp)
        ivWeather = findViewById(R.id.ivWeather)
        ivWifi = findViewById(R.id.ivWifi)
        ivAlbum = findViewById(R.id.ivAlbum)
        tvSong = findViewById(R.id.tvSong)
        tvArtist = findViewById(R.id.tvArtist)
        tvPos = findViewById(R.id.tvPos)
        tvDur = findViewById(R.id.tvDur)
        sbProgress = findViewById(R.id.sbProgress)
        btnPlay = findViewById(R.id.btnPlay)
    }

    private fun setupCar() {
        carIndex = prefs.getInt(LauncherPrefs.KEY_CAR_ANGLE, 0).coerceIn(0, carViews.size - 1)
        ivCar.setImageResource(carViews[carIndex])
        val rotate = View.OnClickListener { nextCarAngle() }
        ivCar.setOnClickListener(rotate)
        ivRotate.setOnClickListener(rotate)
        findViewById<View>(R.id.tvCarTitle).setOnClickListener(rotate)
    }

    private fun nextCarAngle() {
        carIndex = (carIndex + 1) % carViews.size
        prefs.edit().putInt(LauncherPrefs.KEY_CAR_ANGLE, carIndex).apply()

        ivRotate.animate().cancel()
        ivRotate.rotation = 0f
        ivRotate.animate().rotation(180f).setDuration(350).start()

        ivCar.animate().cancel()
        ivCar.animate().alpha(0f).setDuration(150).withEndAction {
            ivCar.setImageResource(carViews[carIndex])
            ivCar.animate().alpha(1f).setDuration(220).start()
        }.start()
    }

    private fun setupDock() {
        dock = AppDockManager(this)
        dock.attach(findViewById(R.id.dockList))
        findViewById<View>(R.id.btnAddApp).setOnClickListener { dock.showPicker() }
    }

    private fun setupGps() {
        gps = GpsSpeedManager(this)
        gps.onSpeed = { kmh -> onSpeed(kmh) }
        gps.onLocation = { lat, lon ->
            lastLat = lat
            lastLon = lon
        }
        lifecycle.addObserver(gps)
        weather = WeatherManager(this)
    }

    private fun setupMusic() {
        music = MusicControllerHelper(this) { info -> renderMusic(info) }
        lifecycle.addObserver(music)

        findViewById<View>(R.id.btnPrev).setOnClickListener { music.previous() }
        findViewById<View>(R.id.btnNext).setOnClickListener { music.next() }
        btnPlay.setOnClickListener { music.playPause() }

        // Bildirim erişimi kapalıysa karta dokununca ayar ekranı açılır
        findViewById<View>(R.id.musicCard).setOnClickListener {
            if (!music.hasAccess()) {
                try {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {
                }
            }
        }

        sbProgress.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser && currentDuration > 0) tvPos.text = fmt(currentDuration * progress / 1000)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                userSeeking = true
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                userSeeking = false
                if (currentDuration > 0) music.seekTo(currentDuration * (seekBar?.progress ?: 0) / 1000)
            }
        })
    }

    // ------------------------------------------------------------------ döngüler (lifecycle-aware)

    private fun startLoops() {
        // Saat / tarih: her dakika başında
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    val now = Date()
                    tvClock.text = timeFmt.format(now)
                    tvDate.text = dateFmt.format(now)
                    delay(60_000L - System.currentTimeMillis() % 60_000L + 50L)
                }
            }
        }

        // Müzik ilerleme çubuğu: saniyede bir
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    updateProgress()
                    delay(1000L)
                }
            }
        }

        // Hava durumu: 20 dakikada bir (başarısızsa 2 dakikada bir tekrar dener)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                showCachedWeather()
                while (true) {
                    val lat = lastLat
                    val lon = lastLon
                    val now = SystemClock.elapsedRealtime()
                    val interval = if (lastWeatherOk) 20 * 60_000L else 2 * 60_000L
                    if (lat != null && lon != null &&
                        (lastWeatherAttempt == 0L || now - lastWeatherAttempt >= interval)
                    ) {
                        lastWeatherAttempt = now
                        val w = weather.fetch(lat, lon)
                        lastWeatherOk = w != null
                        if (w != null) showWeather(w)
                    }
                    delay(15_000L)
                }
            }
        }
    }

    // ------------------------------------------------------------------ arayüz güncellemeleri

    private fun onSpeed(kmh: Float) {
        speedometer.setSpeed(kmh)
        val moving = kmh > 0f
        val cps = if (moving) 0.35f + kmh / 140f else 0f
        roadLines.setFlow(cps)
        groundView.setFlow(cps)
        if (moving != wasMoving) {
            wasMoving = moving
            roadLines.animate().alpha(if (moving) 1f else 0.25f).setDuration(300).start()
        }
    }

    private fun showCachedWeather() {
        val w = weather.cached()
        if (w != null) showWeather(w) else {
            tvTemp.text = "--°C"
            ivWeather.visibility = View.INVISIBLE
        }
    }

    private fun showWeather(w: WeatherManager.Weather) {
        tvTemp.text = "${w.tempC}°C"
        ivWeather.setImageResource(WeatherManager.iconRes(w))
        ivWeather.visibility = View.VISIBLE
    }

    private fun updateWifi() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = try {
            cm.getNetworkCapabilities(cm.activeNetwork)
        } catch (_: SecurityException) {
            null
        }
        val onWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        ivWifi.alpha = if (onWifi) 1f else 0.3f
        ivWifi.setColorFilter(ContextCompat.getColor(this, if (onWifi) R.color.accent else R.color.text_secondary))
    }

    private fun renderMusic(info: MusicControllerHelper.MusicInfo?) {
        if (info == null) {
            if (music.hasAccess()) {
                tvSong.setText(R.string.no_music)
                tvArtist.setText(R.string.music_hint_start)
            } else {
                tvSong.setText(R.string.music_access_off)
                tvArtist.setText(R.string.music_access_hint)
            }
            showAlbum(null)
            btnPlay.setImageResource(R.drawable.ic_play)
            currentDuration = 0L
            sbProgress.isEnabled = false
            sbProgress.progress = 0
            tvPos.text = fmt(0)
            tvDur.text = fmt(0)
            return
        }
        tvSong.text = info.title.ifBlank { getString(R.string.unknown_track) }
        tvArtist.text = info.artist.ifBlank { getString(R.string.unknown_artist) }
        showAlbum(info.art)
        btnPlay.setImageResource(if (info.playing) R.drawable.ic_pause else R.drawable.ic_play)
        currentDuration = info.durationMs
        sbProgress.isEnabled = info.durationMs > 0
        updateProgress()
    }

    private fun showAlbum(bmp: Bitmap?) {
        if (bmp != null) {
            ivAlbum.setPadding(0, 0, 0, 0)
            ivAlbum.scaleType = ImageView.ScaleType.CENTER_CROP
            ivAlbum.setImageBitmap(bmp)
        } else {
            val p = (24 * resources.displayMetrics.density).toInt()
            ivAlbum.setPadding(p, p, p, p)
            ivAlbum.scaleType = ImageView.ScaleType.CENTER_INSIDE
            ivAlbum.setImageResource(R.drawable.ic_music_note)
        }
    }

    private fun updateProgress() {
        if (userSeeking) return
        val dur = currentDuration
        val pos = music.currentPositionMs().coerceIn(0L, if (dur > 0) dur else Long.MAX_VALUE)
        sbProgress.progress = if (dur > 0) (pos * 1000 / dur).toInt() else 0
        tvPos.text = fmt(pos)
        tvDur.text = fmt(dur)
    }

    private fun fmt(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60)
    }
}
