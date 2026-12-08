package id.poulx.tools

import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import rikka.shizuku.Shizuku

/** Pembantu bersama untuk panel Game Space. */
object Sys {
    fun shizukuReady(c: Context): Boolean = try {
        c.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
        Shizuku.pingBinder() && !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (e: Throwable) { false }

    fun sh(cmd: String): Pair<Int, String> = try {
        val m = Shizuku::class.java.getDeclaredMethod("newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java)
        m.isAccessible = true
        val pr = m.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
        val out = (pr.inputStream.bufferedReader().readText() + pr.errorStream.bufferedReader().readText()).trim()
        Pair(pr.waitFor(), out)
    } catch (e: Throwable) { Pair(-1, e.javaClass.simpleName) }

    private var layer: String? = null
    private var layerPkg: String? = null
    @Volatile var resChanged = false
    private var recFile: String? = null
    private var recStart = 0L
    fun recording(): Boolean = recStart > 0 && System.currentTimeMillis() - recStart < 185000

    /** FPS asli game (frame yang ditampilkan dalam 1 detik terakhir), butuh Shizuku. -1 bila tidak tersedia. */
    fun fps(c: Context, pkg: String): Int {
        if (!shizukuReady(c)) return -1
        if (layerPkg != pkg || layer == null) {
            val lines = sh("dumpsys SurfaceFlinger --list").second.lines()
            layer = lines.firstOrNull { it.contains(pkg) && it.contains("SurfaceView") } ?: lines.firstOrNull { it.contains(pkg) }
            layerPkg = pkg
        }
        val l = layer ?: return -1
        val out = sh("dumpsys SurfaceFlinger --latency '" + l.replace("'", "") + "'").second.lines()
        val ts = out.drop(1).mapNotNull { it.trim().split(Regex("\\s+")).getOrNull(1)?.toLongOrNull() }.filter { it in 1L until (Long.MAX_VALUE / 2) }
        if (ts.size < 2) { layer = null; return -1 }
        val last = ts.maxOrNull() ?: return -1
        return ts.count { it > last - 1_000_000_000L }
    }

    fun shot(c: Context): String {
        if (!shizukuReady(c)) return "Butuh Shizuku aktif (menu Booster > Aktivasi)"
        val f = "/sdcard/Pictures/PoulXTools/ss_" + System.currentTimeMillis() + ".png"
        val r = sh("mkdir -p /sdcard/Pictures/PoulXTools && screencap -p " + f)
        if (r.first != 0) return "Gagal: " + r.second
        android.media.MediaScannerConnection.scanFile(c, arrayOf(f), null, null)
        return "Screenshot tersimpan di Pictures/PoulXTools"
    }

    fun rec(c: Context, on: Boolean): String {
        if (!shizukuReady(c)) return "Butuh Shizuku aktif (menu Booster > Aktivasi)"
        if (on) {
            val f = "/sdcard/Movies/PoulXTools/rec_" + System.currentTimeMillis() + ".mp4"
            recFile = f
            sh("mkdir -p /sdcard/Movies/PoulXTools; nohup screenrecord --time-limit 180 " + f + " >/dev/null 2>&1 &")
            recStart = System.currentTimeMillis()
            return "Merekam (maks. 3 menit per klip)..."
        }
        sh("kill -2 \$(pidof screenrecord)")
        recStart = 0
        Thread.sleep(800)
        recFile?.let { android.media.MediaScannerConnection.scanFile(c, arrayOf(it), null, null) }
        return "Rekaman tersimpan di Movies/PoulXTools"
    }

    fun res(c: Context, pct: Int): String {
        if (!shizukuReady(c)) return "Butuh Shizuku aktif (menu Booster > Aktivasi)"
        val m = Regex("Physical size: (\\d+)x(\\d+)").find(sh("wm size").second) ?: return "Gagal membaca ukuran layar"
        val w = m.groupValues[1].toInt(); val h = m.groupValues[2].toInt()
        val nw = (w * pct / 100 / 2) * 2; val nh = (h * pct / 100 / 2) * 2
        val o = if (pct >= 100) sh("wm size reset") else sh("wm size " + nw + "x" + nh)
        resChanged = pct < 100 && o.first == 0
        return if (o.first == 0) (if (pct >= 100) "Resolusi normal" else "Resolusi " + pct + "% (" + nw + "x" + nh + ")") else "Gagal: " + o.second
    }

    fun sat(c: Context, pct: Int): String {
        if (shizukuReady(c)) {
            val r = sh("service call SurfaceFlinger 1022 f " + String.format(java.util.Locale.US, "%.2f", pct.coerceIn(80, 200) / 100.0))
            return if (r.first == 0) "Saturasi $pct% diterapkan" else "Gagal lewat Shizuku: " + r.second
        }
        val mode = if (pct < 110) 0 else if (pct < 150) 1 else 2
        var ok = false
        if (c.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED)
            try { Settings.Secure.putInt(c.contentResolver, "display_color_mode", mode); ok = true } catch (e: Exception) { }
        if (Settings.System.canWrite(c)) try { Settings.System.putInt(c.contentResolver, "display_color_mode", mode); ok = true } catch (e: Exception) { }
        return if (ok) "Mode warna: " + listOf("Natural", "Cerah", "Jenuh")[mode] else "Butuh Shizuku atau izin ubah pengaturan sistem (menu Booster)"
    }
}
