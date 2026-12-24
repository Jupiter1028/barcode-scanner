package com.jupiter.barcodescanner

import android.graphics.BitmapFactory
import android.Manifest
import android.app.AlertDialog
import android.content.ClipData
import android.media.AudioManager
import android.media.ToneGenerator
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.io.File
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var resultText: EditText
    private lateinit var flashButton: ImageButton

    private var torchOn = false
    private var lastResult = ""
    private var picking = false
    private var scanMode1D = true
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private val barcodeScanner = BarcodeScanning.getClient()
    private val prefs get() = getSharedPreferences("barcode_prefs", Context.MODE_PRIVATE)
    private val keyText = "saved_text"

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startCamera()
        else Toast.makeText(this, "没有相机权限，无法扫描", Toast.LENGTH_LONG).show()
    }

    private val pickImage = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri -> if (uri != null) scanFromGallery(uri) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        previewView = findViewById(R.id.previewView)
        resultText = findViewById(R.id.resultText)
        flashButton = findViewById(R.id.flashButton)
        val modeButton = findViewById<Button>(R.id.modeButton)

        findViewById<ImageButton>(R.id.galleryButton).setOnClickListener {
            pickImage.launch("image/*")
        }
        findViewById<Button>(R.id.copyButton).setOnClickListener { copyAll() }
        findViewById<Button>(R.id.clearButton).setOnClickListener { clearAll() }
        findViewById<Button>(R.id.saveButton).setOnClickListener { saveToFile() }
        flashButton.setOnClickListener { toggleFlash() }
        modeButton.setOnClickListener {
            scanMode1D = !scanMode1D
            applyScanMode()
        }

        resultText.setText(prefs.getString(keyText, ""))
        applyScanMode()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            requestPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { it.setAnalyzer(analysisExecutor, ::analyze) }
                provider.unbindAll()
                provider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis
                )
            } catch (e: Exception) {
                Toast.makeText(this, "相机启动失败：${e.message}", Toast.LENGTH_LONG).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun analyze(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        if (mediaImage != null) {
            val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
            barcodeScanner.process(image)
                .addOnSuccessListener { barcodes ->
                    handleBarcodeValues(barcodes.mapNotNull { it.rawValue?.takeIf { it.isNotBlank() } }.distinct())
                }
                .addOnFailureListener { /* 单帧识别失败，忽略 */ }
        }
        imageProxy.close()
    }

    private fun handleBarcodeValues(values: List<String>) {
        if (values.isEmpty() || picking) return
        if (values.size == 1 && values[0] == lastResult) return
        if (values.size == 1) {
            lastResult = values[0]
            runOnUiThread { appendResult(values[0]); beep() }
        } else {
            runOnUiThread { presentChoices(values) }
        }
    }

    private fun presentChoices(values: List<String>) {
        picking = true
        AlertDialog.Builder(this)
            .setTitle("识别到 ${values.size} 个条码，选择一个")
            .setItems(values.toTypedArray()) { _, which ->
                picking = false
                lastResult = values[which]
                appendResult(values[which])
                beep()
            }
            .setOnCancelListener {
                picking = false
                lastResult = values[0]
            }
            .show()
    }

    private fun beep() {
        Thread {
            try {
                val tg = ToneGenerator(AudioManager.STREAM_MUSIC, 80)
                tg.startTone(ToneGenerator.TONE_PROP_ACK, 150)
                Thread.sleep(250)
                tg.release()
            } catch (_: Exception) {
                // 提示音失败不影响主流程
            }
        }.start()
    }

    private fun applyScanMode() {
        val density = resources.displayMetrics.density
        val frame = findViewById<View>(R.id.frame)
        val lp = frame.layoutParams as ConstraintLayout.LayoutParams
        if (scanMode1D) {
            lp.width = (300 * density).toInt()
            lp.height = (120 * density).toInt()
            frame.background = ContextCompat.getDrawable(this, R.drawable.scan_frame_1d)
        } else {
            lp.width = (240 * density).toInt()
            lp.height = (240 * density).toInt()
            frame.background = ContextCompat.getDrawable(this, R.drawable.scan_frame_2d)
        }
        frame.layoutParams = lp
        findViewById<Button>(R.id.modeButton).text =
            if (scanMode1D) "一维码" else "二维码"
    }

    private fun appendResult(value: String) {
        resultText.append("$value\n")
        resultText.setSelection(resultText.length())
        prefs.edit().putString(keyText, resultText.text.toString()).apply()
    }

    private fun copyAll() {
        val text = resultText.text.toString().trim()
        if (text.isEmpty()) {
            Toast.makeText(this, "没有可复制的内容", Toast.LENGTH_SHORT).show()
            return
        }
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("barcodes", text))
        Toast.makeText(this, "已复制 ${text.lines().size} 条结果", Toast.LENGTH_SHORT).show()
    }

    private fun clearAll() {
        resultText.text.clear()
        prefs.edit().putString(keyText, "").apply()
    }

    private fun saveToFile() {
        val content = resultText.text.toString().trim()
        if (content.isEmpty()) {
            Toast.makeText(this, "没有可保存的内容", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, "barcodes_${System.currentTimeMillis()}.txt")
                    put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/BarcodeScanner")
                }
                val uri = contentResolver.insert(
                    MediaStore.Files.getContentUri("external"),
                    values
                )
                if (uri != null) {
                    contentResolver.openOutputStream(uri).use { out ->
                        out?.write(content.toByteArray())
                    }
                    Toast.makeText(this, "已保存到 手机下载/BarcodeScanner", Toast.LENGTH_LONG).show()
                }
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "BarcodeScanner"
                )
                dir.mkdirs()
                File(dir, "barcodes_${System.currentTimeMillis()}.txt").writeText(content)
                Toast.makeText(this, "已保存到 ${dir.absolutePath}", Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "保存失败：${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun toggleFlash() {
        val manager = getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        try {
            val cameraId = manager.cameraIdList.firstOrNull { !it.startsWith("2") }
                ?: manager.cameraIdList.firstOrNull()
                ?: return
            manager.setTorchMode(cameraId, !torchOn)
            torchOn = !torchOn
            flashButton.setImageResource(
                if (torchOn) R.drawable.ic_flash_on else R.drawable.ic_flash_off
            )
        } catch (e: Exception) {
            Toast.makeText(this, "手电筒切换失败：${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun scanFromGallery(uri: Uri) {
        val bitmap = try {
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
        } catch (e: Exception) {
            null
        }
        if (bitmap == null) {
            Toast.makeText(this, "图片读取失败", Toast.LENGTH_SHORT).show()
            return
        }
        val image = InputImage.fromBitmap(bitmap, 0)
        barcodeScanner.process(image)
            .addOnSuccessListener { barcodes ->
                val values = barcodes.mapNotNull { it.rawValue?.takeIf { it.isNotBlank() } }.distinct()
                if (values.isEmpty()) {
                    runOnUiThread {
                        Toast.makeText(this, "这张图里没有识别到条码", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    handleBarcodeValues(values)
                }
            }
            .addOnFailureListener {
                runOnUiThread {
                    Toast.makeText(this, "图片解析失败", Toast.LENGTH_SHORT).show()
                }
            }
    }

    override fun onDestroy() {
        super.onDestroy()
        barcodeScanner.close()
        analysisExecutor.shutdown()
    }
}
