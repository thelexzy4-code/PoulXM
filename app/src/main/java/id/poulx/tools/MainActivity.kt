package id.poulx.tools

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var root: FrameLayout
    private var splash: View? = null
    private var pageDone = false
    private val t0 = SystemClock.uptimeMillis()
    private val h = Handler(Looper.getMainLooper())
    private val bg = 0xFF07030F.toInt()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        if (Build.VERSION.SDK_INT >= 28)
            window.attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        hideBars()
        root = FrameLayout(this)
        root.setBackgroundColor(bg)
        web = WebView(this)
        web.setBackgroundColor(bg)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.addJavascriptInterface(Bridge(this), "PoulX")
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                if (r.url.scheme == "file") return false
                startActivity(Intent(Intent.ACTION_VIEW, r.url))
                return true
            }
            override fun onPageFinished(v: WebView?, url: String?) { pageDone = true; tryHide() }
        }
        root.addView(web, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        val s = buildSplash()
        splash = s
        root.addView(s, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        setContentView(root)
        web.loadUrl("file:///android_asset/index.html")
        h.postDelayed({ pageDone = true; tryHide() }, 7000)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    /** Animasi pembuka native: tampil sejak frame pertama, jadi tidak ada layar hitam. */
    private fun buildSplash(): FrameLayout {
        val dm = resources.displayMetrics
        val f = FrameLayout(this)
        f.isClickable = true
        f.background = GradientDrawable().apply {
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = maxOf(dm.widthPixels, dm.heightPixels) * 0.7f
            setGradientCenter(0.5f, 0.42f)
            colors = intArrayOf(0xFF2A0F5E.toInt(), 0xFF07030F.toInt())
        }
        val ring = View(this)
        ring.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(dp(1), 0x887C3AED.toInt()); setColor(Color.TRANSPARENT) }
        f.addView(ring, FrameLayout.LayoutParams(dp(260), dp(260), Gravity.CENTER))
        ObjectAnimator.ofPropertyValuesHolder(ring,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 0.4f, 1.7f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.4f, 1.7f),
            PropertyValuesHolder.ofFloat(View.ALPHA, 0.7f, 0f)).apply {
            duration = 2000; repeatCount = ValueAnimator.INFINITE; start()
        }
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER_HORIZONTAL
        val icon = FrameLayout(this)
        icon.background = GradientDrawable().apply {
            cornerRadius = dp(28).toFloat()
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = dp(90).toFloat()
            colors = intArrayOf(0xFF10002A.toInt(), 0xFF36006E.toInt())
        }
        val logo = ImageView(this)
        logo.setImageResource(R.drawable.ic_launcher_fg)
        icon.addView(logo, FrameLayout.LayoutParams(dp(220), dp(220), Gravity.CENTER))
        col.addView(icon, LinearLayout.LayoutParams(dp(110), dp(110)))
        icon.alpha = 0f; icon.scaleX = 0.2f; icon.scaleY = 0.2f; icon.rotation = -25f
        icon.animate().alpha(1f).scaleX(1f).scaleY(1f).rotation(0f).setDuration(800).setInterpolator(OvershootInterpolator(1.2f)).start()
        val name = TextView(this)
        name.text = "PoulXTools"; name.setTextColor(Color.WHITE); name.textSize = 24f
        name.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        name.letterSpacing = 0.5f; name.alpha = 0f; name.setPadding(0, dp(14), 0, 0)
        col.addView(name, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        name.animate().alpha(1f).setStartDelay(500).setDuration(900).start()
        ValueAnimator.ofFloat(0.5f, 0.08f).apply {
            duration = 1000; startDelay = 500
            addUpdateListener { name.letterSpacing = it.animatedValue as Float }
            start()
        }
        val sub = TextView(this)
        sub.text = "M O B I L E"; sub.setTextColor(0xFFA78BFA.toInt()); sub.textSize = 10f; sub.alpha = 0f
        col.addView(sub, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        sub.animate().alpha(1f).setStartDelay(1000).setDuration(600).start()
        val bar = FrameLayout(this)
        bar.background = GradientDrawable().apply { cornerRadius = dp(2).toFloat(); setColor(0x1CFFFFFF) }
        val barIn = View(this)
        barIn.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xFF7C3AED.toInt(), 0xFFA78BFA.toInt())).apply { cornerRadius = dp(2).toFloat() }
        bar.addView(barIn, FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT))
        col.addView(bar, LinearLayout.LayoutParams(dp(160), dp(4)).apply { topMargin = dp(14) })
        ValueAnimator.ofInt(0, dp(160)).apply {
            duration = 2000; startDelay = 300
            addUpdateListener { barIn.layoutParams.width = it.animatedValue as Int; barIn.requestLayout() }
            start()
        }
        f.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        val by = TextView(this)
        by.text = "by PoulX | EXPLAINS ID"; by.setTextColor(0xFFA78BFA.toInt()); by.textSize = 10f; by.alpha = 0f
        f.addView(by, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(14) })
        by.animate().alpha(1f).setStartDelay(1200).setDuration(600).start()
        return f
    }

    /** Sembunyikan splash setelah halaman siap dan animasi tampil minimal ±2,5 detik. */
    private fun tryHide() {
        if (!pageDone) return
        val wait = 2500 - (SystemClock.uptimeMillis() - t0)
        h.postDelayed({
            val s = splash
            if (s != null) {
                splash = null
                s.animate().alpha(0f).setDuration(450).withEndAction { root.removeView(s) }.start()
            }
        }, maxOf(0L, wait))
    }

    @Suppress("DEPRECATION")
    private fun hideBars() {
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    override fun onResume() {
        super.onResume()
        Overlay.appVisible = true
        web.onResume()
        // kirim ulang pengaturan & segarkan status izin / aktivasi
        web.evaluateJavascript("try{syncCfg();ui();gfx();permUpd();actUpd()}catch(e){}", null)
    }

    override fun onPause() {
        Overlay.appVisible = false
        web.onPause()
        super.onPause()
    }
}
