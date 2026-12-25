package vn.canhan.xemtrenxe

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

open class MainActivity : AppCompatActivity() {
    open val onCar: Boolean = false

    private enum class Tab { SEARCH, FAVORITES, HISTORY }

    private var tab: Tab = Tab.SEARCH
    private val adapter = VideoAdapter { playFrom(it) }

    private lateinit var browse: View
    private lateinit var browseWeather: TextView
    private lateinit var weatherCard: View
    private lateinit var searchBox: EditText
    private lateinit var grid: RecyclerView
    private lateinit var message: TextView
    private lateinit var progress: View
    private lateinit var miniBar: View
    private lateinit var miniTitle: TextView
    private lateinit var miniPrev: ImageButton
    private lateinit var miniPlay: ImageButton
    private lateinit var miniNext: ImageButton
    private lateinit var playerPanel: View
    private lateinit var playerView: PlayerView
    private lateinit var playerHud: View
    private lateinit var playerHudWeather: TextView
    private lateinit var playerButtons: View
    private lateinit var playerQuickActions: View
    private lateinit var playerQuality: Button
    private lateinit var playerAutoNext: Button
    private lateinit var playerHudToggle: ImageButton
    private lateinit var playerStar: ImageButton
    private lateinit var seekFeedback: TextView
    private lateinit var tabs: Map<Tab, Button>

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var recognizer: SpeechRecognizer? = null
    private var pendingShare: String? = null
    private var showingVideo: Boolean = false
    private var feedbackJob: Job? = null

