package com.retrozone.remote

import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Context
import android.util.Base64
import com.jcraft.jsch.*
import java.util.concurrent.Executors

/** key memakai kode USB HID; buttons: 1 kiri, 2 kanan, 4 tengah */
interface Link {
    fun key(u: Int, down: Boolean)
    fun mouse(buttons: Int, dx: Int, dy: Int, wheel: Int)
    fun close()
}

@SuppressLint("MissingPermission")
class BtLink(ctx: Context, private val status: (String) -> Unit) : Link {
    private val adapter = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private var hid: BluetoothHidDevice? = null
    private var host: BluetoothDevice? = null
    @Volatile private var target: BluetoothDevice? = null
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val retry = Runnable { if (ready && host == null) target?.let { hid?.connect(it) } }
    private var register: () -> Unit = {}
    private var px = 0
    private var py = 0
    private var pw = 0
    private var held = 0
    private var queued = false
    private val flush = Runnable { sendMouse() }
    private fun later() { main.removeCallbacks(retry); main.postDelayed(retry, 2000) }
    private var ready = false
    private var mods = 0
    private val keys = LinkedHashSet<Int>()

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(d: BluetoothDevice?, registered: Boolean) {
            ready = registered
            if (registered) later() else { host = null; status("Bluetooth HID tidak aktif") }
        }
        override fun onConnectionStateChanged(d: BluetoothDevice, state: Int) {
            if (state == BluetoothProfile.STATE_CONNECTED) {
                host = d; target = d; main.removeCallbacks(retry); status("Bluetooth: ${d.name}")
            } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                host = null; mods = 0; main.post { keys.clear() }
                if (target != null) { status("Terputus, menyambung ulang..."); later() }
            }
        }
        // PC kadang meminta laporan; tanpa balasan, koneksi bisa diputus
        override fun onGetReport(d: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            hid?.replyReport(d, type, id, ByteArray(if (id.toInt() == 1) 8 else 4))
        }
        override fun onSetReport(d: BluetoothDevice, type: Byte, id: Byte, data: ByteArray) {
            hid?.reportError(d, BluetoothHidDevice.ERROR_RSP_SUCCESS)
        }
    }

    init {
        val descriptor = ("05010906A1018501050719E029E71500250175019508810295017508810195067508150025650507190029658100C0" +
            "05010902A10185020901A100050919012903150025019503750181029501750581010501093009310938" +
            "1581257F750895038106C0C0").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val sdp = BluetoothHidDeviceAppSdpSettings("RetroZone Remote", "Keyboard & mouse", "RetroZone",
            BluetoothHidDevice.SUBCLASS1_COMBO, descriptor)
        val ok = adapter?.getProfileProxy(ctx, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(p: Int, proxy: BluetoothProfile) {
                hid = proxy as BluetoothHidDevice
                val qos = BluetoothHidDeviceAppQosSettings(BluetoothHidDeviceAppQosSettings.SERVICE_BEST_EFFORT,
                    800, 9, 0, 11250, BluetoothHidDeviceAppQosSettings.MAX)
                val exec = Executors.newSingleThreadExecutor()
                register = { hid?.registerApp(sdp, null, qos, exec, callback) }
                register()
            }
            override fun onServiceDisconnected(p: Int) { hid = null; ready = false }
        }, BluetoothProfile.HID_DEVICE)
        if (ok != true) status("HP ini tidak mendukung Bluetooth HID")
    }

    fun paired(): List<BluetoothDevice> = adapter?.bondedDevices?.toList() ?: emptyList()
    fun connect(d: BluetoothDevice) { target = d; status("Menghubungkan..."); if (ready) hid?.connect(d) }
    fun resume() { if (!ready) register() else later() }

    override fun key(u: Int, down: Boolean) {
        if (u >= 224) { val bit = 1 shl (u - 224); mods = if (down) mods or bit else mods and bit.inv() }
        else if (down) keys.add(u) else keys.remove(u)
        val r = ByteArray(8)
        r[0] = mods.toByte()
        keys.take(6).forEachIndexed { i, k -> r[i + 2] = k.toByte() }
        host?.let { hid?.sendReport(it, 1, r) }
    }
    override fun mouse(buttons: Int, dx: Int, dy: Int, wheel: Int) {
        px += dx; py += dy; pw += wheel
        // klik dikirim langsung, gerakan digabung tiap 10 ms agar antrean tidak penuh
        if (buttons != held) { held = buttons; sendMouse() }
        else if (!queued) { queued = true; main.postDelayed(flush, 10) }
    }
    private fun sendMouse() {
        main.removeCallbacks(flush); queued = false
        val x = px.coerceIn(-127, 127); val y = py.coerceIn(-127, 127); val w = pw.coerceIn(-127, 127)
        px = 0; py = 0; pw = 0
        host?.let { hid?.sendReport(it, 2, byteArrayOf(held.toByte(), x.toByte(), y.toByte(), w.toByte())) }
    }
    override fun close() {
        target = null; main.removeCallbacks(retry); main.removeCallbacks(flush)
        host?.let { hid?.disconnect(it) }
        hid?.let { it.unregisterApp(); adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
    }
}

