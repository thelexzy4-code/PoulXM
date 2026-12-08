package id.poulx.tools

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.provider.Settings
import android.view.Display
import android.webkit.JavascriptInterface
import org.json.JSONArray
import org.json.JSONObject

/** Jembatan JavaScript untuk panel Game Space (window.PG). Aksi memakai API Android resmi; sebagian butuh Shizuku. */
class PanelBridge(private val s: OverlayService) {
    private val st = Stats(s)
    private val sp = s.getSharedPreferences("px", 0)
    private fun cf(): JSONObject = try { JSONObject(sp.getString("cfg", "{}")!!) } catch (e: Exception) { JSONObject() }
    private fun push(o: JSONObject) { s.h.post { Overlay.apply(s, o.toString()) } }
    private fun am() = s.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private fun secure() = s.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED

    @JavascriptInterface fun stats(): String = st.json()
    @JavascriptInterface fun cfg(): String = cf().toString()
    @JavascriptInterface fun fps(): Int { val p = s.gamePkg ?: return -1; return Sys.fps(s, p) }

    @JavascriptInterface fun setMon(on: Boolean): String { val o = cf(); o.put("mon", on); push(o); return if (on) "Monitor aktif" else "Monitor mati" }
    @JavascriptInterface fun setCross(on: Boolean): String { val o = cf(); o.put("cross", on); push(o); return if (on) "Crosshair aktif" else "Crosshair mati" }

    @JavascriptInterface fun xz(d: Int): String {
        val o = cf(); val v = (o.optDouble("xz", 24.0) + d).coerceIn(8.0, 80.0); o.put("xz", v); push(o)
        return "Ukuran crosshair " + v.toInt()
    }

    @JavascriptInterface fun msz(d: Int): String {
        val o = cf(); val v = (o.optDouble("size", 1.0) + d * 0.1).coerceIn(0.7, 1.6); o.put("size", v); push(o)
        return "Ukuran monitor " + Math.round(v * 100) + "%"
    }

    /** Turbo: tutup app latar + Jangan Ganggu. */
    @JavascriptInterface fun boost(): String {
        val before = st.availMb()
        val a = s.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        @Suppress("DEPRECATION")
        s.packageManager.getInstalledApplications(0).forEach {
            if (it.packageName != s.packageName && (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0) a.killBackgroundProcesses(it.packageName)
        }
        Thread.sleep(500)
        val d = (st.availMb() - before).coerceAtLeast(0)
        val dn = dnd(true)
        return "Turbo: " + (if (d > 0) "$d MB dibebaskan" else "sudah bersih") + ". " + dn
    }

    @JavascriptInterface fun dnd(on: Boolean): String {
        val nm = s.getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted) return "Jangan Ganggu butuh izin (menu Booster > Izin)"
        nm.setInterruptionFilter(if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL)
        return if (on) "Jangan Ganggu aktif" else "Jangan Ganggu mati"
    }

    @JavascriptInterface fun dndOn(): Boolean {
        val f = s.getSystemService(NotificationManager::class.java).currentInterruptionFilter
        return f != NotificationManager.INTERRUPTION_FILTER_ALL && f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }

    @JavascriptInterface fun bright(): Int = try { Settings.System.getInt(s.contentResolver, Settings.System.SCREEN_BRIGHTNESS) * 100 / 255 } catch (e: Exception) { 50 }

