package com.solin.touchmacro

import android.app.AlertDialog
import android.app.Service
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.text.InputType
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

class FloatingService : Service() {
    private lateinit var wm: WindowManager
    private var panel: View? = null
    private var modeBtn: Button? = null
    private var pkg = ""
    private var land = false
    private var play = false
    private var d = 1f
    private var btns = mutableListOf<Btn>()
    private val shown = mutableListOf<View>()
    private val live = HashSet<Int>()
    private val names = arrayOf("Key", "Multiply (10x)", "Swipe", "Order", "Macro")
    private val short = arrayOf("K", "10x", "S", "O", "M")
    private val base = LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_NO_LIMITS or
        LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_NOT_TOUCH_MODAL

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        d = resources.displayMetrics.density
        land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        Engine.bind(applicationContext)
        buildPanel()
    }

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        i?.getStringExtra("pkg")?.let { openProfile(it) }
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        val nl = c.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (nl != land && pkg.isNotEmpty()) {
            save(); land = nl
            btns = Store.load(this, pkg, land)
            rebuild()
        }
    }

    private fun save() { if (pkg.isNotEmpty()) Store.save(this, pkg, land, btns) }

    private fun openProfile(p: String) {
        save(); Engine.call { it.stopAll() }; live.clear()
        pkg = p
        land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        btns = Store.load(this, p, land)
        play = false
        modeBtn?.text = "Mode: EDIT"
        rebuild()
    }

    // ---------- window ----------
    private fun lp(w: Int, h: Int, flags: Int) = LayoutParams(
        w, h, LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= 28)
            layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }

    private fun center(p: LayoutParams) = intArrayOf(p.x + p.width / 2, p.y + p.height / 2)

    private fun bubble(label: String, argb: Int, dp: Int, cx: Int, cy: Int, touch: Boolean): Pair<Bubble, LayoutParams> {
        val s = (dp * d).toInt()
        val v = Bubble(this, label, argb)
        val p = lp(s, s, if (touch) base else base or LayoutParams.FLAG_NOT_TOUCHABLE)
        p.x = cx - s / 2; p.y = cy - s / 2
        wm.addView(v, p); shown.add(v)
        return v to p
    }

    private fun drag(h: View, t: View, p: LayoutParams, onMove: (Int, Int) -> Unit, onTap: (() -> Unit)? = null) {
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
        h.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = p.x; oy = p.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - sx).toInt(); val dy = (e.rawY - sy).toInt()
                    if (abs(dx) > 12 || abs(dy) > 12) moved = true
                    if (moved) {
                        p.x = ox + dx; p.y = oy + dy
                        wm.updateViewLayout(t, p)
                        val c = center(p); onMove(c[0], c[1])
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved) onTap?.invoke()
            }
            true
        }
    }

    // ---------- gambar ulang semua tombol ----------
    private fun rebuild() {
        shown.forEach { try { wm.removeView(it) } catch (e: Exception) { } }
        shown.clear()
        btns.forEachIndexed { i, b ->
            val slot = i % 32
            b.pts.forEachIndexed { j, q ->
                val lab = when (b.type) { 2 -> if (j == 0) "A" else "B"; 3 -> "${j + 1}"; else -> "T" }
                val (mv, mp) = bubble(lab, 0xCC2196F3.toInt(), 30, q[0], q[1], !play)
                if (!play) drag(mv, mv, mp, { x, y -> q[0] = x; q[1] = y })
            }
            val (tv, tp) = bubble(short[b.type], 0xCCFF9800.toInt(), 56, b.tx, b.ty, true)
            if (play) {
                tv.alpha = 0.75f
                tv.setOnTouchListener { v, e ->
                    when (e.actionMasked) {
                        MotionEvent.ACTION_DOWN -> { v.alpha = 1f; press(b, slot) }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { v.alpha = 0.75f; release(b, slot) }
                    }
                    true
                }
            } else {
                drag(tv, tv, tp, { x, y -> b.tx = x; b.ty = y }, { settings(b) })
            }
        }
    }

    // ---------- logika tombol ----------
    private fun press(b: Btn, s: Int) {
        if (Engine.svc == null) {
            Toast.makeText(this, "Mesin sentuh belum siap", Toast.LENGTH_SHORT).show()
            return
        }
        if (b.type == 0) {
            val q = b.pts.firstOrNull() ?: return
            Engine.call { it.down(s, q[0].toFloat(), q[1].toFloat()) }
            return
        }
        if (b.toggle) {
            if (live.remove(s)) Engine.call { it.stop(s) } else { live.add(s); start(b, s) }
        } else start(b, s)
    }

    private fun release(b: Btn, s: Int) {
        if (b.type == 0) Engine.call { it.up(s) }
        else if (b.hold && !b.toggle) Engine.call { it.stop(s) }
    }

    private fun start(b: Btn, s: Int) {
        val loop = if (b.hold || b.toggle) 0 else 1
        val p = b.pts
        when (b.type) {
            1 -> {
                val q = p.firstOrNull() ?: return
                val x = q[0].toFloat(); val y = q[1].toFloat()
                if (loop == 0) Engine.call { it.startTurbo(s, x, y, b.interval, b.dur, b.jitter) }
                else Engine.call { it.runSteps(s, floatArrayOf(x, y, -1f, -1f, b.dur, 0f), 1, b.jitter) }
            }
            2 -> if (p.size >= 2) {
                val data = floatArrayOf(
                    p[0][0].toFloat(), p[0][1].toFloat(), p[1][0].toFloat(), p[1][1].toFloat(), b.dur, b.interval
                )
                Engine.call { it.runSteps(s, data, loop, 0) }
            }
            3 -> if (p.isNotEmpty()) {
                val data = FloatArray(p.size * 6)
                p.forEachIndexed { k, q ->
                    data[k * 6] = q[0].toFloat(); data[k * 6 + 1] = q[1].toFloat()
                    data[k * 6 + 2] = -1f; data[k * 6 + 3] = -1f
                    data[k * 6 + 4] = b.dur; data[k * 6 + 5] = b.interval
                }
                Engine.call { it.runSteps(s, data, loop, b.jitter) }
            }
            4 -> {
                val data = parse(b.script, b.dur)
                if (data.isNotEmpty()) Engine.call { it.runSteps(s, data, loop, b.jitter) }
            }
        }
    }

    // Skrip: "x,y,delay" = ketuk | "x1,y1,x2,y2,durasi,delay" = geser | "wait,ms" = tunggu
    private fun parse(text: String, hold: Float): FloatArray {
        val out = ArrayList<Float>()
        for (line in text.lines()) {
            val n = line.trim().lowercase().split(",").map { it.trim() }
            val f = n.map { it.toFloatOrNull() }
            when {
                n[0] == "wait" && f.getOrNull(1) != null ->
                    out.addAll(listOf(-1f, -1f, -1f, -1f, 0f, f[1]!!))
                n.size == 3 && f.all { it != null } ->
                    out.addAll(listOf(f[0]!!, f[1]!!, -1f, -1f, hold, f[2]!!))
                n.size == 6 && f.all { it != null } ->
                    out.addAll(f.map { it!! })
            }
        }
        return out.toFloatArray()
    }

    // ---------- dialog ----------
    private fun ctxT() = ContextThemeWrapper(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)

    private fun show(b: AlertDialog.Builder) {
        val dlg = b.create()
        dlg.window?.setType(LayoutParams.TYPE_APPLICATION_OVERLAY)
        dlg.show()
    }

    private fun fmt(f: Float) = if (f % 1f == 0f) f.toInt().toString() else f.toString()

    private fun addMenu() {
        show(AlertDialog.Builder(ctxT()).setTitle("Tambah tombol").setItems(names) { _, w -> add(w) })
    }

    private fun add(type: Int) {
        val dm = resources.displayMetrics
        val n = btns.size
        val step = (70 * d).toInt()
        val cx = dm.widthPixels / 4 + (n % 6) * step
        val cy = dm.heightPixels / 2 + (n % 6) * step
        val off = (110 * d).toInt()
        val b = Btn(type, cx, cy)
        when (type) {
            0, 1 -> b.pts.add(intArrayOf(cx + off, cy))
            2 -> { b.pts.add(intArrayOf(cx + off, cy)); b.pts.add(intArrayOf(cx + off, cy - off)) }
            3 -> { b.pts.add(intArrayOf(cx + off, cy)); b.pts.add(intArrayOf(cx + off, cy + off)) }
        }
        when (type) {
            2 -> { b.hold = false; b.dur = 300f; b.interval = 100f }
            3 -> { b.hold = false; b.dur = 30f; b.interval = 100f }
            4 -> { b.hold = false; b.script = "700,900,100\nwait,200\n300,900,700,900,200,100" }
        }
        btns.add(b); rebuild(); save()
    }

    private fun settings(b: Btn) {
        val c = ctxT()
        val box = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 24, 48, 0) }
        fun check(t: String, v: Boolean) = CheckBox(c).apply { text = t; isChecked = v; box.addView(this) }
        fun field(t: String, v: String, num: Boolean = true): EditText {
            box.addView(TextView(c).apply { text = t })
            return EditText(c).apply {
                setText(v)
                if (num) inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                box.addView(this)
            }
        }
        var hold: CheckBox? = null; var tog: CheckBox? = null
        var iv: EditText? = null; var du: EditText? = null
        var ji: EditText? = null; var sc: EditText? = null
        if (b.type != 0) {
            hold = check("Ketuk terus selama ditekan", b.hold)
            tog = check("Tekan mulai, tekan lagi berhenti", b.toggle)
            iv = field("Jeda (ms, 0 = tanpa batas)", fmt(b.interval))
            du = field(if (b.type == 2) "Durasi geser (ms)" else "Durasi sentuh (ms, 0 = tanpa batas)", fmt(b.dur))
            ji = field("Posisi acak (px)", b.jitter.toString())
        }
        if (b.type == 4) sc = field("Skrip", b.script, false).apply { minLines = 4 }

        val bd = AlertDialog.Builder(c)
            .setTitle("${names[b.type]} #${btns.indexOf(b) + 1}")
            .setView(ScrollView(c).apply { addView(box) })
            .setPositiveButton("Simpan") { _, _ ->
                hold?.let { b.hold = it.isChecked }
                tog?.let { b.toggle = it.isChecked }
                iv?.let { b.interval = it.text.toString().toFloatOrNull() ?: b.interval }
                du?.let { b.dur = it.text.toString().toFloatOrNull() ?: b.dur }
                ji?.let { b.jitter = it.text.toString().toFloatOrNull()?.toInt() ?: 0 }
                sc?.let { b.script = it.text.toString() }
                save()
            }
            .setNegativeButton("Hapus") { _, _ -> btns.remove(b); rebuild(); save() }
        if (b.type == 3) bd.setNeutralButton("+ Titik") { _, _ ->
            val l = b.pts.lastOrNull() ?: intArrayOf(b.tx, b.ty)
            b.pts.add(intArrayOf(l[0], l[1] + (60 * d).toInt()))
            rebuild(); save()
        }
        show(bd)
    }

    // ---------- panel ----------
    private fun togglePlay() {
        if (!play && Engine.svc == null) {
            Toast.makeText(this, "Mesin sentuh belum siap, coba lagi sebentar", Toast.LENGTH_SHORT).show()
            return
        }
        play = !play
        if (!play) { Engine.call { it.stopAll() }; live.clear() }
        save(); rebuild()
        modeBtn?.text = if (play) "Mode: MAIN" else "Mode: EDIT"
    }

    private fun buildPanel() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xCC222222.toInt())
            setPadding(8, 8, 8, 8)
        }
        val h = TextView(this).apply {
            text = "SOLIN TOUCH ::"
            setTextColor(Color.parseColor("#FFC107"))
            gravity = Gravity.CENTER
            setPadding(16, 12, 16, 12)
        }
        fun btn(t: String, f: () -> Unit) = Button(this).apply {
            text = t; textSize = 12f; isAllCaps = false
            setOnClickListener { f() }
        }
        modeBtn = btn("Mode: EDIT") { togglePlay() }
        listOf(
            h,
            btn("+ Tombol") { if (!play) addMenu() },
            modeBtn!!,
            btn("Hapus semua") { if (!play) { btns.clear(); rebuild(); save() } },
            btn("Tutup") { stopSelf() }
        ).forEach { box.addView(it) }

        val p = lp(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, base).apply { x = 10; y = 150 }
        drag(h, box, p, { _, _ -> })
        wm.addView(box, p)
        panel = box
    }

    override fun onDestroy() {
        Engine.call { it.stopAll() }
        save()
        shown.forEach { try { wm.removeView(it) } catch (e: Exception) { } }
        panel?.let { try { wm.removeView(it) } catch (e: Exception) { } }
        Engine.unbind()
        super.onDestroy()
    }
}