// Dijalankan di Batocera: membuat keyboard+mouse virtual lewat uinput
private val AGENT = """
import sys
from evdev import UInput, ecodes as e
C=[30,48,46,32,18,33,34,35,23,36,37,38,50,49,24,25,16,19,31,20,22,47,17,45,21,44,2,3,4,5,6,7,8,9,10,11,28,1,14,15,57,12,13,26,27,43,43,39,40,41,51,52,53,58,59,60,61,62,63,64,65,66,67,68,87,88,99,70,119,110,102,104,111,107,109,106,105,108,103]
K={i+4:c for i,c in enumerate(C)}
K.update({224+i:c for i,c in enumerate([29,42,56,125,97,54,100,126])})
B=[e.BTN_LEFT,e.BTN_RIGHT,e.BTN_MIDDLE]
u=UInput({e.EV_KEY:list(set(K.values()))+B,e.EV_REL:[e.REL_X,e.REL_Y,e.REL_WHEEL]},name='RetroZone Remote')
print('OK',flush=True)
old=0
for line in sys.stdin:
    p=line.split()
    v=[int(x) for x in p[1:]]
    if p[0]=='k' and v[0] in K:
        u.write(e.EV_KEY,K[v[0]],v[1])
    elif p[0]=='m':
        for i,b in enumerate(B):
            if (v[0]^old)>>i&1: u.write(e.EV_KEY,b,v[0]>>i&1)
        old=v[0]
        for code,n in zip((e.REL_X,e.REL_Y,e.REL_WHEEL),v[1:]):
            if n: u.write(e.EV_REL,code,n)
    u.syn()
"""

class SshLink(host: String, user: String, pass: String, private val status: (String) -> Unit) : Link {
    private val io = Executors.newSingleThreadExecutor()
    private var session: Session? = null
    private var out: java.io.OutputStream? = null

    init {
        io.execute {
            try {
                val s = JSch().getSession(user, host, 22)
                s.setPassword(pass)
                s.setConfig("StrictHostKeyChecking", "no")
                s.setServerAliveInterval(5000)
                session = s
                s.connect(8000)
                val ch = s.openChannel("exec") as ChannelExec
                val code = Base64.encodeToString(AGENT.toByteArray(), Base64.NO_WRAP)
                ch.setCommand("python3 -u -c \"\$(echo $code | base64 -d)\" 2>&1")
                val input = ch.inputStream
                val o = ch.outputStream
                ch.connect(8000)
                val reply = input.bufferedReader().readLine()
                if (reply == "OK") { out = o; status("SSH: $host") }
                else status("Gagal di Batocera: $reply")
            } catch (e: Exception) { status("SSH gagal: ${e.message}") }
        }
    }
    private fun send(line: String) {
        if (io.isShutdown) return
        io.execute {
            try { out?.let { it.write((line + "\n").toByteArray()); it.flush() } }
            catch (e: Exception) { out = null; status("SSH terputus") }
        }
    }
    override fun key(u: Int, down: Boolean) = send("k $u ${if (down) 1 else 0}")
    override fun mouse(buttons: Int, dx: Int, dy: Int, wheel: Int) = send("m $buttons $dx $dy $wheel")
    override fun close() { io.execute { session?.disconnect() }; io.shutdown() }
}
