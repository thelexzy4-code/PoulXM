package id.poulx.tools

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.net.TrafficStats
import android.os.BatteryManager
import android.view.Display
import org.json.JSONObject
import java.io.File

/** Semua angka dibaca dari HP asli lewat API Android resmi (tanpa root). */
class Stats(private val c: Context) {
    private fun bytes() = TrafficStats.getTotalRxBytes().coerceAtLeast(0) + TrafficStats.getTotalTxBytes().coerceAtLeast(0)
    private var lastB = bytes()
    private var lastT = System.currentTimeMillis()
    private fun bat(): Intent? = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

    /** Refresh rate layar. Android tidak mengizinkan aplikasi biasa membaca FPS game lain (butuh root/Shizuku). */
    fun hz(): Int = ((c.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager)
        .getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate ?: 60f).toInt()

    fun level(): Int {
        val b = bat() ?: return -1
        val l = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val s = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        return if (l < 0) -1 else l * 100 / s
    }
    fun charging() = (bat()?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
    /** Suhu baterai (°C) - patokan suhu HP. */
    fun temp(): Double = (bat()?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0

    private fun mem(): ActivityManager.MemoryInfo {
        val m = ActivityManager.MemoryInfo()
        (c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(m)
        return m
    }
    fun ramPct(): Int { val m = mem(); return ((m.totalMem - m.availMem) * 100 / m.totalMem).toInt() }
    fun availMb(): Long = mem().availMem / 1048576

    fun netKB(): Double {
        val now = System.currentTimeMillis(); val b = bytes()
        val dt = (now - lastT) / 1000.0
        val r = if (dt > 0) (b - lastB) / 1024.0 / dt else 0.0
        lastB = b; lastT = now
        return r.coerceAtLeast(0.0)
    }

    /** Beban CPU diperkirakan dari rasio frekuensi saat ini / frekuensi maksimum. -1 bila HP tidak mengizinkan. */
    fun cpu(): Int {
        try {
            var s = 0.0; var n = 0
            for (i in 0 until Runtime.getRuntime().availableProcessors()) {
                val d = "/sys/devices/system/cpu/cpu$i/cpufreq/"
                val cur = File(d + "scaling_cur_freq").readText().trim().toDouble()
                val mx = File(d + "cpuinfo_max_freq").readText().trim().toDouble()
                if (mx > 0) { s += cur / mx; n++ }
            }
            if (n > 0) return (s / n * 100).toInt().coerceIn(0, 100)
        } catch (e: Exception) { }
        return -1
    }

    fun json(): String = JSONObject().put("fps", hz()).put("hz", hz()).put("cpu", cpu()).put("bat", level())
        .put("chg", charging()).put("temp", temp()).put("netKB", netKB()).put("ramPct", ramPct()).toString()
}
