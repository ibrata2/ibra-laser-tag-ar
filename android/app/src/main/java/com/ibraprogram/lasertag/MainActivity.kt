package com.ibraprogram.lasertag

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.InputFilter
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Session
import com.google.ar.core.exceptions.UnavailableException
import java.util.UUID
import kotlin.concurrent.thread
import kotlin.random.Random

/**
 * ليزر IBRA — IBRA LASER TAG AR
 * حرب ليزر جماعية بالواقع المعزز. برمجة وتطوير ابراهيم الخزرجي
 */
class MainActivity : AppCompatActivity() {

    companion object {
        const val GOLD = 0xFFD4AF37.toInt()
        const val PANEL = 0xE60E1024.toInt()
        const val PANEL2 = 0xFF1F2547.toInt()
        const val CYAN = 0xFF26D9FF.toInt()
        const val MAGENTA = 0xFFFF3DA6.toInt()
        const val LIME = 0xFFB4FF3B.toInt()
        const val YELLOW = 0xFFFFD233.toInt()
        const val RED = 0xFFFF404C.toInt()
        const val INK = 0xFF0A0C24.toInt()
        const val SITE = "https://ibraprogram.netlify.app/"
        const val TELEGRAM = "https://t.me/ibraprogram"
        const val TIKTOK = "https://www.tiktok.com/@ibraprogram"
    }

    private lateinit var surface: GLSurfaceView
    private lateinit var renderer: GameRenderer
    private var session: Session? = null
    private var installRequested = false
    private var sfx: Sfx? = null
    @Volatile private var game: Game? = null
    @Volatile private var connecting = false
    private val myId = UUID.randomUUID().toString().replace("-", "").take(10)
    private val ui = Handler(Looper.getMainLooper())
    private val dp get() = resources.displayMetrics.density

    // الشاشات
    private lateinit var menu: View
    private lateinit var connectingPanel: View
    private lateinit var anchoring: View
    private lateinit var lobby: View
    private lateinit var hud: View
    private lateinit var ended: View
    private lateinit var about: View
    private lateinit var fatal: TextView
    private lateinit var toastBox: LinearLayout
    private lateinit var hurt: View

    private lateinit var nameInput: EditText
    private lateinit var codeInput: EditText

    private lateinit var anchorCode: TextView
    private lateinit var anchorTitle: TextView
    private lateinit var anchorHint: TextView
    private lateinit var anchorWarn: TextView
    private lateinit var modeMarker: Button
    private lateinit var modeManual: Button
    private lateinit var markerBar: ProgressBar
    private lateinit var yawBar: SeekBar
    private lateinit var placeBtn: Button
    private lateinit var confirmBtn: Button
    private lateinit var redoBtn: Button

    private lateinit var lobbyTitle: TextView
    private lateinit var lobbyList: LinearLayout
    private lateinit var lobbyWait: TextView
    private lateinit var startBtn: Button

    private lateinit var hpBar: ProgressBar
    private lateinit var hpText: TextView
    private lateinit var scoreText: TextView
    private lateinit var timerText: TextView
    private lateinit var roomSmall: TextView
    private lateinit var ammoText: TextView
    private lateinit var reloadBar: ProgressBar
    private lateinit var fireBtn: Button
    private lateinit var countdown: TextView
    private lateinit var practice: TextView
    private lateinit var death: View
    private lateinit var deathSub: TextView
    private lateinit var crosshair: CrosshairView

    private lateinit var winner: TextView
    private lateinit var scoreTable: LinearLayout
    private lateinit var againBtn: Button
    private lateinit var backLobbyBtn: Button
    private lateinit var endWait: TextView

    private var lastHurt = 0
    private var lastHit = 0

    // جديد: الأسلحة والمودات والمتجر
    private lateinit var picker: View
    private val weaponBtns = ArrayList<Button>()
    private lateinit var weaponName: TextView
    private lateinit var walletText: TextView
    private lateinit var shopPanel: View
    private lateinit var lobbyInfo: TextView
    private lateinit var matchRow: View
    private lateinit var modeFfa: Button
    private lateinit var modeTeams: Button
    private lateinit var weaponRow: View
    private lateinit var wOwn: Button
    private lateinit var wFloor: Button
    private lateinit var botRow: View
    private lateinit var enemyRow: View
    private lateinit var enemyZ: Button
    private lateinit var enemyP: Button
    private lateinit var botText: TextView
    private lateinit var shopBtn: Button
    private lateinit var teamBtn: Button
    private val prefs get() = getSharedPreferences("ibra", MODE_PRIVATE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        sfx = Sfx(this)
        renderer = GameRenderer(this) { displayRotation() }
        renderer.soundSink = { k -> sfx?.play(k) }
        renderer.onAnchored = { ui.post { vibrate(40) } }
        surface = GLSurfaceView(this).apply {
            preserveEGLContextOnPause = true
            setEGLContextClientVersion(2)
            setEGLConfigChooser(8, 8, 8, 8, 16, 0)
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
        setContentView(buildUi())
        ui.post(poll)
    }

    @Suppress("DEPRECATION")
    private fun displayRotation(): Int = (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation

    // ———————————————————————————— ARCore

    override fun onResume() {
        super.onResume()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 1)
            return
        }
        if (session == null) {
            try {
                when (ArCoreApk.getInstance().requestInstall(this, !installRequested)) {
                    ArCoreApk.InstallStatus.INSTALL_REQUESTED -> { installRequested = true; return }
                    else -> {}
                }
                val s = Session(this)
                GameRenderer.configure(s)
                session = s
                renderer.session = s
            } catch (e: UnavailableException) {
                showFatal("هذا الجهاز ما يدعم الواقع المعزز (ARCore)")
                return
            } catch (e: Exception) {
                showFatal("تعذر تشغيل الواقع المعزز: ${e.message}")
                return
            }
        }
        try { session?.resume() } catch (e: Exception) { showFatal("الكاميرا مشغولة أو غير متاحة"); session = null; return }
        surface.onResume()
    }

