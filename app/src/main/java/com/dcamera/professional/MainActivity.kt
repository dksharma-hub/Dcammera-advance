package com.dcamera.professional

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Bg = Color(0xFF080A0F)
private val Panel = Color(0xFF151A23)
private val Panel2 = Color(0xFF202734)
private val Accent = Color(0xFFC4F078)
private val Muted = Color(0xFF9AA5B5)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(8, 10, 15)
        window.navigationBarColor = android.graphics.Color.rgb(8, 10, 15)
        setContent { DCameraApp() }
    }
}

@Composable
private fun DCameraApp() {
    val context = LocalContext.current
    var tab by remember { mutableStateOf("Camera") }
    var cameraPermission by remember { mutableStateOf(hasPermission(context, Manifest.permission.CAMERA)) }
    var audioPermission by remember { mutableStateOf(hasPermission(context, Manifest.permission.RECORD_AUDIO)) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        cameraPermission = result[Manifest.permission.CAMERA] == true || hasPermission(context, Manifest.permission.CAMERA)
        audioPermission = result[Manifest.permission.RECORD_AUDIO] == true || hasPermission(context, Manifest.permission.RECORD_AUDIO)
    }
    MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = Panel, onPrimary = Bg, onBackground = Color.White, onSurface = Color.White)) {
        Scaffold(containerColor = Bg, bottomBar = {
            NavigationBar(containerColor = Color(0xFF10141C), contentColor = Color.White) {
                listOf("Camera", "Pro", "Gallery", "Settings", "About").forEach { item ->
                    val icon = when (item) {
                        "Camera" -> Icons.Default.CameraAlt
                        "Pro" -> Icons.Default.Tune
                        "Gallery" -> Icons.Default.PhotoLibrary
                        "Settings" -> Icons.Default.Settings
                        else -> Icons.Default.Person
                    }
                    NavigationBarItem(selected = tab == item, onClick = { tab = item }, icon = { Icon(icon, item) }, label = { Text(item, fontSize = 10.sp) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = Accent, selectedTextColor = Accent, indicatorColor = Color(0xFF293421), unselectedIconColor = Muted, unselectedTextColor = Muted))
                }
            }
        }) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when (tab) {
                    "Camera" -> CameraScreen(cameraPermission, audioPermission) {
                        permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
                    }
                    "Pro" -> ProScreen()
                    "Gallery" -> GalleryScreen()
                    "Settings" -> SettingsScreen()
                    else -> AboutScreen()
                }
            }
        }
    }
}

