package com.jupiter.barcodescanner

import android.app.AlertDialog
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Size
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.io.File
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var flashButton: ImageButton
    private lateinit var resultsList: RecyclerView
    private lateinit var emptyHint: TextView
    private lateinit var adapter: ResultAdapter

    private var torchOn = false
    private var lastResult = ""
    private var picking = false
    private var scanMode1D = true
    private var camera: Camera? = null
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private val scanner1D = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_CODE_128, Barcode.FORMAT_CODE_39, Barcode.FORMAT_CODE_93,
                Barcode.FORMAT_CODABAR, Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_ITF, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E
            )
            .build()
    )
    private val scanner2D = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
    )
    private val prefs get() = getSharedPreferences("barcode_prefs", Context.MODE_PRIVATE)
    private val keyText = "saved_text"
    private val results = mutableListOf<String>()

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
        flashButton = findViewById(R.id.flashButton)
        resultsList = findViewById(R.id.resultsList)
        emptyHint = findViewById(R.id.emptyHint)
        val modeButton = findViewById<Button>(R.id.modeButton)

        adapter = ResultAdapter { pos ->
            results.removeAt(pos)
            adapter.submit(results.toList())
            persist()
        }
        resultsList.layoutManager = LinearLayoutManager(this)
        resultsList.adapter = adapter
        adapter.submit(loadResults())
        persist()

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

        applyScanMode()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            requestPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun loadResults(): List<String> =
        prefs.getString(keyText, "")?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()

    private fun persist() {
        prefs.edit().putString(keyText, results.joinToString("\n")).apply()
        emptyHint.visibility = if (results.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun addResult(value: String) {
        results.add(value)
        adapter.submit(results.toList())
        persist()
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
                    .setTargetResolution(Size(1920, 1080))
                    .build()
                    .also { it.setAnalyzer(analysisExecutor, ::analyze) }
                provider.unbindAll()
                camera = provider.bindToLifecycle(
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
            val scanner = if (scanMode1D) scanner1D else scanner2D
            scanner.process(image)
                .addOnSuccessListener { barcodes ->
                    handleBarcodeValues(
                        barcodes.mapNotNull { it.rawValue?.takeIf { it.isNotBlank() } }.distinct()
                    )
                }
                .addOnFailureListener { /* 单帧识别失败，忽略 */ }
        }
        imageProxy.close()
    }

    private fun handleBarcodeValues(values: List<String>) {
        if (values.isEmpty() || picking) return
        if (values.size == 1 && values[0] == lastResult) return
        lastResult = values[0]
        beep()
        runOnUiThread { presentConfirm(values) }
    }

    private fun presentConfirm(values: List<String>) {
        picking = true
        var selected = 0
        AlertDialog.Builder(this)
            .setTitle(if (values.size == 1) "识别成功" else "识别到 ${values.size} 个条码，选择一个")
            .setSingleChoiceItems(values.toTypedArray(), 0) { _, which -> selected = which }
            .setPositiveButton("确定加入") { _, _ ->
                picking = false
                addResult(values[selected])
            }
            .setNegativeButton("取消") { _, _ -> picking = false }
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
            lp.width = (320 * density).toInt()
            lp.height = (140 * density).toInt()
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

    private fun copyAll() {
        if (results.isEmpty()) {
            Toast.makeText(this, "没有可复制的内容", Toast.LENGTH_SHORT).show()
            return
        }
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("barcodes", results.joinToString("\n")))
        Toast.makeText(this, "已复制 ${results.size} 条结果", Toast.LENGTH_SHORT).show()
    }

    private fun clearAll() {
        results.clear()
        adapter.submit(results.toList())
        persist()
    }

    private fun saveToFile() {
        if (results.isEmpty()) {
            Toast.makeText(this, "没有可保存的内容", Toast.LENGTH_SHORT).show()
            return
        }
        val content = results.joinToString("\n")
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
        val cam = camera ?: return
        if (!cam.cameraInfo.hasFlashUnit()) {
            Toast.makeText(this, "这台设备没有闪光灯", Toast.LENGTH_SHORT).show()
            return
        }
        torchOn = !torchOn
        cam.cameraControl.enableTorch(torchOn)
        flashButton.setImageResource(
            if (torchOn) R.drawable.ic_flash_on else R.drawable.ic_flash_off
        )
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
        val scanner = if (scanMode1D) scanner1D else scanner2D
        scanner.process(image)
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
        scanner1D.close()
        scanner2D.close()
        analysisExecutor.shutdown()
    }
}