    override fun onPause() {
        super.onPause()
        surface.onPause()
        session?.pause()
    }

    override fun onDestroy() {
        super.onDestroy()
        ui.removeCallbacksAndMessages(null)
        leaveRoom(false)
        session?.close(); session = null
        sfx?.release()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (grantResults.isEmpty() || grantResults[0] != PackageManager.PERMISSION_GRANTED)
            showFatal("اللعبة تحتاج إذن الكاميرا حتى تشتغل بالواقع المعزز")
    }

    private fun showFatal(msg: String) { fatal.text = msg; fatal.visibility = View.VISIBLE }

    // ———————————————————————————— الغرف

    private fun cleanName(): String {
        val n = nameInput.text.toString().trim().take(16)
        val name = n.ifEmpty { "لاعب ${Random.nextInt(10, 99)}" }
        getSharedPreferences("ibra", MODE_PRIVATE).edit().putString("name", name).apply()
        return name
    }

    private fun hideKeyboard() {
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(window.decorView.windowToken, 0)
    }

    private fun startSolo() {
        if (connecting || game != null) return
        hideKeyboard()
        val g = Game(myId, cleanName()).apply {
            offline = true; isHost = true; hostId = myId; inRoom = true
            chosenWeapon = prefs.getInt("weapon", 4); color = 0
            botCount = prefs.getInt("bots", 4)
            resetLobby()
        }
        game = g
        renderer.resetFlow()
        renderer.game = g
    }

    private fun createRoom() {
        if (connecting) return
        hideKeyboard()
        val name = cleanName()
        connecting = true
        thread {
            var err: String? = null
            var ok = false
            for (attempt in 0 until 4) {
                val code = Random.nextInt(1000, 10000).toString()
                val r = openRoom(code, name)
                if (r.first == null) { err = "تعذر الاتصال — تأكد من الإنترنت"; break }
                if (r.second) { r.first!!.mqtt?.close(); continue } // الكود مستخدم — نجرب غيره
                val g = r.first!!
                g.isHost = true; g.hostId = myId; g.phase = Phase.LOBBY
                g.pickColor()
                g.inRoom = true
                g.sendRoom()
                ok = true
                break
            }
            if (!ok && err == null) err = "تعذر إنشاء الغرفة"
            ui.post { connecting = false; if (!ok) toast(err!!, RED) }
        }
    }

    private fun joinRoom() {
        if (connecting) return
        val code = codeInput.text.toString().trim()
        if (code.length != 4) { toast("الكود لازم 4 أرقام", RED); return }
        hideKeyboard()
        val name = cleanName()
        connecting = true
        thread {
            val (g, exists) = openRoom(code, name)
            var err: String? = null
            when {
                g == null -> err = "تعذر الاتصال — تأكد من الإنترنت"
                !exists -> { err = "الغرفة غير موجودة — تأكد من الكود"; closeGame(g) }
                g.players.size >= Rules.MAX_PLAYERS -> { err = "الغرفة ممتلئة"; closeGame(g) }
                else -> { g.pickColor(); g.inRoom = true }
            }
            ui.post { connecting = false; if (err != null) toast(err, RED) }
        }
    }

    /** يتصل ويشترك بموضوع الغرفة وينتظر شوية. يرجع (اللعبة، هل الغرفة موجودة). */
    private fun openRoom(code: String, name: String): Pair<Game?, Boolean> {
        val g = Game(myId, name)
        g.code = code
        g.chosenWeapon = prefs.getInt("weapon", 4)
        g.resetLobby()
        val roomSeen = java.util.concurrent.atomic.AtomicBoolean(false)
        val m = Mqtt("ibralt-$myId-${Random.nextInt(1000)}", g.base + "bye", myId.toByteArray(),
            onMessage = { t, p, _ ->
                if (t == g.base + "room" && p.isNotEmpty()) roomSeen.set(true)
                g.onNetMessage(t, p)
            },
            onLost = { ui.post { if (game === g) { toast("انقطع الاتصال بالغرفة", RED); leaveRoom(false) } } })
        g.mqtt = m
        if (m.connect() == null) return null to false
        m.subscribe(g.base + "#")
        game = g
        renderer.resetFlow()
        renderer.game = g
        val until = System.currentTimeMillis() + 2500
        while (System.currentTimeMillis() < until && !roomSeen.get()) Thread.sleep(100)
        if (roomSeen.get()) Thread.sleep(900) // نلم أسماء وألوان اللاعبين
        if (game !== g) return null to false
        return g to roomSeen.get()
    }

    private fun closeGame(g: Game) {
        g.mqtt?.close()
        if (game === g) { game = null; renderer.game = null }
    }

    private fun leaveRoom(sendBye: Boolean = true) {
        val g = game ?: return
        game = null
        renderer.game = null
        renderer.reanchorRequested = true
        if (g.offline) return
        val m = g.mqtt
        thread {
            try {
                if (sendBye) m?.publish(g.base + "bye", g.myId)
                if (g.isHost) m?.publish(g.base + "room", ByteArray(0), retain = true)
                Thread.sleep(150)
            } catch (_: Exception) {}
            m?.close()
        }
    }

    // ———————————————————————————— تحديث الواجهة

    private val poll = object : Runnable {
        override fun run() {
            try { refresh() } catch (_: Exception) {}
            ui.postDelayed(this, 80)
        }
    }

    private fun show(v: View, on: Boolean) { val s = if (on) View.VISIBLE else View.GONE; if (v.visibility != s) v.visibility = s }