private fun hasPermission(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

@Composable
private fun CameraScreen(cameraPermission: Boolean, audioPermission: Boolean, requestPermission: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context).apply {
        scaleType = PreviewView.ScaleType.FILL_CENTER
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
    } }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var videoMode by remember { mutableStateOf(false) }
    var frontCamera by remember { mutableStateOf(false) }
    var flashOn by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var maxZoom by remember { mutableFloatStateOf(1f) }
    var showGrid by remember { mutableStateOf(true) }
    var showExposure by remember { mutableStateOf(false) }
    var exposureIndex by remember { mutableIntStateOf(0) }
    var proEngine by remember { mutableStateOf<ProCameraEngine?>(null) }
    var proCaps by remember { mutableStateOf<ProCameraCapabilities?>(null) }

    fun applyZoom(value: Float) {
        val limit = minOf(maxZoom, 30f).coerceAtLeast(1f)
        zoom = value.coerceIn(1f, limit)
        camera?.cameraControl?.setZoomRatio(zoom)
    }

    fun bindCamera() {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val provider = future.get()
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                val capture = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build()
                val recorder = Recorder.Builder().setQualitySelector(QualitySelector.from(Quality.UHD, FallbackStrategy.lowerQualityOrHigherThan(Quality.FHD))).build()
                val video = VideoCapture.withOutput(recorder)
                val selector = if (frontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                provider.unbindAll()
                val bound = provider.bindToLifecycle(lifecycleOwner, selector, preview, capture, video)
                imageCapture = capture
                videoCapture = video
                camera = bound
                proEngine = ProCameraEngine(bound)
                proCaps = proEngine?.capabilities()
                maxZoom = minOf(bound.cameraInfo.zoomState.value?.maxZoomRatio ?: 1f, 30f).coerceAtLeast(1f)
                applyZoom(zoom.coerceAtMost(maxZoom))
                exposureIndex = bound.cameraInfo.exposureState.exposureCompensationIndex
            } catch (e: Exception) {
                Toast.makeText(context, "Camera unavailable: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }, ContextCompat.getMainExecutor(context))
    }

    LaunchedEffect(cameraPermission, frontCamera) { if (cameraPermission) bindCamera() }

    if (!cameraPermission) {
        Box(Modifier.fillMaxSize().background(Bg), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(24.dp)) {
                Icon(Icons.Default.CameraAlt, null, tint = Accent, modifier = Modifier.size(56.dp))
                Text("Camera permission required", color = Color.White, fontSize = 20.sp)
                Text("D.Cammera needs camera access to capture photos and videos.", color = Muted)
                Button(onClick = requestPermission, colors = ButtonDefaults.buttonColors(containerColor = Accent)) { Text("Grant Permission", color = Bg) }
            }
        }
        return
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        if (showGrid) CameraGrid(Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().padding(horizontal = 15.dp, vertical = 12.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("D.Cammera", color = Color.White, fontSize = 22.sp)
                    Text("CAPTURE BEYOND LIMITS", color = Muted, fontSize = 9.sp, letterSpacing = 2.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RoundIcon(if (flashOn) Icons.Default.FlashOn else Icons.Default.FlashOff, "Flash") {
                        flashOn = !flashOn
                        imageCapture?.flashMode = if (flashOn) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
                    }
                    RoundIcon(if (showGrid) Icons.Default.GridOn else Icons.Default.GridOff, "Grid") { showGrid = !showGrid }
                    RoundIcon(Icons.Default.Exposure, "Exposure") { showExposure = !showExposure }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (showExposure) {
                    val range = camera?.cameraInfo?.exposureState?.exposureCompensationRange
                    if (range != null && range.lower != range.upper) {
                        Text("EXPOSURE  ${exposureIndex}", color = Color.White, fontSize = 11.sp)
                        Slider(value = exposureIndex.toFloat(), onValueChange = { value ->
                            exposureIndex = value.toInt()
                            camera?.cameraControl?.setExposureCompensationIndex(exposureIndex)
                        }, valueRange = range.lower.toFloat()..range.upper.toFloat(), colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent))
                    } else Text("Exposure compensation unavailable", color = Muted, fontSize = 11.sp)
                }
                Text("ZOOM  ${String.format(Locale.US, "%.1f", zoom)}x  •  MAX ${String.format(Locale.US, "%.0f", maxZoom)}x", color = Color.White, fontSize = 11.sp, letterSpacing = 1.sp)
                Slider(value = zoom, onValueChange = { applyZoom(it) }, valueRange = 1f..maxZoom.coerceAtLeast(1.01f), colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent, inactiveTrackColor = Color(0xFF777777)))
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf(1f, 2f, 5f, 10f, 20f, 30f).filter { it <= maxZoom + 0.01f }.forEach { factor ->
                        Surface(shape = CircleShape, color = if (kotlin.math.abs(zoom - factor) < 0.6f) Accent else Color(0xCC111720), onClick = { applyZoom(factor) }) {
                            Text("${factor.toInt()}x", Modifier.padding(horizontal = 11.dp, vertical = 8.dp), color = if (kotlin.math.abs(zoom - factor) < 0.6f) Bg else Color.White, fontSize = 11.sp)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { videoMode = false }) { Text("PHOTO", color = if (!videoMode) Accent else Color.White) }
                    TextButton(onClick = { videoMode = true }) { Text("VIDEO", color = if (videoMode) Accent else Color.White) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    RoundIcon(Icons.Default.PhotoLibrary, "Gallery") { openGallery(context) }
                    Surface(modifier = Modifier.size(76.dp).clickable {
                        if (videoMode) {
                            if (!isRecording) startRecording(context, videoCapture, audioPermission, { recording = it; isRecording = true }, { isRecording = false })
                            else { recording?.stop(); recording = null; isRecording = false }
                        } else takePhoto(context, imageCapture)
                    }, shape = CircleShape, color = if (isRecording) Color(0xFFFF5252) else Color.White) {
                        Box(contentAlignment = Alignment.Center) { Surface(Modifier.size(if (isRecording) 30.dp else 58.dp), shape = if (isRecording) RoundedCornerShape(8.dp) else CircleShape, color = if (isRecording) Color.White else Accent) {} }
                    }
                    RoundIcon(Icons.Default.Cameraswitch, "Switch camera") { if (!isRecording) { frontCamera = !frontCamera; zoom = 1f } }
                }
                Text(if (isRecording) "● RECORDING" else "${if (videoMode) "VIDEO" else "PHOTO"}  •  ${if (frontCamera) "FRONT" else "REAR"}", color = if (isRecording) Color.Red else Muted, fontSize = 10.sp, letterSpacing = 1.5.sp, modifier = Modifier.padding(top = 9.dp))
            }
        }
    }
}

