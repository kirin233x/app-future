package com.carai.app.android

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.carai.app.android.host.OffStackActivity
import com.journeyapps.barcodescanner.BarcodeCallback
import com.journeyapps.barcodescanner.BarcodeResult
import com.journeyapps.barcodescanner.DecoratedBarcodeView

/** 扫码页（zxing-android-embedded 自带相机预览与识别）。由 KRScanModule 拉起，扫到第一个结果就返回 */
class ScanActivity : AppCompatActivity(), OffStackActivity {
    private lateinit var scanner: DecoratedBarcodeView
    private var torchOn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_scan)
        scanner = findViewById(R.id.scan_view)
        scanner.setStatusText(getString(R.string.scan_hint))
        scanner.barcodeView.addStateListener(object : com.journeyapps.barcodescanner.CameraPreview.StateListener {
            override fun previewSized() = Unit
            override fun previewStarted() = Unit
            override fun previewStopped() = Unit
            override fun cameraClosed() = Unit
            override fun cameraError(error: Exception?) {
                setResult(RESULT_FIRST_USER)
                finish()
            }
        })
        scanner.decodeSingle(object : BarcodeCallback {
            override fun barcodeResult(result: BarcodeResult) {
                setResult(RESULT_OK, Intent().putExtra(EXTRA_TEXT, result.text))
                finish()
            }
        })
        val bar = findViewById<View>(R.id.scan_bar)
        ViewCompat.setOnApplyWindowInsetsListener(bar) { v, insets ->
            val i = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.updatePadding(left = i.left, top = i.top, right = i.right)
            insets
        }
        findViewById<ImageButton>(R.id.scan_close).setOnClickListener { finish() }
        findViewById<TextView>(R.id.scan_torch).apply {
            if (!packageManager.hasSystemFeature("android.hardware.camera.flash")) visibility = View.GONE
            setOnClickListener {
                torchOn = !torchOn
                if (torchOn) scanner.setTorchOn() else scanner.setTorchOff()
                setText(if (torchOn) R.string.scan_torch_off else R.string.scan_torch_on)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        scanner.resume()
    }

    override fun onPause() {
        super.onPause()
        scanner.pause()
    }

    /** 音量键开关手电 */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean = scanner.onKeyDown(keyCode, event) || super.onKeyDown(keyCode, event)

    companion object {
        const val EXTRA_TEXT = "text"
    }
}