    private fun refresh() {
        val g = game
        val inRoom = g != null && g.inRoom
        val anchored = inRoom && g!!.anchored
        if (g != null && g.roomClosed) { toast("المضيف سكّر الغرفة", RED); leaveRoom(false); return }

        show(menu, !inRoom && !connecting && about.visibility != View.VISIBLE && picker.visibility != View.VISIBLE)
        show(shopPanel, anchored && g!!.nearShop && g.phase != Phase.ENDED && g.phase != Phase.LOBBY)
        show(connectingPanel, connecting)
        show(anchoring, inRoom && !anchored)
        show(lobby, anchored && g!!.phase == Phase.LOBBY)
        show(hud, anchored && g!!.phase != Phase.ENDED)
        show(ended, anchored && g!!.phase == Phase.ENDED)
        show(crosshair, anchored && g!!.phase != Phase.ENDED)

        if (g != null) {
            while (true) { val t = g.toasts.poll() ?: break; toast(t.text, t.color) }
            if (g.hurtSeq != lastHurt) { lastHurt = g.hurtSeq; flashHurt(); vibrate(if (g.alive) 60 else 300) }
            if (g.hitSeq != lastHit) { lastHit = g.hitSeq; crosshair.pulse = 1f; crosshair.hitMark = if (g.hitKill) 1.6f else 1f }
        }
        if (anchoring.visibility == View.VISIBLE) refreshAnchoring(g!!)
        if (lobby.visibility == View.VISIBLE) refreshLobby(g!!)
        if (hud.visibility == View.VISIBLE) refreshHud(g!!)
        if (ended.visibility == View.VISIBLE) refreshEnded(g!!)
    }

    private fun refreshAnchoring(g: Game) {
        anchorCode.text = if (g.offline) "لعب فردي" else "كود الغرفة: ${g.code}"
        val manual = renderer.mode == AnchorMode.MANUAL
        styleToggle(modeManual, manual); styleToggle(modeMarker, !manual)
        anchorWarn.text = renderer.trackingHint ?: if (!renderer.hasFloor) "حرّك الموبايل ببطء على الأرضية حتى يتعرف عليها" else ""
        if (!manual) {
            anchorTitle.text = "وجّه الكاميرا على علامة IBRA"
            anchorHint.text = if (renderer.markerSupported) "اطبع العلامة وحطها على الأرض أو الجدار\nكل اللاعبين يمسحون نفس العلامة" else "العلامة ما تشتغل على هذا الجهاز — استخدم التحديد اليدوي"
            show(markerBar, true); markerBar.progress = (renderer.markerProgress * 100).toInt()
            show(yawBar, false); show(placeBtn, false); show(confirmBtn, false); show(redoBtn, false)
        } else if (!renderer.manualPlaced) {
            anchorTitle.text = "١) حدد نقطة على الأرض"
            anchorHint.text = "كل اللاعبين يحددون نفس النقطة الحقيقية\n(مثلاً علامة X بشريط لاصق)"
            show(markerBar, false); show(yawBar, false); show(placeBtn, true); show(confirmBtn, false); show(redoBtn, false)
            placeBtn.isEnabled = renderer.reticleValid; placeBtn.alpha = if (renderer.reticleValid) 1f else 0.45f
        } else {
            anchorTitle.text = "٢) وجّه السهم الأصفر"
            anchorHint.text = "دوّر السهم باتجاه نفس المَعلم للكل\n(الباب أو الشباك) ثم ثبّت"
            show(markerBar, false); show(yawBar, true); show(placeBtn, false); show(confirmBtn, true); show(redoBtn, true)
        }
    }

    private fun refreshLobby(g: Game) {
        lobbyTitle.text = if (g.offline) "لعب فردي" else "اللوبي — كود الغرفة: ${g.code}"
        show(startBtn, g.isHost); show(lobbyWait, !g.isHost)
        show(matchRow, g.isHost && !g.offline); show(weaponRow, g.isHost); show(botRow, g.offline)
        show(shopBtn, g.isHost); show(teamBtn, g.teamsMode && !g.offline)
        styleToggle(modeFfa, !g.teamsMode); styleToggle(modeTeams, g.teamsMode)
        styleToggle(wOwn, !g.floorWeapons); styleToggle(wFloor, g.floorWeapons)
        botText.text = "عدد الخصوم: ${g.botCount}"
        show(enemyRow, g.offline)
        styleToggle(enemyZ, g.zombies); styleToggle(enemyP, !g.zombies)
        val w = Weapons.of(g.chosenWeapon)
        lobbyInfo.text = (if (g.teamsMode) "فرق" else "ضد الكل") + "  •  " + (if (g.floorWeapons) "الأسلحة على الأرض" else "سلاحك معك") +
            "\nسلاحك: ${w?.name ?: "-"}" + (if (g.shop == null) "  •  المتجر: فوك نقطة التثبيت" else "  •  المتجر: منحط ✓")
        lobbyList.removeAllViews()
        if (g.offline) return
        fun row(name: String, color: Int, tag: String, ready: Boolean) {
            lobbyList.addView(text("•  $name$tag  —  ${if (ready) "جاهز" else "يثبت المكان..."}", 16f, color).apply {
                gravity = Gravity.START or Gravity.CENTER_VERTICAL; setPadding(0, (3 * dp).toInt(), 0, (3 * dp).toInt())
            })
        }
        row(g.myName, g.myColor, (if (g.isHost) "  (المضيف)" else "") + "  (أنت)", true)
        for (p in g.players.values) row(p.name, g.colorOf(p), if (p.id == g.hostId) "  (المضيف)" else "", p.anchored)
        lobbyList.addView(text("${g.players.size + 1} / ${Rules.MAX_PLAYERS} لاعب", 12f, 0x88FFFFFF.toInt()))
    }