    private val askPermissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            WeatherService.refresh(this, force = true)
        }

    private val closePlayer = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            showPlayer(false)
        }
    }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            refreshPlayback()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (mediaItem != null && reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                if (onCar || !carVisible) showPlayer(true)
            }
            refreshPlayback()
            refreshQualityLabel()
        }

        override fun onTracksChanged(tracks: Tracks) {
            refreshQualityLabel()
        }

        override fun onPlayerError(error: PlaybackException) {
            var cause: Throwable = error
            while (cause.cause != null) cause = cause.cause!!
            toast(getString(R.string.play_error, cause.message ?: error.errorCodeName))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        browse = findViewById(R.id.browse)
        browseWeather = findViewById(R.id.browse_weather)
        weatherCard = findViewById(R.id.weather_card)
        searchBox = findViewById(R.id.search_box)
        grid = findViewById(R.id.grid)
        message = findViewById(R.id.message)
        progress = findViewById(R.id.progress)
        miniBar = findViewById(R.id.mini_bar)
        miniTitle = findViewById(R.id.mini_title)
        miniPrev = findViewById(R.id.mini_prev)
        miniPlay = findViewById(R.id.mini_play)
        miniNext = findViewById(R.id.mini_next)
        playerPanel = findViewById(R.id.player_panel)
        playerView = findViewById(R.id.player_view)
        playerHud = findViewById(R.id.player_hud)
        playerHudWeather = findViewById(R.id.player_hud_weather)
        playerButtons = findViewById(R.id.player_buttons)
        playerQuickActions = findViewById(R.id.player_quick_actions)
        playerQuality = findViewById(R.id.player_quality)
        playerAutoNext = findViewById(R.id.player_auto_next)
        playerHudToggle = findViewById(R.id.player_hud_toggle)
        playerStar = findViewById(R.id.player_star)
        seekFeedback = findViewById(R.id.seek_feedback)

        tabs = mapOf(
            Tab.SEARCH to findViewById(R.id.tab_search),
            Tab.FAVORITES to findViewById(R.id.tab_favorites),
            Tab.HISTORY to findViewById(R.id.tab_history)
        )

        ViewCompat.setOnApplyWindowInsetsListener(browse) { v, insets ->
            val i = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime()
            )
            v.setPadding(i.left, i.top, i.right, i.bottom)
            insets
        }

        grid.adapter = adapter
        grid.layoutManager = GridLayoutManager(this, columns())
        grid.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                val lm = recyclerView.layoutManager as GridLayoutManager
                if (tab == Tab.SEARCH && dy > 0 && lm.findLastVisibleItemPosition() >= adapter.itemCount - 6) {
                    Search.more()
                }
            }
        })

        searchBox.setOnEditorActionListener { _, actionId, event ->
            val enter = event?.keyCode == KeyEvent.KEYCODE_ENTER
            val go = actionId == EditorInfo.IME_ACTION_SEARCH ||
                (enter && event?.action == KeyEvent.ACTION_DOWN)
            if (go) search(searchBox.text.toString())
            go || enter
        }

        findViewById<View>(R.id.search_go).setOnClickListener { search(searchBox.text.toString()) }
        findViewById<View>(R.id.search_mic).setOnClickListener { listen() }

        // Thẻ thời tiết trên màn hình chính và HUD trong trình phát
        weatherCard.setOnClickListener { showWeatherDialog() }
        playerHud.setOnClickListener { showWeatherDialog() }

        for ((t, btn) in tabs) {
            btn.setOnClickListener { openTab(t) }
        }

        // Thanh mini player
        miniTitle.setOnClickListener { showPlayer(true) }
        miniPrev.setOnClickListener { skipPrevious() }
        miniPlay.setOnClickListener { togglePlayPause() }
        miniNext.setOnClickListener { skipNext() }

        // Nút điều khiển trên trình phát video
        findViewById<View>(R.id.player_close).setOnClickListener { showPlayer(false) }
        playerQuality.setOnClickListener { showQualityDialog() }
        playerAutoNext.setOnClickListener {
            val next = !Settings.autoPlayNext.value
            Settings.setAutoPlayNext(next)
            showFeedback(getString(if (next) R.string.auto_next_on else R.string.auto_next_off))
        }
        playerHudToggle.setOnClickListener {
            Settings.setShowPlayerHud(!Settings.showPlayerHud.value)
        }
        playerStar.setOnClickListener {
            controller?.currentMediaItem?.toVideo()?.let { v ->
                Library.toggleFavorite(v)
                playerStar.showFavorite(v.id)
            }
        }

        // Nút tua 10 giây & chuyển bài nhanh cho tài xế
        findViewById<View>(R.id.player_rew10).setOnClickListener { seekBy(-PlaybackService.SEEK_STEP_MS) }
        findViewById<View>(R.id.player_fwd10).setOnClickListener { seekBy(PlaybackService.SEEK_STEP_MS) }
        findViewById<View>(R.id.player_prev).setOnClickListener { skipPrevious() }
        findViewById<View>(R.id.player_next).setOnClickListener { skipNext() }

        playerView.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { vis ->
            playerButtons.visibility = vis
            playerQuickActions.visibility = vis
            updateHudVisibility(controllerVisible = (vis == View.VISIBLE))
        })

        onBackPressedDispatcher.addCallback(this, closePlayer)

        if (Search.state.value.query.isEmpty()) {
            tab = when {
                Library.favorites.value.isNotEmpty() -> Tab.FAVORITES
                Library.history.value.isNotEmpty() -> Tab.HISTORY
                else -> Tab.SEARCH
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    Library.favorites.collect {
                        adapter.notifyItemRangeChanged(0, adapter.itemCount)
                    }
                }
                launch {
                    combine(Search.state, Library.favorites, Library.history) { _, _, _ -> Unit }
                        .collect { render() }
                }
                launch {
                    Settings.maxVideoHeight.collect {
                        applyVideoQualityToController()
                        refreshQualityLabel()
                    }
                }
                launch {
                    Settings.autoPlayNext.collect { enabled ->
                        playerAutoNext.text = getString(
                            if (enabled) R.string.auto_next_short_on else R.string.auto_next_short_off
                        )
                        playerAutoNext.setTextColor(
                            ContextCompat.getColor(
                                this@MainActivity,
                                if (enabled) R.color.accent else R.color.text_dim
                            )
                        )
                    }
                }
                launch {
                    Settings.showPlayerHud.collect { show ->
                        playerHudToggle.alpha = if (show) 1.0f else 0.45f
                        updateHudVisibility(controllerVisible = playerButtons.isVisible)
                    }
                }
                launch {
                    WeatherService.state.collect { info ->
                        renderWeather(info)
                    }
                }
            }
        }

        lifecycleScope.launch {
            var last = Search.state.value.query
            Search.state.collect { s ->
                if (s.query != last) {
                    last = s.query
                    searchBox.setText(s.query)
                    openTab(Tab.SEARCH)
                }
            }
        }

        if (!onCar && savedInstanceState == null) {
            val perms = mutableListOf(
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
            if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
            askPermissions.launch(perms.toTypedArray())
        }

        if (savedInstanceState == null) handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        if (onCar) carVisible = true
        WeatherService.refresh(this, force = false)
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        controllerFuture = future
        future.addListener({
            if (future === controllerFuture && !future.isCancelled) {
                runCatching { future.get() }.onSuccess { connected(it) }
            }
        }, ContextCompat.getMainExecutor(this))
    }

    override fun onStop() {
        if (onCar) carVisible = false
        setVideo(false)
        recognizer?.destroy()
        recognizer = null
        controller?.removeListener(listener)
        controller = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        super.onStop()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        (grid.layoutManager as GridLayoutManager).spanCount = columns()
    }

    /**
     * Điều khiển phím vô lăng, núm xoay xe và phím media phần cứng.
     * Không chặn phím âm lượng (VOLUME_UP / VOLUME_DOWN / VOLUME_MUTE) để hệ thống xe xử lý.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val typingInSearch = searchBox.hasFocus() && !playerPanel.isVisible
            when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                KeyEvent.KEYCODE_HEADSETHOOK -> {
                    togglePlayPause()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY -> {
                    controller?.let { it.prepare(); it.play() }
                    showFeedback(getString(R.string.play))
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PAUSE,
                KeyEvent.KEYCODE_MEDIA_STOP -> {
                    controller?.pause()
                    showFeedback(getString(R.string.pause))
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_NEXT,
                KeyEvent.KEYCODE_CHANNEL_UP -> {
                    skipNext()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                    skipPrevious()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    seekBy(PlaybackService.SEEK_STEP_MS)
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    seekBy(-PlaybackService.SEEK_STEP_MS)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> if (playerPanel.isVisible) {
                    seekBy(PlaybackService.SEEK_STEP_MS)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> if (playerPanel.isVisible) {
                    seekBy(-PlaybackService.SEEK_STEP_MS)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER -> if (playerPanel.isVisible && !typingInSearch) {
                    togglePlayPause()
                    return true
                }
                KeyEvent.KEYCODE_VOICE_ASSIST,
                KeyEvent.KEYCODE_SEARCH -> if (!typingInSearch) {
                    if (playerPanel.isVisible) showPlayer(false)
                    listen()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun columns(): Int =
        (resources.configuration.screenWidthDp / 240).coerceIn(1, 5)

    private fun connected(c: MediaController) {
        controller = c
        c.addListener(listener)
        applyVideoQualityToController()
        // Mở trình phát ngay trên xe khi đã có media item (kể cả đang tải / tạm dừng)
        if (playerPanel.isVisible || (onCar && c.currentMediaItem != null)) {
            showPlayer(true)
        }
        refreshPlayback()
        refreshQualityLabel()
        pendingShare?.let { playShared(it) }
    }

    private fun openTab(t: Tab) {
        tab = t
        render()
    }

    private fun search(query: String) {
        hideKeyboard()
        openTab(Tab.SEARCH)
        grid.scrollToPosition(0)
        Search.start(query)
    }

    private fun render() {
        val s = Search.state.value
        val items = when (tab) {
            Tab.SEARCH -> s.items
            Tab.FAVORITES -> Library.favorites.value
            Tab.HISTORY -> Library.history.value
        }
        adapter.submitList(items)
        for ((t, btn) in tabs) btn.isSelected = (t == tab)
        progress.isVisible = (tab == Tab.SEARCH && s.loading)
        message.isVisible = items.isEmpty() && !progress.isVisible
        message.text = when (tab) {
            Tab.HISTORY -> getString(R.string.no_history)
            Tab.FAVORITES -> getString(R.string.no_favorites)
            Tab.SEARCH -> when {
                s.error != null -> getString(R.string.search_error, s.error)
                s.query.isEmpty() -> getString(R.string.hint_start)
                else -> getString(R.string.no_results)
            }
        }
    }

    private fun playFrom(index: Int) {
        val c = controller ?: return
        val list = adapter.currentList
        val from = (index - 10).coerceAtLeast(0)
        val to = (index + 30).coerceAtMost(list.size)
        val queue = list.subList(from, to).map { it.toMediaItem() }
        c.setMediaItems(queue, index - from, C.TIME_UNSET)
        c.prepare()
        c.play()
        if (onCar || !carVisible) showPlayer(true)
    }

    private fun showPlayer(show: Boolean) {
        val visible = show && controller?.currentMediaItem != null
        playerPanel.isVisible = visible
        browse.isVisible = !visible
        closePlayer.isEnabled = visible
        playerView.keepScreenOn = visible
        setVideo(visible)
        updateHudVisibility(controllerVisible = playerButtons.isVisible)

        val insets = WindowCompat.getInsetsController(window, window.decorView)
        insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (visible) {
            hideKeyboard()
            insets.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            insets.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun setVideo(on: Boolean) {
        val c = controller
        showingVideo = on
        // Gắn trực tiếp ExoPlayer cục bộ (tránh lỗi Surface qua Binder IPC của MediaController)
        playerView.player = if (on) (PlaybackService.activePlayer ?: c) else null
        if (c == null) return
        applyVideoQualityToController()
    }

    private fun applyVideoQualityToController() {
        val c = controller ?: return
        val maxH = Settings.maxVideoHeight.value
        val builder = c.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
        if (maxH > 0) {
            builder.setMaxVideoSize(Int.MAX_VALUE, maxH)
        } else {
            builder.clearVideoSizeConstraints()
        }
        c.trackSelectionParameters = builder.build()
    }

    private fun currentPlayingVideoHeight(): Int {
        val p = PlaybackService.activePlayer ?: controller ?: return 0
        for (group in p.currentTracks.groups) {
            if (group.type == C.TRACK_TYPE_VIDEO && group.isSelected) {
                for (i in 0 until group.length) {
                    if (group.isTrackSelected(i)) {
                        val h = group.getTrackFormat(i).height
                        if (h > 0) return h
                    }
                }
            }
        }
        return 0
    }

    private fun refreshQualityLabel() {
        val pref = Settings.maxVideoHeight.value
        val activeH = currentPlayingVideoHeight()
        playerQuality.text = when {
            pref <= 0 && activeH > 0 -> "Auto (${activeH}p)"
            pref <= 0 -> "Auto"
            else -> "${pref}p"
        }
    }

    private fun showQualityDialog() {
        val options = Settings.qualityOptions
        val currentH = Settings.maxVideoHeight.value
        val activeH = currentPlayingVideoHeight()
        val labels = options.map { it.second }.toTypedArray()
        val checked = options.indexOfFirst { it.first == currentH }.coerceAtLeast(0)
        val title = if (activeH > 0) {
            "${getString(R.string.quality_title)} (${getString(R.string.quality_current, activeH)})"
        } else {
            getString(R.string.quality_title)
        }

        AlertDialog.Builder(this)
            .setTitle(title)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                val (height, label) = options[which]
                Settings.setMaxVideoHeight(height)
                showFeedback(getString(R.string.quality_applied, label))
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showWeatherDialog() {
        val cityNames = Settings.cities.map { it.name }
        val items = buildList {
            add("📍 ${getString(R.string.weather_gps_auto)}")
            add("🔄 ${getString(R.string.weather_refresh_now)}")
            cityNames.forEach { add("🏙 $it") }
        }.toTypedArray()

        val current = WeatherService.state.value
        val title = if (current != null) {
            "${current.icon} ${current.tempC}°C · ${current.description} (${current.locationName})"
        } else {
            getString(R.string.weather_dialog_title)
        }

        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> {
                        Settings.setUseGpsWeather(true)
                        if (!WeatherService.hasLocationPermission(this) && !onCar) {
                            askPermissions.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_COARSE_LOCATION,
                                    Manifest.permission.ACCESS_FINE_LOCATION
                                )
                            )
                        }
                        WeatherService.refresh(this, force = true)
                        toast(getString(R.string.weather_gps_auto))
                    }
                    1 -> {
                        WeatherService.refresh(this, force = true)
                        toast(getString(R.string.weather_loading))
                    }
                    else -> {
                        val cityIdx = which - 2
                        Settings.setUseGpsWeather(false)
                        Settings.setFallbackCityIndex(cityIdx)
                        WeatherService.refresh(this, force = true)
                        toast("Đã chọn thời tiết: ${Settings.cities[cityIdx].name}")
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun renderWeather(info: WeatherInfo?) {
        if (info == null) {
            browseWeather.text = getString(R.string.weather_loading)
            playerHudWeather.text = ""
            return
        }
        val tag = if (info.fromGps) " (${getString(R.string.weather_source_gps)})" else ""
        browseWeather.text = "${info.icon} ${info.tempC}°C · ${info.description} · ${info.locationName}$tag"
        playerHudWeather.text = info.compactText
    }

    private fun updateHudVisibility(controllerVisible: Boolean) {
        // Khi người dùng bật HUD, hiển thị gọn góc trên phải khi nút điều khiển đang ẩn để không đè nút
        playerHud.isVisible = playerPanel.isVisible && Settings.showPlayerHud.value && !controllerVisible
    }

    private fun togglePlayPause() {
        val c = controller ?: return
        if (c.isPlaying) {
            c.pause()
            showFeedback(getString(R.string.pause))
        } else {
            c.prepare()
            c.play()
            showFeedback(getString(R.string.play))
        }
    }

    private fun seekBy(deltaMs: Long) {
        val c = controller ?: return
        val duration = c.duration
        val target = (c.currentPosition + deltaMs).let { pos ->
            if (duration > 0L) pos.coerceIn(0L, duration) else pos.coerceAtLeast(0L)
        }
        c.seekTo(target)
        val sec = (deltaMs / 1000L).toInt()
        showFeedback(if (sec > 0) "+${sec}s" else "${sec}s")
    }

    private fun skipNext() {
        val c = controller ?: return
        if (c.hasNextMediaItem()) {
            c.seekToNextMediaItem()
            c.play()
            showFeedback(getString(R.string.next_video))
        } else {
            // Yêu cầu PlaybackService nối video liên quan và chuyển ngay
            startService(Intent(this, PlaybackService::class.java).setAction(PlaybackService.ACTION_NEXT))
            showFeedback(getString(R.string.next_video))
        }
    }

    private fun skipPrevious() {
        val c = controller ?: return
        if (c.currentPosition > 5_000L || !c.hasPreviousMediaItem()) {
            c.seekTo(0L)
        } else {
            c.seekToPreviousMediaItem()
        }
        c.play()
        showFeedback(getString(R.string.prev_video))
    }

    private fun showFeedback(text: String) {
        if (!playerPanel.isVisible) return
        feedbackJob?.cancel()
        seekFeedback.text = text
        seekFeedback.isVisible = true
        feedbackJob = lifecycleScope.launch {
            delay(900L)
            seekFeedback.isVisible = false
        }
    }

    private fun refreshPlayback() {
        val item = controller?.currentMediaItem
        miniBar.isVisible = item != null
        miniTitle.text = item?.mediaMetadata?.title
        val playing = controller?.isPlaying == true
        miniPlay.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        miniPlay.contentDescription = getString(if (playing) R.string.pause else R.string.play)
        playerStar.showFavorite(item?.toVideo()?.id)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_SEND -> takeShare(intent)
            ACTION_VOICE_SEARCH -> {
                showPlayer(false)
                listen()
            }
        }
    }

    private fun takeShare(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
        if (controller == null) pendingShare = text else playShared(text)
    }

    private fun playShared(text: String) {
        pendingShare = null
        toast(getString(R.string.opening))
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val id = YouTube.idFromText(text)
                        ?: error(getString(R.string.bad_link))
                    YouTube.resolve(id).video
                }
            }
            result.onSuccess { video ->
                controller?.let { c ->
                    c.setMediaItem(video.toMediaItem())
                    c.prepare()
                    c.play()
                }
            }
            result.onFailure { e ->
                toast(getString(R.string.play_error, e.message))
            }
        }
    }

    private fun listen() {
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) {
            if (onCar) toast(getString(R.string.mic_on_phone))
            else askPermissions.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            toast(getString(R.string.no_speech))
            return
        }
        controller?.pause()
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(this).also { recognizer = it }
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { searchBox.setHint(R.string.listening) }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onError(error: Int) {
                searchBox.setHint(R.string.search_hint)
                toast(getString(R.string.speech_error))
            }
            override fun onResults(results: Bundle?) {
                searchBox.setHint(R.string.search_hint)
                val q = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (q != null) search(q)
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN")
        r.startListening(intent)
    }

    private fun hideKeyboard() {
        searchBox.clearFocus()
        getSystemService(InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(searchBox.windowToken, 0)
    }

    private fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    }

    companion object {
        const val ACTION_VOICE_SEARCH = "vn.canhan.xemtrenxe.action.VOICE_SEARCH"
        var carVisible: Boolean = false
    }
}
