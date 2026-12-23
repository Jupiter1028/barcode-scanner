package com.jupiter.barcodescanner

import android.Manifest
import android.content.ClipData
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
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) scanFromGallery(uri) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        previewView = findViewById(R.id.previewView)
        resultText = findViewById(R.id.resultText)
        flashButton = findViewById(R.id.flashButton)

        findViewById<ImageButton>(R.id.galleryButton).setOnClickListener {
            pickImage.launch(ActivityResultContracts.PickVisualMediaRequest(ActivityResultContracts.PhotoOrVideo.Photo))
        }
        findViewById<Button>(R.id.copyButton).setOnClickListener { copyAll() }
        findViewById<Button>(R.id.clearButton).setOnClickListener { clearAll() }
        findViewById<Button>(R.id.saveButton).setOnClickListener { saveToFile() }
        flashButton.setOnClickListener { toggleFlash() }

        resultText.setText(prefs.getString(keyText, ""))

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
                    for (barcode in barcodes) {
                        val value = barcode.rawValue
                        if (!value.isNullOrBlank() && value != lastResult) {
                            lastResult = value
                            runOnUiThread { appendResult(value) }
                            break
                        }
                    }
                }
                .addOnFailureListener { /* 单帧识别失败，忽略 */ }
        }
        imageProxy.close()
    }

    private fun appendResult(value: String) {
        resultText.append("$value\n")
        resultText.setSelection(resultText.length)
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
            if (!manager.hasFlashUnit(cameraId)) {
                Toast.makeText(this, "这台设备没有闪光灯", Toast.LENGTH_SHORT).show()
                return
            }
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
        InputImage.fromFilePath(this, uri)
            .addOnSuccessListener { image ->
                barcodeScanner.process(image)
                    .addOnSuccessListener { barcodes ->
                        val value = barcodes.firstOrNull()?.rawValue?.takeIf { it.isNotBlank() }
                        if (value != null) {
                            runOnUiThread { appendResult(value) }
                        } else {
                            runOnUiThread {
                                Toast.makeText(this, "这张图里没有识别到条形码", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    .addOnFailureListener {
                        runOnUiThread {
                            Toast.makeText(this, "图片解析失败", Toast.LENGTH_SHORT).show()
                        }
                    }
            }
            .addOnFailureListener {
                runOnUiThread {
                    Toast.makeText(this, "图片读取失败", Toast.LENGTH_SHORT).show()
                }
            }
    }

    override fun onDestroy() {
        super.onDestroy()
        barcodeScanner.close()
        analysisExecutor.shutdown()
    }
}