    private fun refreshHud(g: Game) {
        hpBar.progress = g.hp
        val f = g.hp / Rules.MAX_HP.toFloat()
        hpBar.progressTintList = android.content.res.ColorStateList.valueOf(if (f > 0.5f) LIME else if (f > 0.25f) YELLOW else RED)
        hpText.text = "${g.hp}"
        scoreText.text = "إقصاء ${g.elims} • إصابات ${g.tags}"
        when (g.phase) {
            Phase.LOBBY -> timerText.text = "--:--"
            Phase.COUNTDOWN -> timerText.text = "3:00"
            else -> {
                val s = ((g.timeLeftMs + 999) / 1000).toInt()
                timerText.text = "${s / 60}:${"%02d".format(s % 60)}"
                timerText.setTextColor(if (s <= 10) RED else Color.WHITE)
            }
        }
        roomSmall.text = g.code
        val res = if (g.reserve >= 999) "∞" else "${g.reserve}"
        ammoText.text = if (g.weapon < 0) "—" else if (g.reloading) "..." else "${g.ammo} | $res"
        ammoText.setTextColor(if (g.ammo <= 3) RED else Color.WHITE)
        weaponName.text = Weapons.of(g.weapon)?.name ?: "بدون سلاح"
        walletText.text = "رصيد ${g.coins}" + (if (g.armor > 0) "  •  درع ${g.armor}" else "")
        reloadBar.progress = if (g.reloading) (100 - (g.reloadEnd - g.now) * 100 / Rules.RELOAD_MS).toInt() else 0
        fireBtn.alpha = if (g.canFire && !g.reloading) 1f else 0.45f
        show(countdown, g.phase == Phase.COUNTDOWN)
        if (g.phase == Phase.COUNTDOWN) countdown.text = "${(g.timeLeftMs + 999) / 1000}"
        show(practice, g.phase == Phase.LOBBY)
        show(death, !g.alive)
        if (!g.alive) deathSub.text = "ترجع خلال ${((g.respawnAt - g.now + 999) / 1000).coerceAtLeast(0)}"
    }

    private fun refreshEnded(g: Game) {
        data class Row(val name: String, val color: Int, val k: Int, val t: Int, val d: Int)
        val rows = ArrayList<Row>()
        rows.add(Row(g.myName + " (أنت)", g.myColor, g.elims, g.tags, g.deaths))
        for (p in g.players.values) rows.add(Row(p.name, g.colorOf(p), p.elims, p.tags, p.deaths))
        rows.sortWith(compareByDescending<Row> { it.k }.thenByDescending { it.t }.thenBy { it.d })
        if (g.teamsMode) {
            var r = if (g.team == 0) g.elims else 0; var b = if (g.team == 1) g.elims else 0
            for (p in g.players.values) if (p.team == 0) r += p.elims else b += p.elims
            winner.text = if (r == b) "تعادل! $r — $b" else "فاز ${Rules.TEAM_NAMES[if (r > b) 0 else 1]}  ($r — $b)"
            winner.setTextColor(if (r == b) YELLOW else Rules.TEAM_COLORS[if (r > b) 0 else 1])
        } else {
            winner.text = "الفائز: ${rows.first().name}"
            winner.setTextColor(YELLOW)
        }
        scoreTable.removeAllViews()
        scoreTable.addView(scoreRow("اللاعب", "إقصاء", "إصابات", "موت", 0x99FFFFFF.toInt(), true))
        rows.forEachIndexed { i, r -> scoreTable.addView(scoreRow("${i + 1}. ${r.name}", "${r.k}", "${r.t}", "${r.d}", r.color, false)) }
        show(againBtn, g.isHost); show(backLobbyBtn, g.isHost); show(endWait, !g.isHost)
    }

    // ———————————————————————————— بناء الواجهة

