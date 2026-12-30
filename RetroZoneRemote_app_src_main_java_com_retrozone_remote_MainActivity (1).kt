package com.retrozone.remote

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.*
import android.widget.*
import kotlin.math.abs
import kotlin.math.hypot

private val BG = Color.parseColor("#17132F")
private val KEY = Color.parseColor("#2F2963")
private val MOD = Color.parseColor("#463B8C")
private val AMBER = Color.parseColor("#FFB545")
private val TEAL = Color.parseColor("#48D6C8")
private val CREAM = Color.parseColor("#FFF3D6")

@SuppressLint("ClickableViewAccessibility", "MissingPermission", "SetTextI18n")
class MainActivity : Activity() {
    private var link: Link? = null
    private var buttons = 0
    private lateinit var state: TextView
    private lateinit var keyboard: View
    private lateinit var mouse: View
    private val latched = mutableMapOf<Int, View>()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 31) requestPermissions(arrayOf(
            Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE), 1)
        val root = box(true).apply { setBackgroundColor(BG); setPadding(8, 4, 8, 8) }
        val bar = box(false)
        state = TextView(this).apply { text = "Belum terhubung"; setTextColor(TEAL); gravity = Gravity.CENTER_VERTICAL }
        bar.add(TextView(this).apply {
            text = "RetroZone Remote"; textSize = 18f; setTextColor(AMBER)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD); gravity = Gravity.CENTER_VERTICAL
        }, 3f)
        bar.add(state, 3f)
        bar.add(button("Bluetooth") { bluetooth() }, 1.4f)
        bar.add(button("SSH") { ssh() }, 1f)
        bar.add(button("Keyboard / Mouse") {
            val showMouse = mouse.visibility != View.VISIBLE
            mouse.visibility = if (showMouse) View.VISIBLE else View.GONE
            keyboard.visibility = if (showMouse) View.GONE else View.VISIBLE
        }, 2f)
        root.addView(bar, LinearLayout.LayoutParams(-1, (44 * resources.displayMetrics.density).toInt()))
        keyboard = buildKeyboard()
        mouse = buildMouse().apply { visibility = View.GONE }
        root.addView(keyboard, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(mouse, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun box(vertical: Boolean) = LinearLayout(this).apply {
        orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
    }
    private fun LinearLayout.add(v: View, weight: Float) {
        val p = if (orientation == LinearLayout.VERTICAL) LinearLayout.LayoutParams(-1, 0, weight)
            else LinearLayout.LayoutParams(0, -1, weight)
        p.setMargins(3, 3, 3, 3); addView(v, p)
    }
    private fun shape(c: Int) = GradientDrawable().apply { setColor(c); cornerRadius = 14f }
    private fun cap(label: String, c: Int) = TextView(this).apply {
        text = label; gravity = Gravity.CENTER; setTextColor(CREAM); textSize = 13f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD); background = shape(c)
    }
    private fun button(label: String, action: () -> Unit) = cap(label, MOD).apply { setOnClickListener { action() } }

    /** tekan saat jari menyentuh, lepas saat diangkat */
    private fun hold(v: View, color: Int, change: (Boolean) -> Unit) = v.setOnTouchListener { _, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                v.background = shape(AMBER); v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); change(true)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { v.background = shape(color); change(false) }
        }
        true
    }

    private fun buildKeyboard(): View {
        // label:kodeHID[:lebar]
        val rows = listOf(
            "Esc:41 F1:58 F2:59 F3:60 F4:61 F5:62 F6:63 F7:64 F8:65 F9:66 F10:67 F11:68 F12:69 PrtSc:70 Del:76",
            "`~:53 1!:30 2@:31 3#:32 4\$:33 5%:34 6^:35 7&:36 8*:37 9(:38 0):39 -_:45 =+:46 Backspace:42:2 Home:74",
            "Tab:43:1.5 Q:20 W:26 E:8 R:21 T:23 Y:28 U:24 I:12 O:18 P:19 [{:47 ]}:48 \\|:49:1.5 End:77",
            "Caps:57:1.8 A:4 S:22 D:7 F:9 G:10 H:11 J:13 K:14 L:15 ;|:51 '\":52 Enter:40:2.2 PgUp:75",
            "Shift:225:2.3 Z:29 X:27 C:6 V:25 B:5 N:17 M:16 ,<:54 .>:55 /?:56 Shift:229:1.7 ↑:82 PgDn:78",
            "Ctrl:224:1.4 Win:227:1.2 Alt:226:1.2 Spasi:44:6 AltGr:230 Ins:73 Ctrl:228 ←:80 ↓:81 →:79")
        val kb = box(true)
        for (row in rows) {
            val line = box(false)
            for (spec in row.split(" ")) {
                val p = spec.split(":").toMutableList()
                // tombol ";:" ditulis ";|" agar tidak bentrok dengan pemisah
                val label = if (p[0] == ";|") ";:" else p[0]
                val code = p[1].toInt()
                val color = if (label.length > 2) MOD else KEY
                val v = cap(label, color)
                if (code >= 224) v.setOnClickListener {
                    // modifier: ketuk untuk mengunci, lepas otomatis setelah tombol berikutnya
                    if (latched.remove(code) != null) { link?.key(code, false); v.background = shape(color) }
                    else { latched[code] = v; link?.key(code, true); v.background = shape(TEAL) }
                } else hold(v, color) { down ->
                    link?.key(code, down)
                    if (!down) releaseModifiers()
                }
                line.add(v, p.getOrNull(2)?.toFloat() ?: 1f)
            }
            kb.addView(line, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        return kb
    }

    private fun releaseModifiers() {
        latched.forEach { (code, v) -> link?.key(code, false); v.background = shape(MOD) }
        latched.clear()
    }

    private fun move(dx: Int, dy: Int, wheel: Int = 0) { link?.mouse(buttons, dx, dy, wheel) }
    private fun press(bit: Int, down: Boolean) {
        buttons = if (down) buttons or bit else buttons and bit.inv(); move(0, 0)
    }
    private fun click(bit: Int) { press(bit, true); window.decorView.postDelayed({ press(bit, false) }, 30) }

    private fun buildMouse(): View {
        val pad = cap("Geser: gerakkan kursor\nKetuk: klik kiri, dua jari: klik kanan\nGeser dua jari: scroll", KEY)
        var x = 0f; var y = 0f; var sx = 0f; var sy = 0f
        var restX = 0f; var restY = 0f; var scroll = 0f
        var fingers = 0; var moved = false; var start = 0L
        pad.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    x = e.x; y = e.y; sx = x; sy = y; fingers = 1; moved = false; start = e.eventTime
                }
                MotionEvent.ACTION_POINTER_DOWN -> fingers = maxOf(fingers, e.pointerCount)
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.x - x; val dy = e.y - y
                    x = e.x; y = e.y
                    if (hypot(x - sx, y - sy) > 14) moved = true
                    if (e.pointerCount > 1) {
                        scroll += dy
                        val w = (scroll / 30).toInt()
                        if (w != 0) { scroll -= w * 30; moved = true; move(0, 0, w.coerceIn(-10, 10)) }
                    } else if (fingers == 1) {
                        val speed = 1f + minOf(abs(dx) + abs(dy), 40f) / 25f
                        restX += dx * speed; restY += dy * speed
                        val ix = restX.toInt().coerceIn(-127, 127); val iy = restY.toInt().coerceIn(-127, 127)
                        restX -= ix; restY -= iy
                        if (ix != 0 || iy != 0) move(ix, iy)
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved && e.eventTime - start < 250) click(if (fingers > 1) 2 else 1)
            }
            true
        }
        val keys = box(false)
        for ((label, bit) in listOf("Kiri" to 1, "Tengah" to 4, "Kanan" to 2)) {
            val v = cap(label, MOD)
            hold(v, MOD) { press(bit, it) }
            keys.add(v, if (bit == 4) 1f else 2f)
        }
        return box(true).apply { add(pad, 4f); add(keys, 1f) }
    }

    private fun use(make: () -> Link) { releaseModifiers(); link?.close(); buttons = 0; link = make() }
    private val report: (String) -> Unit = { s -> runOnUiThread { state.text = s } }

    private fun bluetooth() {
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            report("Izinkan akses Bluetooth di Pengaturan"); return
        }
        val bt = link as? BtLink ?: BtLink(this, report).also { n -> use { n } }
        val list = bt.paired()
        AlertDialog.Builder(this).setTitle("Pilih PC Batocera")
            .setItems(list.map { it.name ?: it.address }.toTypedArray()) { _, i -> bt.connect(list[i]) }
            .setPositiveButton("Buat HP terlihat") { _, _ ->
                startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE))
            }.show()
    }

    private fun ssh() {
        val prefs = getPreferences(MODE_PRIVATE)
        val form = box(true).apply { setPadding(40, 0, 40, 0) }
        fun field(hint: String, value: String) = EditText(this).apply {
            this.hint = hint; setText(value); setSingleLine(); form.addView(this)
        }
        val host = field("IP address, contoh 192.168.1.10", prefs.getString("host", "")!!)
        val user = field("User", prefs.getString("user", "root")!!)
        val pass = field("Password", prefs.getString("pass", "")!!).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this).setTitle("Login SSH Batocera").setView(form)
            .setNegativeButton("Batal", null)
            .setPositiveButton("Login") { _, _ ->
                val h = host.text.toString().trim(); val u = user.text.toString().trim()
                val p = pass.text.toString()
                if (h.isEmpty() || u.isEmpty() || p.isEmpty()) report("Isi IP address, user, dan password")
                else {
                    prefs.edit().putString("host", h).putString("user", u).putString("pass", p).apply()
                    report("Menghubungkan...")
                    use { SshLink(h, u, p, report) }
                }
            }.show()
    }

    override fun onResume() {
        super.onResume()
        (link as? BtLink)?.resume()
    }

    override fun onPause() {
        releaseModifiers(); buttons = 0; move(0, 0)
        super.onPause()
    }
    override fun onDestroy() { link?.close(); super.onDestroy() }
}
