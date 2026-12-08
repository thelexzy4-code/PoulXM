package id.poulx.tools

import android.app.Activity
import android.app.NotificationManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.Settings
import android.util.Base64
import android.webkit.JavascriptInterface
import org.json.JSONArray
import rikka.shizuku.Shizuku
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

/** Dipanggil dari HTML sebagai window.PoulX.* */
class Bridge(private val a: Activity) {
    private val st = Stats(a)

    @JavascriptInterface fun stats(): String = st.json()

    // ---- Grafik Free Fire (preferensi driver ANGLE) ----
    private val ffPk = listOf("com.dts.freefireth", "com.dts.freefiremax")
    private val kPk = "angle_gl_driver_selection_pkgs"
    private val kVal = "angle_gl_driver_selection_values"
    private fun has(pk: String) = try { a.packageManager.getPackageInfo(pk, 0); true } catch (e: Exception) { false }
    private fun canSecure() = a.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED

    @JavascriptInterface fun gfxInfo(): String {
        val pm = a.packageManager
        val o = JSONObject()
        val screen = pm.resolveActivity(Intent("android.settings.GRAPHICS_DRIVER_SETTINGS"), 0) != null
        val app = listOf("com.android.angle", "com.google.android.angle").any { has(it) }
        val lib = listOf("/system/lib64/libGLESv2_angle.so", "/vendor/lib64/egl/libGLESv2_angle.so").any { File(it).exists() }
        o.put("angle", screen || app || lib)
        o.put("secure", canSecure())
        o.put("es", (a.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).deviceConfigurationInfo.glEsVersion)
        val vk = pm.systemAvailableFeatures.firstOrNull { it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION }?.version ?: 0
        o.put("vk", if (vk > 0) "${vk shr 22}.${(vk shr 12) and 0x3ff}" else "")
        val inst = JSONArray(); ffPk.filter { has(it) }.forEach { inst.put(it) }
        o.put("ff", inst)
        var mode = "default"
        try {
            val ps = (Settings.Global.getString(a.contentResolver, kPk) ?: "").split(",")
            val vs = (Settings.Global.getString(a.contentResolver, kVal) ?: "").split(",")
            val i = ps.indexOfFirst { it in ffPk }
            if (i >= 0 && i < vs.size && vs[i].isNotBlank()) mode = vs[i]
        } catch (e: Exception) { }
        o.put("mode", mode)
        o.put("mc", mcState())
        return o.toString()
    }