    @JavascriptInterface fun setBright(p: Int): String {
        if (!Settings.System.canWrite(s)) return "Beri izin ubah pengaturan sistem dulu (menu Booster)"
        Settings.System.putInt(s.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(s.contentResolver, Settings.System.SCREEN_BRIGHTNESS, p.coerceIn(1, 100) * 255 / 100)
        return "Kecerahan $p%"
    }

    @JavascriptInterface fun vol(): Int { val a = am(); return a.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / maxOf(1, a.getStreamMaxVolume(AudioManager.STREAM_MUSIC)) }
    @JavascriptInterface fun setVol(p: Int): String {
        val a = am(); a.setStreamVolume(AudioManager.STREAM_MUSIC, p.coerceIn(0, 100) * a.getStreamMaxVolume(AudioManager.STREAM_MUSIC) / 100, 0)
        return "Volume $p%"
    }

    @JavascriptInterface fun refreshInfo(): String {
        val d = (s.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager).getDisplay(Display.DEFAULT_DISPLAY)
        val list = d.supportedModes.map { Math.round(it.refreshRate) }.distinct().sorted()
        return JSONObject().put("cur", Math.round(d.refreshRate)).put("list", JSONArray(list)).toString()
    }

    @JavascriptInterface fun setRefresh(hz: Int): String {
        if (!Settings.System.canWrite(s)) return "Beri izin ubah pengaturan sistem dulu (menu Booster)"
        return try {
            Settings.System.putFloat(s.contentResolver, "peak_refresh_rate", hz.toFloat())
            Settings.System.putFloat(s.contentResolver, "min_refresh_rate", hz.toFloat())
            "Refresh rate diminta $hz Hz (tergantung dukungan HP)"
        } catch (e: Exception) { "Gagal: " + e.javaClass.simpleName }
    }

    @JavascriptInterface fun shot(): String = Sys.shot(s)
    @JavascriptInterface fun rec(on: Boolean): String = Sys.rec(s, on)
    @JavascriptInterface fun recOn(): Boolean = Sys.recording()
    @JavascriptInterface fun resSet(p: Int): String = Sys.res(s, p)
    @JavascriptInterface fun resReset(): String = Sys.res(s, 100)

    @JavascriptInterface fun sensGet(): Int = try { Settings.Secure.getInt(s.contentResolver, "long_press_timeout") } catch (e: Exception) { 400 }
    @JavascriptInterface fun sens(ms: Int): String {
        return try {
            if (secure()) Settings.Secure.putInt(s.contentResolver, "long_press_timeout", ms)
            else if (Sys.shizukuReady(s)) Sys.sh("settings put secure long_press_timeout $ms")
            else return "Butuh izin khusus atau Shizuku (menu Booster > Aktivasi)"
            "Waktu tahan sentuhan $ms ms"
        } catch (e: Exception) { "Gagal: " + e.javaClass.simpleName }
    }

    // ---- Macro (ketuk otomatis) ----
    @JavascriptInterface fun macroInfo(): String = s.macroInfo().toString()
    @JavascriptInterface fun macroPick(): String { s.h.post { s.macroPick() }; return "Geser lingkaran ke titik yang diketuk" }
    @JavascriptInterface fun macroStart(cps: Int): String {
        if (MacroService.inst == null) return "Aktifkan layanan Macro dulu"
        s.h.post { s.macroStart(cps) }; return "Macro berjalan ($cps ketukan/dtk)"
    }
    @JavascriptInterface fun macroStop(): String { s.h.post { s.macroStop() }; return "Macro berhenti" }
    @JavascriptInterface fun macroEnable(): String {
        val comp = s.packageName + "/" + MacroService::class.java.name
        val cr = s.contentResolver
        val cur = Settings.Secure.getString(cr, "enabled_accessibility_services") ?: ""
        if (cur.contains(comp)) return "Layanan Macro sudah aktif"
        val nv = if (cur.isEmpty()) comp else "$cur:$comp"
        if (secure()) return try {
            Settings.Secure.putString(cr, "enabled_accessibility_services", nv); Settings.Secure.putInt(cr, "accessibility_enabled", 1); "Layanan Macro diaktifkan"
        } catch (e: Exception) { "Gagal: " + e.javaClass.simpleName }
        if (Sys.shizukuReady(s)) {
            val r = Sys.sh("settings put secure enabled_accessibility_services '$nv' && settings put secure accessibility_enabled 1")
            return if (r.first == 0) "Layanan Macro diaktifkan" else "Gagal: " + r.second
        }
        s.h.post { try { s.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { } }
        return "Nyalakan PoulXTools Macro di layar Aksesibilitas"
    }

    @JavascriptInterface fun gsSet(k: String, v: String): String {
        val o = cf(); if (k == "gsBg") o.put(k, v) else o.put(k, v == "true"); push(o); return "OK"
    }

    @JavascriptInterface fun matikan() { s.h.post { s.shutdown() } }
    @JavascriptInterface fun collapsed(b: Boolean) { s.h.post { s.setCollapsed(b) } }
    @JavascriptInterface fun sheet(b: Boolean) { s.h.post { s.setSheet(b) } }
    @JavascriptInterface fun openApp(): String {
        s.h.post { s.packageManager.getLaunchIntentForPackage(s.packageName)?.let { it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); s.startActivity(it) } }
        return ""
    }
}