@Composable
private fun CameraGrid(modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val stroke = 1.dp.toPx()
        for (i in 1..2) {
            val x = size.width * i / 3f
            val y = size.height * i / 3f
            drawLine(Color.White.copy(alpha = 0.28f), androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, size.height), stroke)
            drawLine(Color.White.copy(alpha = 0.28f), androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), stroke)
        }
    }
}

@Composable
private fun RoundIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    Surface(shape = CircleShape, color = Color(0xCC111720), modifier = Modifier.size(40.dp).clickable(onClick = onClick)) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, description, tint = Color.White, modifier = Modifier.size(19.dp)) }
    }
}

private fun takePhoto(context: Context, capture: ImageCapture?) {
    if (capture == null) { Toast.makeText(context, "Camera is starting", Toast.LENGTH_SHORT).show(); return }
    val name = "DCAM_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.jpg"
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
        if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/D.Cammera")
    }
    val output = ImageCapture.OutputFileOptions.Builder(context.contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values).build()
    capture.takePicture(output, ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageSavedCallback {
        override fun onImageSaved(result: ImageCapture.OutputFileResults) { Toast.makeText(context, "Photo saved to Pictures/D.Cammera", Toast.LENGTH_SHORT).show() }
        override fun onError(exception: ImageCaptureException) { Toast.makeText(context, "Capture failed: ${exception.message}", Toast.LENGTH_LONG).show() }
    })
}

private fun startRecording(context: Context, video: VideoCapture<Recorder>?, audioPermission: Boolean, onStarted: (Recording) -> Unit, onStopped: () -> Unit) {
    if (video == null) { Toast.makeText(context, "Video camera is starting", Toast.LENGTH_SHORT).show(); return }
    if (!audioPermission) { Toast.makeText(context, "Grant microphone permission, then try recording again", Toast.LENGTH_LONG).show(); return }
    val name = "DCAM_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.mp4"
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
        if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/D.Cammera")
    }
    val output = MediaStoreOutputOptions.Builder(context.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI).setContentValues(values).build()
    try {
        val active = video.output.prepareRecording(context, output).withAudioEnabled().start(ContextCompat.getMainExecutor(context)) { event ->
            when (event) {
                is VideoRecordEvent.Finalize -> { onStopped(); Toast.makeText(context, if (event.hasError()) "Video recording failed" else "Video saved to Movies/D.Cammera", Toast.LENGTH_SHORT).show() }
            }
        }
        onStarted(active)
    } catch (e: SecurityException) { Toast.makeText(context, "Microphone permission is required", Toast.LENGTH_LONG).show() }
}

private fun openGallery(context: Context) {
    val intent = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*"; addCategory(Intent.CATEGORY_OPENABLE) }
    try { context.startActivity(Intent.createChooser(intent, "Choose a photo")) }
    catch (_: Exception) { Toast.makeText(context, "No gallery app found", Toast.LENGTH_SHORT).show() }
}

@Composable
private fun ProScreen() {
    val context = LocalContext.current
    val report = remember { getCameraReport(context) }
    Column(Modifier.fillMaxSize().background(Bg).padding(20.dp)) {
        Text("PRO CAMERA", color = Accent, fontSize = 12.sp, letterSpacing = 2.sp)
        Text("Hardware intelligence", color = Color.White, fontSize = 26.sp)
        Text("Real capabilities reported by your phone", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 5.dp, bottom = 16.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { InfoCard("Detected camera hardware", report) }
            item { InfoCard("30x Zoom", "The camera screen offers up to 30x digital zoom only when the selected camera reports that zoom range. Actual optical zoom depends on your phone's physical lenses. High digital zoom may reduce image quality.") }
            item { InfoCard("Manual controls", "The current build provides live zoom and exposure compensation controls. Full manual ISO, shutter speed, focus distance and white-balance capture-request controls are not yet implemented in this package; availability also depends on Camera2 hardware support.") }
            item { InfoCard("RAW / DNG and HDR", "RAW/DNG and advanced HDR capture are not enabled in this build. The capability report below indicates whether the camera advertises RAW support.") }
            item { InfoCard("Video", "Video capture uses CameraX Recorder with a compatible quality fallback. Actual maximum resolution and frame rate depend on the device.") }
        }
    }
}