    private fun openGfx() {
        a.runOnUiThread {
            for (i in listOf(Intent("android.settings.GRAPHICS_DRIVER_SETTINGS"), Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))) {
                try { a.startActivity(i); break } catch (e: Exception) { }
            }
        }
    }

    @JavascriptInterface fun gfxOpen() { openGfx() }

    // ---- Grafik MC: tekstur kotak lewat fitur ANGLE (butuh izin WRITE_SECURE_SETTINGS) ----
    private val kFeat = "angle_egl_features"
    private fun lst(k: String, keep: Boolean = false): MutableList<String> {
        val s = Settings.Global.getString(a.contentResolver, k) ?: ""
        if (s.isEmpty()) return mutableListOf()
        val l = s.split(",")
        return (if (keep) l else l.filter { it.isNotBlank() }).toMutableList()
    }

    private fun mcState(): JSONObject {
        val o = JSONObject().put("lod", 0).put("nearest", false).put("mip", false)
            .put("aniso", false).put("tex4k", false).put("msaa", false).put("prec", false)
        val pk = JSONArray()
        try {
            val ps = lst(kPk); val fs = lst(kFeat, true)
            for (p in ffPk) {
                val i = ps.indexOf(p)
                if (i < 0) continue
                pk.put(p)
                val f = (fs.getOrNull(i) ?: "").lowercase()
                if (f.isNotEmpty()) {
                    o.put("nearest", f.contains("nearest_filtering") || f.contains("nearestfiltering"))
                    o.put("mip", f.contains("mip"))
                    o.put("aniso", f.contains("anisotropic")).put("tex4k", f.contains("4096"))
                    o.put("msaa", f.contains("msaa")).put("prec", f.contains("mediump"))
                    for (n in 1..4) if (f.contains("lod_offset_$n") || f.contains("lodoffset$n")) o.put("lod", n)
                }
            }
        } catch (e: Exception) { }
        return o.put("pk", pk)
    }

    @JavascriptInterface fun mcApply(json: String): String {
        if (!canSecure()) return "Aktivasi belum dilakukan"
        return try {
            val o = JSONObject(json)
            val arr = o.optJSONArray("pk")
            val sel = if (arr == null) emptyList() else (0 until arr.length()).map { arr.getString(it) }
            val lod = o.optInt("lod", 0)
            val feats = ArrayList<String>()
            // nama fitur ditulis dua gaya (camelCase & snake_case) karena beda versi ANGLE memakai gaya berbeda
            if (lod in 1..4) { feats.add("forceTextureLodOffset$lod"); feats.add("force_texture_lod_offset_$lod") }
            if (o.optBoolean("nearest")) { feats.add("forceNearestFiltering"); feats.add("force_nearest_filtering") }
            if (o.optBoolean("mip")) { feats.add("forceNearestMipFiltering"); feats.add("force_nearest_mip_filtering") }
            if (o.optBoolean("aniso")) { feats.add("disableAnisotropicFiltering"); feats.add("disable_anisotropic_filtering") }
            if (o.optBoolean("tex4k")) { feats.add("limitMaxTextureSizeTo4096"); feats.add("limit_max_texture_size_to_4096") }
            if (o.optBoolean("msaa")) { feats.add("limitMaxMSAASamplesTo4"); feats.add("limit_max_msaa_samples_to_4") }
            if (o.optBoolean("prec")) { feats.add("forceFragmentShaderPrecisionHighpToMediump"); feats.add("force_fragment_shader_precision_highp_to_mediump") }
            val ps = lst(kPk); val vs = lst(kVal); val fs = lst(kFeat, true)
            while (vs.size < ps.size) vs.add("default")
            while (fs.size < ps.size) fs.add("")
            for (p in ffPk) {
                val i = ps.indexOf(p)
                if (p in sel && has(p)) {
                    val idx = if (i >= 0) i else { ps.add(p); vs.add("angle"); fs.add(""); ps.size - 1 }
                    vs[idx] = "angle"; fs[idx] = feats.joinToString(":")
                } else if (i >= 0) fs[i] = ""
            }
            val cr = a.contentResolver
            Settings.Global.putString(cr, kPk, ps.joinToString(","))
            Settings.Global.putString(cr, kVal, vs.joinToString(","))
            Settings.Global.putString(cr, kFeat, if (fs.all { it.isEmpty() }) "" else fs.joinToString(","))
            val ps2 = lst(kPk); val vs2 = lst(kVal); val fs2 = lst(kFeat, true)
            val chosen = sel.filter { has(it) }
            val okv = chosen.isNotEmpty() && chosen.all { p -> val i = ps2.indexOf(p); i >= 0 && vs2.getOrNull(i) == "angle" && (fs2.getOrNull(i) ?: "") == feats.joinToString(":") }
            val am = a.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            chosen.forEach { am.killBackgroundProcesses(it) }
            val n = listOf(lod > 0, o.optBoolean("nearest"), o.optBoolean("mip"), o.optBoolean("aniso"), o.optBoolean("tex4k"), o.optBoolean("msaa"), o.optBoolean("prec")).count { it }
            if (okv) "Tersimpan dan terverifikasi ($n fitur). Buka Free Fire dari awal." else "Tersimpan tetapi tidak terbaca ulang; coba lagi."
        } catch (e: Exception) { "Gagal menerapkan: " + e.javaClass.simpleName }
    }

    @JavascriptInterface fun mcReset(): String {
        if (!canSecure()) return "Aktivasi belum dilakukan"
        return try {
            val ps = lst(kPk); val vs = lst(kVal); val fs = lst(kFeat, true)
            for (p in ffPk) {
                val i = ps.indexOf(p)
                if (i >= 0) { ps.removeAt(i); if (i < vs.size) vs.removeAt(i); if (i < fs.size) fs.removeAt(i) }
            }
            val cr = a.contentResolver
            Settings.Global.putString(cr, kPk, ps.joinToString(","))
            Settings.Global.putString(cr, kVal, vs.joinToString(","))
            Settings.Global.putString(cr, kFeat, if (fs.all { it.isEmpty() }) "" else fs.joinToString(","))
            "Dikembalikan ke grafis asli. Buka ulang Free Fire."
        } catch (e: Exception) { "Gagal mengembalikan: " + e.javaClass.simpleName }
    }

    /** Saturasi: mulus via Shizuku (SurfaceFlinger), kalau tidak ada: mode warna bawaan HP (0 Natural, 1 Cerah, 2 Jenuh). */
    @JavascriptInterface fun satSet(pct: Int): String {
        val v = pct.coerceIn(80, 200) / 100.0
        if (shState() == "ready") {
            val r = sh("service call SurfaceFlinger 1022 f " + String.format(java.util.Locale.US, "%.2f", v))
            return if (r.first == 0) "Saturasi $pct% diterapkan ke seluruh layar" else "Gagal lewat Shizuku: " + r.second
        }
        val mode = if (pct < 110) 0 else if (pct < 150) 1 else 2
        val names = listOf("Natural", "Cerah", "Jenuh")
        var ok = false
        if (canSecure()) try { Settings.Secure.putInt(a.contentResolver, "display_color_mode", mode); ok = true } catch (e: Exception) { }
        if (Settings.System.canWrite(a)) try { Settings.System.putInt(a.contentResolver, "display_color_mode", mode); ok = true } catch (e: Exception) { }
        if (!ok) {
            a.runOnUiThread { try { a.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + a.packageName))) } catch (e: Exception) { } }
            return "Tanpa Shizuku hanya mode bawaan HP yang bisa dipakai. Beri izin ubah pengaturan sistem, lalu tekan Terapkan lagi"
        }
        return "Mode warna bawaan: ${names[mode]} (tanpa Shizuku hanya 3 tingkat, dan tidak semua HP mendukung)."
    }

    @JavascriptInterface fun copy(t: String) {
        a.runOnUiThread { (a.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("px", t)) }
    }

    @JavascriptInterface fun gfxSet(mode: String): String {
        val pk = ffPk.filter { has(it) }
        if (pk.isEmpty()) return "Free Fire belum terpasang"
        if (!canSecure()) { openGfx(); return "Di layar yang terbuka: pilih Free Fire lalu pilih driver" }
        return try {
            val cr = a.contentResolver
            val ps = (Settings.Global.getString(cr, kPk) ?: "").split(",").filter { it.isNotBlank() }.toMutableList()
            val vs = (Settings.Global.getString(cr, kVal) ?: "").split(",").filter { it.isNotBlank() }.toMutableList()
            while (vs.size < ps.size) vs.add("default")
            for (p in pk) { val i = ps.indexOf(p); if (i >= 0) vs[i] = mode else { ps.add(p); vs.add(mode) } }
            Settings.Global.putString(cr, kPk, ps.joinToString(","))
            Settings.Global.putString(cr, kVal, vs.joinToString(","))
            "Grafik diatur ke $mode. Tutup lalu buka ulang Free Fire."
        } catch (e: Exception) { "Gagal menerapkan: " + e.javaClass.simpleName }
    }

    @JavascriptInterface fun apps(): String {
        val pm = a.packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val arr = JSONArray()
        pm.queryIntentActivities(i, 0).map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }.filter { it.packageName != a.packageName }
            .sortedBy { pm.getApplicationLabel(it).toString().lowercase() }
            .forEach { ai ->
                @Suppress("DEPRECATION")
                val game = ai.category == ApplicationInfo.CATEGORY_GAME || (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0
                arr.put(JSONObject().put("n", pm.getApplicationLabel(ai).toString()).put("p", ai.packageName)
                    .put("s", "APK " + File(ai.sourceDir).length() / 1048576 + " MB").put("g", game)
                    .put("i", icon(pm.getApplicationIcon(ai))))
            }
        return arr.toString()
    }

    private fun icon(d: Drawable): String {
        val b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, 64, 64); d.draw(Canvas(b))
        val o = ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.PNG, 100, o)
        return "data:image/png;base64," + Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP)
    }

    @JavascriptInterface fun launch(p: String) {
        a.runOnUiThread { a.packageManager.getLaunchIntentForPackage(p)?.let { a.startActivity(it) } }
    }

    @JavascriptInterface fun boostPlay(p: String): String {
        if (!Settings.canDrawOverlays(a)) { perm("overlay"); return "Beri izin tampil di atas aplikasi lain, lalu tekan PLAY lagi" }
        Thread {
            killBg()
            if (o2gs()) { a.runOnUiThread { a.startForegroundService(Intent(a, OverlayService::class.java).setAction("game").putExtra("pkg", p)) }; Thread.sleep(250) }
            launch(p)
        }.start()
        return "Menutup app latar, lalu membuka game. Monitor akan melayang di atasnya."
    }

    private fun o2gs(): Boolean = try { JSONObject(a.getSharedPreferences("px", 0).getString("cfg", "{}")!!).optBoolean("gs", true) } catch (e: Exception) { true }

    @JavascriptInterface fun resReset(): String = Sys.res(a, 100)

    // ---- Izin ----
    @JavascriptInterface fun perm(k: String): String {
        a.runOnUiThread {
            try {
                when (k) {
                    "overlay" -> a.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + a.packageName)))
                    "battery" -> a.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + a.packageName)))
                    "dnd" -> a.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                    "usage" -> a.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                    "write" -> a.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + a.packageName)))
                    else -> a.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.packageName)))
                }
            } catch (e: Exception) { }
        }
        return "Aktifkan izinnya untuk PoulXTools, lalu kembali ke aplikasi"
    }

    @JavascriptInterface fun permInfo(): String {
        val pw = a.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
        val nm = a.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return JSONObject().put("overlay", Settings.canDrawOverlays(a)).put("battery", pw.isIgnoringBatteryOptimizations(a.packageName))
            .put("dnd", nm.isNotificationPolicyAccessGranted).put("write", Settings.System.canWrite(a)).put("usage", usageOk()).toString()
    }

    @JavascriptInterface fun cfg(): String = a.getSharedPreferences("px", 0).getString("cfg", "{}") ?: "{}"

    @JavascriptInterface fun gsOpen(): String {
        if (!Settings.canDrawOverlays(a)) { perm("overlay"); return "Beri izin tampil di atas aplikasi lain dulu" }
        a.startForegroundService(Intent(a, OverlayService::class.java).setAction("open").putExtra("side", "r"))
        return "Panel Game Space dibuka"
    }

    private fun usageOk(): Boolean = try {
        val ao = a.getSystemService(Context.APP_OPS_SERVICE) as android.app.AppOpsManager
        ao.checkOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), a.packageName) == android.app.AppOpsManager.MODE_ALLOWED
    } catch (e: Exception) { false }

    // ---- Aktivasi: Opsi Pengembang, Debugging nirkabel, Shizuku, izin khusus ----
    @JavascriptInterface fun actInfo(): String {
        val cr = a.contentResolver
        fun g(k: String) = try { Settings.Global.getInt(cr, k, 0) == 1 } catch (e: Exception) { false }
        return JSONObject().put("dev", g("development_settings_enabled")).put("adb", g("adb_enabled")).put("wifi", g("adb_wifi_enabled"))
            .put("shizuku", shState()).put("secure", canSecure()).toString()
    }

    @JavascriptInterface fun act(k: String): String {
        if (k == "wifi" && canSecure()) {
            return try {
                Settings.Global.putInt(a.contentResolver, "adb_enabled", 1)
                Settings.Global.putInt(a.contentResolver, "adb_wifi_enabled", 1)
                "Debugging nirkabel dinyalakan"
            } catch (e: Exception) { "Gagal menyalakan: " + e.javaClass.simpleName }
        }
        a.runOnUiThread {
            try { a.startActivity(Intent(if (k == "dev") Settings.ACTION_DEVICE_INFO_SETTINGS else Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) } catch (e: Exception) { }
        }
        return if (k == "dev") "Ketuk Nomor Build 7 kali, lalu kembali ke sini" else "Nyalakan Debugging nirkabel di layar yang terbuka"
    }

    // ---- Shizuku (opsional): jalankan perintah tingkat shell tanpa root ----
    private fun shState(): String {
        if (!has("moe.shizuku.privileged.api")) return "missing"
        return try {
            if (!Shizuku.pingBinder()) "off"
            else if (Shizuku.isPreV11()) "old"
            else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) "ready" else "perm"
        } catch (e: Throwable) { "off" }
    }

    private fun sh(cmd: String): Pair<Int, String> = try {
        val m = Shizuku::class.java.getDeclaredMethod("newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java)
        m.isAccessible = true
        val pr = m.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
        val out = (pr.inputStream.bufferedReader().readText() + pr.errorStream.bufferedReader().readText()).trim()
        Pair(pr.waitFor(), out)
    } catch (e: Throwable) { Pair(-1, e.javaClass.simpleName) }

    @JavascriptInterface fun shizuku(): String = JSONObject().put("state", shState()).put("secure", canSecure()).toString()

    @JavascriptInterface fun shizukuAsk(): String = when (shState()) {
        "perm" -> { a.runOnUiThread { try { Shizuku.requestPermission(1001) } catch (e: Throwable) { } }; "Izinkan di dialog Shizuku" }
        "off" -> { a.runOnUiThread { a.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")?.let { a.startActivity(it) } }; "Di Shizuku: tekan Mulai, lalu kembali ke sini" }
        "missing", "old" -> { openUrl("https://github.com/RikkaApps/Shizuku/releases"); "Pasang atau perbarui Shizuku dulu" }
        else -> "Shizuku sudah siap"
    }

    @JavascriptInterface fun autoActivate(): String {
        if (shState() != "ready") return "Shizuku belum siap"
        val r = sh("pm grant ${a.packageName} android.permission.WRITE_SECURE_SETTINGS")
        return if (r.first == 0 && canSecure()) "Aktivasi berhasil. Grafik MC siap dipakai." else "Gagal mengaktifkan: " + r.second
    }

    /** Menutup proses latar semua aplikasi non-sistem; mengembalikan RAM yang dibebaskan (MB). */
    private fun killBg(): Long {
        val before = st.availMb()
        val am = a.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        @Suppress("DEPRECATION")
        a.packageManager.getInstalledApplications(0).forEach {
            if (it.packageName != a.packageName && (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0)
                am.killBackgroundProcesses(it.packageName)
        }
        Thread.sleep(600)
        return (st.availMb() - before).coerceAtLeast(0)
    }

    private fun size(f: File): Long = if (f.isDirectory) (f.listFiles()?.sumOf { size(it) } ?: 0L) else f.length()
    private fun clearOwnCache(): Long {
        var n = 0L
        listOfNotNull(a.cacheDir, a.externalCacheDir).forEach { d ->
            d.listFiles()?.forEach { n += size(it); it.deleteRecursively() }
        }
        return n
    }

    @JavascriptInterface fun clean(k: String): String = when (k) {
        "ram", "cool", "net", "power" -> killBg().let { if (it > 0) "$it MB dibebaskan" else "Sudah bersih, tidak ada app latar" }
        "game" -> { killBg(); "App latar ditutup, siap main" }
        "cache" -> "${clearOwnCache() / 1048576} MB cache dibuang. Cache app lain: Setelan HP > Aplikasi"
        "junk" -> {
            clearOwnCache()
            a.runOnUiThread { try { a.startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) } catch (e: Exception) { } }
            "Membuka pengaturan penyimpanan HP"
        }
        "dim" -> dim()
        "sync" -> {
            val on = ContentResolver.getMasterSyncAutomatically()
            ContentResolver.setMasterSyncAutomatically(!on)
            if (on) "Sinkron otomatis dimatikan" else "Sinkron otomatis dinyalakan lagi"
        }
        "saver" -> {
            a.runOnUiThread { try { a.startActivity(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)) } catch (e: Exception) { } }
            "Membuka pengaturan Hemat Baterai"
        }
        else -> "Selesai"
    }

    /** Redupkan layar (hemat daya & panas); ketuk lagi untuk mengembalikan. Butuh izin "ubah pengaturan sistem". */
    private fun dim(): String {
        if (!Settings.System.canWrite(a)) {
            a.runOnUiThread { a.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + a.packageName))) }
            return "Beri izin ubah pengaturan sistem, lalu ketuk lagi"
        }
        val sp = a.getSharedPreferences("px", 0)
        val old = sp.getInt("bright", -1)
        return if (old >= 0) {
            Settings.System.putInt(a.contentResolver, Settings.System.SCREEN_BRIGHTNESS, old)
            sp.edit().remove("bright").apply()
            "Kecerahan dikembalikan"
        } else {
            val cur = Settings.System.getInt(a.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            sp.edit().putInt("bright", cur).apply()
            Settings.System.putInt(a.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(a.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 60)
            "Layar diredupkan (hemat daya, HP lebih dingin)"
        }
    }

    @JavascriptInterface fun stabilize(on: Boolean) {
        Thread { if (on) killBg() }.start()
        val nm = a.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.isNotificationPolicyAccessGranted)
            nm.setInterruptionFilter(if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL)
        else if (on) a.runOnUiThread { a.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
    }

    @JavascriptInterface fun xmode(on: Boolean) { if (on) Thread { killBg() }.start() }

    @JavascriptInterface fun overlay(json: String) { a.runOnUiThread { Overlay.apply(a, json) } }

    @JavascriptInterface fun openUrl(u: String) {
        a.runOnUiThread { try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) } catch (e: Exception) { } }
    }

    @JavascriptInterface fun share(t: String) {
        a.runOnUiThread { a.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), null)) }
    }
}