    @SuppressLint("ClickableViewAccessibility")
    private fun buildUi(): View {
        val root = FrameLayout(this)
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL
        root.addView(surface, match())

        // اللمس بأي مكان = رمي (أو وضع النقطة)
        val touch = View(this)
        touch.setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_DOWN) onScreenTap()
            true
        }
        root.addView(touch, match())

        root.addView(LabelsView(this, renderer), match())
        hurt = View(this).apply { setBackgroundColor(RED); alpha = 0f }
        root.addView(hurt, match())
        crosshair = CrosshairView(this)
        root.addView(crosshair, FrameLayout.LayoutParams(px(120), px(120), Gravity.CENTER))

        hud = buildHud(); root.addView(hud, match())
        lobby = buildLobby(); root.addView(lobby, match())
        anchoring = buildAnchoring(); root.addView(anchoring, match())
        ended = buildEnded(); root.addView(ended, match())
        menu = buildMenu(); root.addView(menu, match())
        connectingPanel = FrameLayout(this).apply {
            setBackgroundColor(0xEE05061A.toInt())
            addView(text("جارِ الاتصال...", 28f, CYAN), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
            isClickable = true
        }
        root.addView(connectingPanel, match())
        shopPanel = buildShopPanel()
        root.addView(shopPanel, FrameLayout.LayoutParams(px(470), -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = px(86) })
        picker = buildPicker(); root.addView(picker, match())
        about = buildAbout(); root.addView(about, match())

        toastBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        root.addView(toastBox, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = px(150) })

        fatal = text("", 18f, Color.WHITE).apply {
            setBackgroundColor(0xEE05061A.toInt()); visibility = View.GONE; setPadding(px(24), px(24), px(24), px(24))
        }
        root.addView(fatal, match())
        listOf(connectingPanel, anchoring, lobby, hud, ended, about, picker, shopPanel).forEach { it.visibility = View.GONE }
        return root
    }

    private fun onScreenTap() {
        val g = game ?: return
        if (!g.inRoom) return
        if (!g.anchored) {
            if (renderer.mode == AnchorMode.MANUAL && !renderer.manualPlaced) renderer.placeRequested = true
            return
        }
        if (g.phase != Phase.ENDED) renderer.fireRequested = true
    }

    private fun buildMenu(): View {
        val sv = ScrollView(this).apply { setBackgroundColor(0xD905061A.toInt()); isFillViewport = true }
        val col = column(px(20)).apply { gravity = Gravity.CENTER }
        sv.addView(FrameLayout(this).apply { addView(col, FrameLayout.LayoutParams(px(440), -2, Gravity.CENTER_HORIZONTAL)) }, ViewGroup.LayoutParams(-1, -2))
        col.addView(text("ليزر IBRA", 46f, CYAN).apply { setShadowLayer(18f, 0f, 0f, CYAN) })
        col.addView(text("IBRA LASER TAG AR", 17f, MAGENTA))
        col.addView(text("حرب ليزر بالواقع المعزز — بالمكتب أو بالبيت", 14f, 0xBBFFFFFF.toInt()), lp(top = 6))
        col.addView(text("اسمك", 14f, 0x99FFFFFF.toInt()), lp(top = 26))
        nameInput = input("اكتب اسمك", InputType.TYPE_CLASS_TEXT, 16).apply {
            setText(getSharedPreferences("ibra", MODE_PRIVATE).getString("name", ""))
        }
        col.addView(nameInput, lp(h = 56, top = 6))
        col.addView(button("لعب فردي ضد الزومبي والناس", LIME, INK) { startSolo() }, lp(h = 58, top = 16))
        col.addView(button("إنشاء غرفة أونلاين", MAGENTA, Color.WHITE) { createRoom() }, lp(h = 58, top = 10))
        col.addView(text("— أو انضم بكود الغرفة —", 13f, 0x88FFFFFF.toInt()), lp(top = 18))
        codeInput = input("0000", InputType.TYPE_CLASS_NUMBER, 4)
        col.addView(codeInput, lp(h = 56, top = 8))
        col.addView(button("انضمام", CYAN, INK) { joinRoom() }, lp(h = 58, top = 10))
        col.addView(button("اختيار السلاح", GOLD, INK) { showPicker() }, lp(h = 52, top = 18))
        col.addView(button("حول", PANEL2, Color.WHITE) { about.visibility = View.VISIBLE }, lp(h = 48, top = 10))
        return sv
    }

    private fun buildAnchoring(): View {
        val f = FrameLayout(this)
        val top = card()
        anchorCode = text("", 24f, YELLOW); top.addView(anchorCode)
        anchorTitle = text("", 19f, Color.WHITE); top.addView(anchorTitle, lp(top = 4))
        anchorHint = text("", 14f, 0xCCFFFFFF.toInt()); top.addView(anchorHint, lp(top = 4))
        anchorWarn = text("", 14f, RED); top.addView(anchorWarn, lp(top = 4))
        val modes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        modeMarker = button("علامة مطبوعة", PANEL2, Color.WHITE, 14f) { renderer.mode = AnchorMode.MARKER; renderer.resetFlow() }
        modeManual = button("تحديد يدوي", PANEL2, Color.WHITE, 14f) { renderer.mode = AnchorMode.MANUAL; renderer.resetFlow() }
        modes.addView(modeMarker, LinearLayout.LayoutParams(0, px(44), 1f).apply { marginEnd = px(6) })
        modes.addView(modeManual, LinearLayout.LayoutParams(0, px(44), 1f).apply { marginStart = px(6) })
        top.addView(modes, lp(top = 10))
        f.addView(top, FrameLayout.LayoutParams(px(360), -2, Gravity.TOP or Gravity.RIGHT).apply { setMargins(0, px(10), px(12), 0) })

        val ring = object : View(this) {
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; strokeWidth = 3 * dp; color = Color.WHITE }
            override fun onDraw(c: android.graphics.Canvas) { c.drawCircle(width / 2f, height / 2f, width / 2f - 4 * dp, p) }
        }
        f.addView(ring, FrameLayout.LayoutParams(px(46), px(46), Gravity.CENTER))

        val bottom = card()
        markerBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; progressTintList = android.content.res.ColorStateList.valueOf(LIME)
        }
        bottom.addView(markerBar, lp(h = 16))
        yawBar = SeekBar(this).apply {
            max = 360; progress = 180
            thumbTintList = android.content.res.ColorStateList.valueOf(YELLOW)
            progressTintList = android.content.res.ColorStateList.valueOf(YELLOW)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, v: Int, u: Boolean) { renderer.yawOffset = (v - 180).toFloat() }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        bottom.addView(yawBar, lp(h = 44))
        placeBtn = button("ضع النقطة هنا", YELLOW, INK) { renderer.placeRequested = true; yawBar.progress = 180 }
        bottom.addView(placeBtn, lp(h = 56, top = 6))
        confirmBtn = button("تثبيت المكان", LIME, INK) { renderer.confirmRequested = true }
        bottom.addView(confirmBtn, lp(h = 56, top = 6))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        redoBtn = button("إعادة", PANEL2, Color.WHITE, 14f) { renderer.resetFlow(); yawBar.progress = 180 }
        row.addView(button("خروج", RED, Color.WHITE, 14f) { leaveRoom() }, LinearLayout.LayoutParams(0, px(44), 1f).apply { marginEnd = px(6) })
        row.addView(redoBtn, LinearLayout.LayoutParams(0, px(44), 1f).apply { marginStart = px(6) })
        bottom.addView(row, lp(top = 8))
        f.addView(bottom, FrameLayout.LayoutParams(px(320), -2, Gravity.BOTTOM or Gravity.LEFT).apply { setMargins(px(12), 0, 0, px(10)) })
        return f
    }

    private fun buildLobby(): View {
        val f = FrameLayout(this)
        val c = card()
        lobbyTitle = text("", 20f, YELLOW); c.addView(lobbyTitle)
        lobbyInfo = text("", 13f, 0xCCFFFFFF.toInt()); c.addView(lobbyInfo, lp(top = 2))
        fun pair(a: Button, b: Button): View = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(a, LinearLayout.LayoutParams(0, px(42), 1f).apply { marginEnd = px(5) })
            addView(b, LinearLayout.LayoutParams(0, px(42), 1f).apply { marginStart = px(5) })
        }
        modeFfa = button("ضد الكل", PANEL2, Color.WHITE, 14f) { game?.let { it.hostSetModes(false, it.floorWeapons) } }
        modeTeams = button("فريقين", PANEL2, Color.WHITE, 14f) { game?.let { it.hostSetModes(true, it.floorWeapons) } }
        matchRow = pair(modeFfa, modeTeams); c.addView(matchRow, lp(top = 8))
        wOwn = button("سلاحك معك", PANEL2, Color.WHITE, 14f) { game?.let { it.hostSetModes(it.teamsMode, false) } }
        wFloor = button("الأسلحة على الأرض", PANEL2, Color.WHITE, 14f) { game?.let { it.hostSetModes(it.teamsMode, true) } }
        weaponRow = pair(wOwn, wFloor); c.addView(weaponRow, lp(top = 6))
        val br = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        br.addView(button("−", PANEL2, Color.WHITE, 20f) { game?.let { it.botCount = (it.botCount - 1).coerceAtLeast(1); prefs.edit().putInt("bots", it.botCount).apply() } }, LinearLayout.LayoutParams(px(52), px(42)))
        botText = text("", 15f, Color.WHITE); br.addView(botText, LinearLayout.LayoutParams(0, -2, 1f))
        br.addView(button("+", PANEL2, Color.WHITE, 20f) { game?.let { it.botCount = (it.botCount + 1).coerceAtMost(8); prefs.edit().putInt("bots", it.botCount).apply() } }, LinearLayout.LayoutParams(px(52), px(42)))
        botRow = br; c.addView(botRow, lp(top = 6))
        enemyZ = button("الخصوم: زومبي", PANEL2, Color.WHITE, 14f) { game?.zombies = true }
        enemyP = button("الخصوم: ناس مسلحين", PANEL2, Color.WHITE, 14f) { game?.zombies = false }
        enemyRow = pair(enemyZ, enemyP); c.addView(enemyRow, lp(top = 6))
        shopBtn = button("ضع متجر الحايط حيث تأشر", GOLD, INK, 14f) { renderer.placeShopRequested = true }
        teamBtn = button("بدّل فريقي", PANEL2, Color.WHITE, 14f) { game?.switchTeam() }
        c.addView(pair(shopBtn, button("اختيار السلاح", PANEL2, Color.WHITE, 14f) { showPicker() }), lp(top = 6))
        c.addView(teamBtn, lp(h = 42, top = 6))
        lobbyList = column(0); c.addView(lobbyList, lp(top = 6))
        startBtn = button("ابدأ الجولة (3 دقائق)", LIME, INK) { game?.hostStartRound() }
        c.addView(startBtn, lp(h = 54, top = 8))
        lobbyWait = text("بانتظار المضيف يبدأ الجولة...", 16f, CYAN); c.addView(lobbyWait, lp(top = 8))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button("خروج", RED, Color.WHITE, 14f) { leaveRoom() }, LinearLayout.LayoutParams(0, px(42), 1f).apply { marginEnd = px(6) })
        row.addView(button("إعادة تثبيت المكان", PANEL2, Color.WHITE, 14f) { renderer.reanchorRequested = true }, LinearLayout.LayoutParams(0, px(42), 1f).apply { marginStart = px(6) })
        c.addView(row, lp(top = 8))
        val sv = ScrollView(this).apply { isFillViewport = false }
        sv.addView(c)
        f.addView(sv, FrameLayout.LayoutParams(px(400), -1, Gravity.RIGHT).apply { setMargins(0, px(10), px(12), px(10)) })
        return f
    }

    private fun buildPicker(): View {
        val sv = ScrollView(this).apply { setBackgroundColor(0xF005061A.toInt()); isFillViewport = true; isClickable = true }
        val col = column(px(22))
        col.addView(text("اختيار السلاح", 30f, GOLD))
        col.addView(text("كل الأسلحة نفس الضرر — اختار اللي يعجبك", 14f, 0xCCFFFFFF.toInt()), lp(top = 4))
        val eraColors = intArrayOf(0xFFD9A55B.toInt(), YELLOW, CYAN)
        for (era in 0..2) {
            col.addView(text("أسلحة ${Weapons.ERAS[era]}", 18f, eraColors[era]).apply { gravity = Gravity.START }, lp(top = 18))
            for (w in Weapons.ALL.filter { it.era == era }) {
                val b = button(w.name, PANEL2, Color.WHITE, 16f) {
                    prefs.edit().putInt("weapon", w.id).apply()
                    game?.chooseWeapon(w.id)
                    refreshPicker()
                }
                b.tag = w.id
                weaponBtns.add(b)
                col.addView(b, lp(h = 50, top = 6))
            }
        }
        col.addView(button("تم", LIME, INK) { picker.visibility = View.GONE }, lp(h = 54, top = 20))
        sv.addView(FrameLayout(this).apply { addView(col, FrameLayout.LayoutParams(px(480), -2, Gravity.CENTER_HORIZONTAL)) }, ViewGroup.LayoutParams(-1, -2))
        return sv
    }

    private fun showPicker() { refreshPicker(); picker.visibility = View.VISIBLE }

    private fun refreshPicker() {
        val sel = prefs.getInt("weapon", 4)
        for (b in weaponBtns) styleToggle(b, b.tag == sel)
    }

    private fun buildShopPanel(): View {
        val c = card(px(10))
        c.addView(text("متجر الحايط", 15f, YELLOW))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun item(label: String, kind: Int, bg: Int, fg: Int) =
            row.addView(button(label, bg, fg, 13f) { game?.buy(kind) }, LinearLayout.LayoutParams(0, px(48), 1f).apply { setMargins(px(3), 0, px(3), 0) })
        item("ذخيرة +${Rules.AMMO_PACK}\n${Rules.PRICE_AMMO}", 0, YELLOW, INK)
        item("درع +${Rules.ARMOR_PACK}\n${Rules.PRICE_ARMOR}", 1, 0xFF2E9BFF.toInt(), Color.WHITE)
        item("صحة كاملة\n${Rules.PRICE_HEAL}", 2, LIME, INK)
        c.addView(row, lp(top = 4))
        return c
    }

    private fun buildHud(): View {
        val f = FrameLayout(this)
        // الصحة (يمين فوق لأن الواجهة عربية)
        val hp = card(px(12))
        val hpRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        hpRow.addView(text("الصحة", 13f, 0xBBFFFFFF.toInt()))
        hpText = text("100", 18f, Color.WHITE); hpRow.addView(hpText, LinearLayout.LayoutParams(0, -2, 1f))
        hp.addView(hpRow)
        hpBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = Rules.MAX_HP; progress = Rules.MAX_HP }
        hp.addView(hpBar, lp(h = 14, top = 4))
        scoreText = text("", 11f, YELLOW); hp.addView(scoreText, lp(top = 4))
        walletText = text("", 11f, CYAN); hp.addView(walletText, lp(top = 2))
        f.addView(hp, FrameLayout.LayoutParams(px(126), -2, Gravity.TOP or Gravity.START).apply { setMargins(px(12), px(14), px(12), 0) })

        // الوقت
        val tc = card(px(8))
        timerText = text("3:00", 26f, Color.WHITE); tc.addView(timerText)
        roomSmall = text("", 11f, 0x99FFFFFF.toInt()); tc.addView(roomSmall)
        f.addView(tc, FrameLayout.LayoutParams(px(94), -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = px(14) })

        // الرادار
        f.addView(MiniMapView(this) { game }, FrameLayout.LayoutParams(px(112), px(112), Gravity.TOP or Gravity.END).apply { setMargins(px(12), px(14), px(12), 0) })

        practice = text("وضع التدريب — بدون ضرر", 15f, CYAN).apply { setShadowLayer(8f, 0f, 0f, INK) }
        f.addView(practice, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER).apply { topMargin = px(90) })

        // ——— تحكم مثل ألعاب القتال (الشاشة أفقية) ———
        // يسار: جويستك الحركة
        val joy = JoystickView(this) { x, y -> game?.let { it.joyX = x; it.joyY = y } }
        f.addView(joy, FrameLayout.LayoutParams(px(150), px(150), Gravity.BOTTOM or Gravity.LEFT).apply { setMargins(px(22), 0, 0, px(18)) })

        // يمين: رمي + تعبئة + تفادي + الذخيرة
        fireBtn = circleButton("رمي", MAGENTA, Color.WHITE, 120, 24f) { renderer.fireRequested = true }
        f.addView(fireBtn, FrameLayout.LayoutParams(px(120), px(120), Gravity.BOTTOM or Gravity.RIGHT).apply { setMargins(0, 0, px(22), px(18)) })
        val reloadBtn = circleButton("تعبئة", PANEL2, Color.WHITE, 72, 14f) { game?.startReload() }
        f.addView(reloadBtn, FrameLayout.LayoutParams(px(72), px(72), Gravity.BOTTOM or Gravity.RIGHT).apply { setMargins(0, 0, px(152), px(14)) })
        val dashBtn = circleButton("تفادي", 0xFF2E9BFF.toInt(), Color.WHITE, 72, 14f) { game?.dashRequested = true }
        f.addView(dashBtn, FrameLayout.LayoutParams(px(72), px(72), Gravity.BOTTOM or Gravity.RIGHT).apply { setMargins(0, 0, px(128), px(96)) })
        val ammo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        weaponName = text("", 13f, GOLD).apply { setShadowLayer(8f, 0f, 0f, INK) }
        ammoText = text("12/12", 24f, Color.WHITE).apply { setShadowLayer(8f, 0f, 0f, INK) }
        ammo.addView(weaponName); ammo.addView(ammoText)
        reloadBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; progressTintList = android.content.res.ColorStateList.valueOf(YELLOW)
        }
        ammo.addView(reloadBar, LinearLayout.LayoutParams(px(96), px(8)))
        f.addView(ammo, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.RIGHT).apply { setMargins(0, 0, px(22), px(146)) })

        countdown = text("", 120f, YELLOW).apply { setShadowLayer(20f, 0f, 0f, INK) }
        f.addView(countdown, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        val d = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setBackgroundColor(0x7359000D) }
        d.addView(text("تم إقصاؤك!", 40f, Color.WHITE))
        deathSub = text("", 22f, YELLOW); d.addView(deathSub)
        death = d
        f.addView(d, match())
        return f
    }

    private fun buildEnded(): View {
        val sv = ScrollView(this).apply { setBackgroundColor(0xBF05061A.toInt()); isFillViewport = true }
        val c = card()
        c.addView(text("انتهت الجولة!", 34f, CYAN))
        winner = text("", 22f, YELLOW); c.addView(winner, lp(top = 4))
        scoreTable = column(0); c.addView(scoreTable, lp(top = 12))
        againBtn = button("جولة جديدة", LIME, INK) { game?.hostStartRound() }; c.addView(againBtn, lp(h = 56, top = 12))
        backLobbyBtn = button("رجوع للوبي", PANEL2, Color.WHITE) { game?.hostBackToLobby() }; c.addView(backLobbyBtn, lp(h = 50, top = 8))
        endWait = text("بانتظار المضيف...", 16f, CYAN); c.addView(endWait, lp(top = 8))
        c.addView(button("خروج من الغرفة", RED, Color.WHITE, 15f) { leaveRoom() }, lp(h = 48, top = 10))
        val wrap = FrameLayout(this)
        wrap.addView(c, FrameLayout.LayoutParams(px(540), -2, Gravity.CENTER).apply { setMargins(px(14), px(16), px(14), px(16)) })
        sv.addView(wrap, ViewGroup.LayoutParams(-1, -1))
        return sv
    }

    private fun buildAbout(): View {
        val f = FrameLayout(this).apply { setBackgroundColor(0xCC000000.toInt()); isClickable = true }
        val c = card(px(26))
        c.addView(text("حول", 32f, GOLD))
        c.addView(text("ليزر IBRA — IBRA LASER TAG AR", 16f, Color.WHITE), lp(top = 6))
        c.addView(text("برمجة وتطوير ابراهيم الخزرجي", 20f, YELLOW), lp(top = 10))
        c.addView(button("موقع تطبيقاتي", GOLD, INK) { openUrl(SITE) }, lp(h = 54, top = 18))
        c.addView(button("تيليجرام ibraprogram", CYAN, INK) { openUrl(TELEGRAM) }, lp(h = 54, top = 10))
        c.addView(button("تيك توك ibraprogram", MAGENTA, Color.WHITE) { openUrl(TIKTOK) }, lp(h = 54, top = 10))
        c.addView(text("v" + (try { packageManager.getPackageInfo(packageName, 0).versionName } catch (_: Exception) { "" }), 12f, 0x88FFFFFF.toInt()), lp(top = 12))
        c.addView(button("إغلاق", PANEL2, Color.WHITE) { about.visibility = View.GONE }, lp(h = 50, top = 10))
        f.addView(c, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER).apply { setMargins(px(22), 0, px(22), 0) })
        return f
    }

    // ———————————————————————————— أدوات الواجهة

    private fun px(v: Int) = (v * dp).toInt()
    private fun match() = FrameLayout.LayoutParams(-1, -1)
    private fun lp(h: Int = -2, top: Int = 0) = LinearLayout.LayoutParams(-1, if (h > 0) px(h) else h).apply { topMargin = px(top) }

    private fun text(s: String, size: Float, color: Int) = TextView(this).apply {
        text = s; setTextSize(TypedValue.COMPLEX_UNIT_SP, size); setTextColor(color)
        typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
    }

    private fun column(pad: Int) = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }

    private fun card(pad: Int = px(16)) = column(pad).apply {
        background = GradientDrawable().apply { setColor(PANEL); cornerRadius = 22 * dp; setStroke(px(1), 0x3326D9FF) }
        isClickable = true
    }

    private fun round(color: Int, radius: Float) = GradientDrawable().apply { setColor(color); cornerRadius = radius }

    private fun button(label: String, bg: Int, fg: Int, size: Float = 18f, onClick: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; setTextColor(fg); setTextSize(TypedValue.COMPLEX_UNIT_SP, size); typeface = Typeface.DEFAULT_BOLD
        background = round(bg, 18 * dp); stateListAnimator = null
        setOnClickListener { sfx?.play(Sfx.Kind.CLICK); onClick() }
    }

    private fun circleButton(label: String, bg: Int, fg: Int, sizeDp: Int, textSp: Float, onClick: () -> Unit) =
        button(label, bg, fg, textSp, onClick).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(bg); setStroke(px(3), 0x55FFFFFF) }
            elevation = 8 * dp
        }

    private fun styleToggle(b: Button, on: Boolean) {
        b.background = round(if (on) YELLOW else PANEL2, 18 * dp)
        b.setTextColor(if (on) INK else Color.WHITE)
    }

    private fun input(hint: String, type: Int, max: Int) = EditText(this).apply {
        this.hint = hint; inputType = type; filters = arrayOf(InputFilter.LengthFilter(max))
        setTextColor(Color.WHITE); setHintTextColor(0x55FFFFFF); gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f); typeface = Typeface.DEFAULT_BOLD
        background = round(PANEL2, 18 * dp); setSingleLine()
    }

    private fun scoreRow(a: String, b: String, c: String, d: String, color: Int, header: Boolean): View {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(px(10), px(8), px(10), px(8))
            if (!header) background = round(0x14FFFFFF, 12 * dp)
        }
        val sz = if (header) 12f else 16f
        r.addView(text(a, sz, color).apply { gravity = Gravity.START }, LinearLayout.LayoutParams(0, -2, 2.2f))
        for (s in listOf(b, c, d)) r.addView(text(s, sz, color), LinearLayout.LayoutParams(0, -2, 1f))
        return r.also { it.layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(4) } }
    }

    private fun toast(msg: String, color: Int = Color.WHITE) {
        val t = text(msg, 18f, color).apply { setShadowLayer(10f, 0f, 0f, INK); setPadding(px(10), px(3), px(10), px(3)) }
        toastBox.addView(t, 0)
        while (toastBox.childCount > 4) toastBox.removeViewAt(toastBox.childCount - 1)
        t.animate().alpha(0f).setStartDelay(2000).setDuration(500).withEndAction { toastBox.removeView(t) }.start()
    }

    private fun flashHurt() {
        hurt.animate().cancel()
        hurt.alpha = 0.4f
        hurt.animate().alpha(0f).setDuration(500).start()
    }

    private fun vibrate(ms: Long) {
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            else @Suppress("DEPRECATION") v.vibrate(ms)
        } catch (_: Exception) {}
    }

    private fun openUrl(url: String) { try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {} }
}