private fun getCameraReport(context: Context): String = try {
    val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    manager.cameraIdList.joinToString("\n\n") { id ->
        val c = manager.getCameraCharacteristics(id)
        val facing = when (c.get(CameraCharacteristics.LENS_FACING)) {
            CameraCharacteristics.LENS_FACING_FRONT -> "Front"
            CameraCharacteristics.LENS_FACING_BACK -> "Rear"
            else -> "External / Other"
        }
        val level = when (c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL 3"
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
            else -> "Unknown"
        }
        val iso = c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)?.let { "${it.lower}–${it.upper}" } ?: "Not reported"
        val exposure = c.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)?.let { "${it.lower / 1_000_000}–${it.upper / 1_000_000} ms" } ?: "Not reported"
        val raw = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW) == true
        "Camera $id • $facing\nHardware level: $level\nISO range: $iso\nExposure range: $exposure\nRAW advertised: ${if (raw) "Yes" else "No"}"
    }
} catch (e: Exception) { "Unable to read camera characteristics: ${e.localizedMessage}" }

@Composable
private fun GalleryScreen() {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().background(Bg).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("YOUR MEDIA", color = Accent, fontSize = 12.sp, letterSpacing = 2.sp)
        Text("Gallery", color = Color.White, fontSize = 28.sp)
        Text("D.Cammera saves captured photos and videos locally.", color = Muted, fontSize = 13.sp)
        InfoCard("Photo folder", "Pictures/D.Cammera")
        InfoCard("Video folder", "Movies/D.Cammera")
        Button(onClick = { openGallery(context) }, colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
            Icon(Icons.Default.PhotoLibrary, null, tint = Bg); Spacer(Modifier.width(8.dp)); Text("Browse photos", color = Bg)
        }
        Text("Use your device gallery to view, edit, share or delete captured media.", color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun SettingsScreen() {
    Column(Modifier.fillMaxSize().background(Bg).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("PREFERENCES", color = Accent, fontSize = 12.sp, letterSpacing = 2.sp)
        Text("Settings", color = Color.White, fontSize = 28.sp)
        InfoCard("Application", "D.Cammera • Version 1.1.0\nCapture Beyond Limits.")
        InfoCard("Zoom", "Up to 30x digital zoom is offered only up to the active camera's reported maximum. It is not a promise of 30x optical zoom.")
        InfoCard("Photo storage", "Pictures/D.Cammera")
        InfoCard("Video storage", "Movies/D.Cammera")
        InfoCard("Privacy", "Camera media is saved locally. No account, cloud upload or online service is required for core capture.")
        InfoCard("Compatibility", "Android 8.0 or newer is configured as minimum. Actual camera features depend on each device.")
        InfoCard("App Author", "Dk.shrma\nPhone: 7903544745")
    }
}

@Composable
private fun AboutScreen() {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().background(Bg).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(16.dp))
        Image(painter = painterResource(R.drawable.author_dk_sharma), contentDescription = "D.Cammera author portrait", contentScale = ContentScale.Crop,
            modifier = Modifier.size(154.dp).clip(CircleShape))
        Spacer(Modifier.height(18.dp))
        Text("D.Cammera", color = Color.White, fontSize = 28.sp)
        Text("CAPTURE BEYOND LIMITS", color = Accent, fontSize = 10.sp, letterSpacing = 2.sp)
        Spacer(Modifier.height(24.dp))
        Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(20.dp)).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("APP AUTHOR", color = Muted, fontSize = 11.sp, letterSpacing = 2.sp)
            Spacer(Modifier.height(8.dp))
            Text("Dk.shrma", color = Color.White, fontSize = 25.sp)
            Text("Founder & Developer", color = Accent, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Phone, null, tint = Accent)
                Spacer(Modifier.width(9.dp))
                Text("7903544745", color = Color.White, fontSize = 17.sp)
            }
            Spacer(Modifier.height(14.dp))
            Button(onClick = {
                try { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:7903544745"))) }
                catch (_: Exception) { Toast.makeText(context, "Unable to open dialer", Toast.LENGTH_SHORT).show() }
            }, colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
                Icon(Icons.Default.Call, null, tint = Bg); Spacer(Modifier.width(8.dp)); Text("Contact Author", color = Bg)
            }
        }
        Spacer(Modifier.height(18.dp))
        Text("A professional photography and videography experience for Android.", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.weight(1f))
        Text("Version 1.1.0 • Made with passion", color = Muted, fontSize = 11.sp)
    }
}

@Composable
private fun InfoCard(title: String, body: String) {
    Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(16.dp)) {
        Text(title, color = Accent, fontSize = 15.sp)
        Text(body, color = Color(0xFFD5D9E1), fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp))
    }
}
