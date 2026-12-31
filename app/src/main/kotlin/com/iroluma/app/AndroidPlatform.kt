package com.iroluma.app

import android.Manifest
import android.content.*
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.SoundPool
import android.net.Uri
import android.os.*
import android.provider.OpenableColumns
import android.provider.Settings
import android.text.format.DateUtils
import android.util.LruCache
import android.view.TextureView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.iroluma.core.look.ShutterSound
import com.iroluma.core.data.*
import com.iroluma.engine.camera.AndroidCameraEngine
import com.iroluma.engine.data.AndroidMediaRepository
import com.iroluma.engine.data.AndroidSettingsRepository
import com.iroluma.engine.media.AndroidExportEngine
import com.iroluma.engine.media.AndroidPlayer
import com.iroluma.engine.media.StillDeveloper
import com.iroluma.core.look.ResolvedLook
import com.iroluma.ui.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import com.iroluma.engine.media.PrintLab
import java.io.File
import kotlin.math.atan2

class AndroidPlatform(private val app: Context, private val scope: CoroutineScope) : AppPlatform {
    private var activity: ComponentActivity? = null
    internal fun currentActivity(): ComponentActivity? = activity
    override val camera = AndroidCameraEngine(app, scope)
    private val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    override val settings = AndroidSettingsRepository(app, storeScope)
    override val media = AndroidMediaRepository(app, storeScope)
    override val exporter = AndroidExportEngine.create(app, scope)
    override val purchases: PurchaseManager = createPurchaseManager(app, scope) { activity }
    override val updates: UpdateManager = createUpdateManager(app, scope) { activity }
    override val unlock: UnlockManager = createUnlockManager(app, scope)
    override val referral: ReferralManager = createReferralManager(app, scope, unlock)
    override val seasons: SeasonFeed = createSeasonFeed(app, scope)
    override val haptics = AndroidHaptics(app)
    override val sounds = AndroidSounds(app)
    override val vault = AndroidBackupVault(app, ::lutFile, ::placeFile, ::pickFile) { send("application/octet-stream") { it } }

    // --- Activité

    private var cameraRequest: ActivityResultLauncher<Array<String>>? = null
    private var micRequest: ActivityResultLauncher<String>? = null
    private var videoPicker: ActivityResultLauncher<PickVisualMediaRequest>? = null
    private var lutPicker: ActivityResultLauncher<Array<String>>? = null
    private var imagePicker: ActivityResultLauncher<PickVisualMediaRequest>? = null
    private var placer: ActivityResultLauncher<String>? = null
    private var pendingPlace: CompletableDeferred<Uri?>? = null
    private var pendingImage: CompletableDeferred<Uri?>? = null
    private var pendingVideo: CompletableDeferred<Uri?>? = null
    private var pendingLut: CompletableDeferred<Uri?>? = null
    private var cameraAsked = false

    fun attach(a: ComponentActivity) {
        activity = a
        a.requestedOrientation = orientation
        cameraRequest = a.registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { cameraAsked = true; refreshPermissions() }
        micRequest = a.registerForActivityResult(ActivityResultContracts.RequestPermission()) { micAnswered = true; refreshPermissions() }
        videoPicker = a.registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { pendingVideo?.complete(it) }
        imagePicker = a.registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { pendingImage?.complete(it) }
        lutPicker = a.registerForActivityResult(ActivityResultContracts.OpenDocument()) { pendingLut?.complete(it) }
        placer = a.registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { pendingPlace?.complete(it) }
        refreshPermissions()
        // Le viseur est l'écran d'accueil : la demande système arrive immédiatement, sans page intermédiaire.
        if (permissions.value.camera == Permission.UNKNOWN) requestCamera()
    }

    fun detach(a: ComponentActivity) { if (activity === a) { activity = null; pendingVideo?.complete(null); pendingImage?.complete(null); pendingLut?.complete(null); pendingPlace?.complete(null) } }
    fun onResume() = refreshPermissions()
    @Suppress("DEPRECATION") fun onRotation(a: ComponentActivity) { camera.setRotation(a.windowManager.defaultDisplay.rotation, landscape(a)) }
    private fun landscape(a: ComponentActivity) = a.resources.configuration.let { it.screenWidthDp > it.screenHeightDp }

    private var micAnswered = false
    private val _permissions = MutableStateFlow(PermissionState())
    override val permissions: StateFlow<PermissionState> = _permissions

    private fun refreshPermissions() {
        fun status(p: String, asked: Boolean) = when {
            ContextCompat.checkSelfPermission(app, p) == PackageManager.PERMISSION_GRANTED -> Permission.GRANTED
            !asked -> Permission.UNKNOWN
            activity?.shouldShowRequestPermissionRationale(p) == true -> Permission.DENIED
            else -> Permission.BLOCKED
        }
        _permissions.value = PermissionState(status(Manifest.permission.CAMERA, cameraAsked), status(Manifest.permission.RECORD_AUDIO, micAnswered))
    }

    override fun requestCamera() {
        val list = buildList { add(Manifest.permission.CAMERA); if (Build.VERSION.SDK_INT <= 28) add(Manifest.permission.WRITE_EXTERNAL_STORAGE) }
        cameraRequest?.launch(list.toTypedArray())
    }
    override fun requestMicrophone() { micRequest?.launch(Manifest.permission.RECORD_AUDIO) }
    override fun openSystemSettings() = start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${app.packageName}".toUri()))
    private fun start(i: Intent) { activity?.startActivity(i) }

    // --- Système

    private val power: SharedFlow<Pair<Int, Boolean>> = callbackFlow {
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent) {
                val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                // Branché et déjà plein : l'éclair reste, le téléphone est bien alimenté.
                val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0 && (status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL)
                if (level >= 0 && scale > 0) trySend(level * 100 / scale to plugged)
            }
        }
        ContextCompat.registerReceiver(app, r, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        awaitClose { app.unregisterReceiver(r) }
    }.shareIn(scope, SharingStarted.WhileSubscribed(2000), 1)
    override val batteryPercent: StateFlow<Int?> = power.map { it.first }.stateIn(scope, SharingStarted.WhileSubscribed(2000), null)
    override val charging: StateFlow<Boolean> = power.map { it.second }.stateIn(scope, SharingStarted.WhileSubscribed(2000), false)

    override val roll: Flow<Float> = callbackFlow {
        val m = app.getSystemService(SensorManager::class.java)
        val s = m.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: m.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        var smooth = Float.NaN
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                // À plat, l'horizon n'a pas de sens : on garde la dernière valeur.
                if (e.values[0] * e.values[0] + e.values[1] * e.values[1] < 6f) return
                @Suppress("DEPRECATION") val turn = (activity?.windowManager?.defaultDisplay?.rotation ?: 0) * 90f
                var a = Math.toDegrees(atan2(e.values[0].toDouble(), e.values[1].toDouble())).toFloat() - turn
                a = ((a + 540f) % 360f) - 180f
                smooth = if (smooth.isNaN() || kotlin.math.abs(a - smooth) > 90) a else smooth + (a - smooth) * .25f
                trySend(-smooth)
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
        }
        if (s != null) m.registerListener(l, s, SensorManager.SENSOR_DELAY_UI)
        awaitClose { m.unregisterListener(l) }
    }.conflate()

    override val reduceMotion get() = Settings.Global.getFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    override val version = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
    override val isDebug = BuildConfig.DEBUG
    override fun nowMs() = System.currentTimeMillis()
    override fun formatDate(ms: Long): String = DateUtils.formatDateTime(activity ?: app, ms, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH)
    override fun formatDay(day: Day): String = java.util.Locale.getDefault().let { l -> java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(l, "dMMM"), l).format(java.util.GregorianCalendar(day.year, day.month - 1, day.day, 12, 0).time) }
    override val systemLanguage: String get() = android.content.res.Resources.getSystem().configuration.locales[0].language
    override suspend fun seasonArt(name: String, side: Int): ImageBitmap? = withContext(Dispatchers.IO) { runCatching { Recipes.bitmap(app, File(PrintLab.artFolder(app), name).toUri(), side)?.asImageBitmap() }.getOrNull() }
    @Suppress("DEPRECATION") override fun freeSpaceBytes() = StatFs(Environment.getExternalStorageDirectory().path).availableBytes
    private val cache = CacheFiles(app.cacheDir).also { c -> val opened = System.currentTimeMillis(); storeScope.launch { c.sweep(opened) } }
    @Suppress("DEPRECATION")
    override suspend fun storage() = withContext(Dispatchers.IO) { StatFs(Environment.getExternalStorageDirectory().path).let { StorageInfo(it.availableBytes, it.totalBytes, cache.sizes()) } }
    override suspend fun clearCache(): Long {
        thumbnails.evictAll()
        val keep = buildSet {
            if (exporter.state.value is ExportState.Running) add(CacheKind.EXPORTS)
            if (!updates.forget()) add(CacheKind.UPDATES)
            if (vault.sending || copying) add(CacheKind.SHARED)
        }
        return withContext(Dispatchers.IO) { cache.clear(keep) }
    }
    private var orientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    override fun holdDisplay(viewfinder: Boolean, recording: Boolean) {
        // Au viseur, l'image suit le téléphone même si la rotation automatique est coupée, comme sur tout appareil photo.
        orientation = when { recording -> ActivityInfo.SCREEN_ORIENTATION_LOCKED; viewfinder -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR; else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
        val a = activity ?: return
        a.requestedOrientation = orientation
    }

    // --- Médias

    private val thumbnails = LruCache<String, ImageBitmap>(80)
    override suspend fun thumbnail(uri: String): ImageBitmap? = thumbnails[uri] ?: withContext(Dispatchers.IO) {
        try {
            val u = uri.toUri()
            val bmp: Bitmap? = if (Build.VERSION.SDK_INT >= 29 && u.authority == "media" && !uri.contains("picker")) app.contentResolver.loadThumbnail(u, android.util.Size(384, 384), null)
            else if (isImage(u)) Recipes.bitmap(app, u, 384)
            else retriever(u) { if (Build.VERSION.SDK_INT >= 27) it.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 384, 384) else it.frameAtTime }
            bmp?.asImageBitmap()?.also { thumbnails.put(uri, it) }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
    }

    private fun <T> retriever(uri: Uri, block: (MediaMetadataRetriever) -> T): T {
        val r = MediaMetadataRetriever()
        try { r.setDataSource(app, uri); return block(r) } finally { r.release() }
    }

    override suspend fun photo(uri: String, side: Int): ImageBitmap? = withContext(Dispatchers.IO) { runCatching { Recipes.bitmap(app, uri.toUri(), side)?.asImageBitmap() }.getOrNull() }
    private fun isImage(u: Uri) = u.scheme == "file" && u.path?.endsWith(".jpg") == true || app.contentResolver.getType(u)?.startsWith("image/") == true

    override fun player(uri: String, develop: Boolean): PlayerController = AndroidPlayer(app, uri, develop)

    override fun shareText(text: String) = start(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
    override fun pasteText(): String? = app.getSystemService(android.content.ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(app)?.toString()
    override fun openLink(url: String) { try { start(Intent(Intent.ACTION_VIEW, url.toUri())) } catch (e: android.content.ActivityNotFoundException) { shareText(url) } }

    override fun share(uri: String) = share(uri, null)
    private fun share(uri: String, to: String?) {
        val u = uri.toUri()
        val i = Intent(Intent.ACTION_SEND).setType(if (isImage(u)) "image/jpeg" else "video/mp4").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).setPackage(to)
        i.clipData = ClipData.newRawUri(null, u)
        // Un réseau peut proposer plusieurs entrées (fil, story, message) : le choix reste offert à chaque fois.
        start(Intent.createChooser(i, null))
    }

    override fun shareTargets(photo: Boolean): List<ShareTarget> = SOCIAL.mapNotNull { id ->
        val i = Intent(Intent.ACTION_SEND).setType(if (photo) "image/jpeg" else "video/mp4").setPackage(id)
        if (app.packageManager.queryIntentActivities(i, 0).isEmpty()) null
        else runCatching { app.packageManager.run { ShareTarget(id, getApplicationLabel(getApplicationInfo(id, 0)).toString()) } }.getOrNull()
    }
    override fun publish(uri: String, target: ShareTarget) = share(uri, target.id)

    private var copying = false
    override suspend fun signedCopy(m: MediaEntry, look: ResolvedLook, progress: (Float) -> Unit): String? {
        copying = true
        try { return SignedCopy(app).make(m, look, progress)?.toString() } finally { copying = false }
    }

    override suspend fun pickVideo(): PickedVideo? {
        val launcher = videoPicker ?: return null
        pendingVideo?.complete(null)
        val d = CompletableDeferred<Uri?>().also { pendingVideo = it }
        launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
        val uri = d.await() ?: return null
        runCatching { app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        return withContext(Dispatchers.IO) {
            val size = query(uri, OpenableColumns.SIZE)?.toLongOrNull() ?: 0
            try {
                retriever(uri) { r ->
                    fun n(k: Int) = r.extractMetadata(k)?.toLongOrNull() ?: 0
                    val w = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt(); val h = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt()
                    val turned = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 == 90L
                    PickedVideo(uri.toString(), n(MediaMetadataRetriever.METADATA_KEY_DURATION), size, if (turned) h else w, if (turned) w else h, System.currentTimeMillis())
                }
            } catch (e: Exception) { PickedVideo(uri.toString(), 0, 0, 0, 0, 0) }
        }
    }

    private fun query(uri: Uri, column: String): String? = runCatching {
        app.contentResolver.query(uri, arrayOf(column), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()

    private suspend fun pickImage(): Uri? {
        val launcher = imagePicker ?: return null
        pendingImage?.complete(null)
        val d = CompletableDeferred<Uri?>().also { pendingImage = it }
        launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        return d.await()
    }

    /** Aucun type MIME officiel pour .cube ni .iroluma : le contenu est validé par l'analyseur. */
    private suspend fun pickFile(): Uri? {
        val launcher = lutPicker ?: return null
        pendingLut?.complete(null)
        val d = CompletableDeferred<Uri?>().also { pendingLut = it }
        launcher.launch(arrayOf("*/*"))
        return d.await()
    }

    /** La personne choisit l'endroit : téléphone, carte, clé USB ou service qu'elle a installé. */
    private suspend fun placeFile(name: String): Uri? {
        val launcher = placer ?: return null
        pendingPlace?.complete(null)
        val d = CompletableDeferred<Uri?>().also { pendingPlace = it }
        launcher.launch(name)
        return d.await()
    }

    // --- Recettes

    override fun clock(ms: Long) = com.iroluma.engine.gl.FilmRenderer.clock(ms)
    override fun qr(text: String) = Recipes.qr(text)
    override suspend fun pickRecipe(image: Boolean): String? {
        val uri = (if (image) pickImage() else pickFile()) ?: return null
        return withContext(Dispatchers.IO) { Recipes.read(app, uri) }
    }
    override suspend fun developPhoto(look: ResolvedLook, width: Int, height: Int): ImageBitmap? {
        val uri = pickImage() ?: return null
        return withContext(Dispatchers.IO) {
            try { Recipes.photo(app, uri, width, height)?.let { StillDeveloper.develop(it, look).asImageBitmap() } } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
        }
    }
    override fun shareImage(image: ImageBitmap, name: String) = send("image/png") { Recipes.shareable(app, "$name.png") { image.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) } }
    override suspend fun saveImage(image: ImageBitmap, name: String) = withContext(Dispatchers.IO) { Recipes.saveToGallery(app, image.asAndroidBitmap(), name) }
    override fun shareRecipeFile(name: String, text: String) = send("application/x-iroluma") { Recipes.shareable(app, name) { it.write(text.encodeToByteArray()) } }

    private fun send(type: String, file: () -> Uri) {
        scope.launch {
            val u = withContext(Dispatchers.IO) { runCatching(file).getOrNull() } ?: return@launch
            val i = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            i.clipData = ClipData.newRawUri(null, u)
            start(Intent.createChooser(i, null))
        }
    }

    override suspend fun pickLut(): Pair<String, String>? {
        val uri = pickFile() ?: return null
        return withContext(Dispatchers.IO) {
            val name = query(uri, OpenableColumns.DISPLAY_NAME)?.substringBeforeLast('.')?.take(40) ?: "LUT"
            val text = runCatching {
                app.contentResolver.openInputStream(uri)?.use { s ->
                    // Une LUT 65³ en texte reste sous 12 Mo ; au-delà, ce n'est pas un .cube.
                    val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(64 * 1024)
                    while (out.size() < 12_000_000) { val n = s.read(buf); if (n < 0) break; out.write(buf, 0, n) }
                    out.toString("UTF-8")
                }
            }.getOrNull().orEmpty()
            name to text
        }
    }

    private fun lutFile(id: String) = File(File(app.filesDir, "luts").apply { mkdirs() }, "$id.cube")
    override suspend fun saveLut(id: String, text: String) = withContext(Dispatchers.IO) { lutFile(id).writeText(text) }
    override suspend fun readLut(id: String): String? = withContext(Dispatchers.IO) { lutFile(id).takeIf { it.exists() }?.readText() }

    // --- Surfaces

    @Composable
    override fun Viewfinder(modifier: Modifier) {
        val owner = LocalContext.current.findActivity() ?: return
        val view = remember(owner) {
            PreviewView(owner).apply {
                // TextureView : suit sans décalage les animations et coins arrondis du boîtier.
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FIT_CENTER
                setBackgroundColor(android.graphics.Color.BLACK)
            }
        }
        DisposableEffect(view) {
            @Suppress("DEPRECATION") camera.attach(owner, view, owner.windowManager.defaultDisplay.rotation, landscape(owner))
            onDispose { camera.detach(view) }
        }
        AndroidView({ view }, modifier)
    }

    @Composable
    override fun VideoSurface(player: PlayerController, modifier: Modifier) {
        val p = player as AndroidPlayer
        AndroidView({ TextureView(it).also(p::attach) }, modifier, onRelease = p::detach)
    }

    @Composable
    override fun OnBack(enabled: Boolean, action: () -> Unit) = BackHandler(enabled, action)
}

/** Réseaux proposés d'un geste. Les mêmes sont déclarés dans le manifeste, sans quoi Android les cache. */
private val SOCIAL = listOf("com.instagram.android", "com.facebook.katana")

private fun Context.findActivity(): ComponentActivity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is ComponentActivity) return c; c = c.baseContext }
    return null
}

class AndroidHaptics(app: Context) : HapticFeedbackManager {
    private val vibrator: Vibrator? = (if (Build.VERSION.SDK_INT >= 31) app.getSystemService(VibratorManager::class.java)?.defaultVibrator
    else @Suppress("DEPRECATION") app.getSystemService(Vibrator::class.java))?.takeIf { it.hasVibrator() }

    private fun play(effect: Int, ms: Long, amplitude: Int) {
        val v = vibrator ?: return
        v.vibrate(if (Build.VERSION.SDK_INT >= 29) VibrationEffect.createPredefined(effect) else VibrationEffect.createOneShot(ms, amplitude))
    }
    override fun tick() = play(2 /* EFFECT_TICK */, 8, 60)
    override fun click() = play(0 /* EFFECT_CLICK */, 14, 110)
    override fun shutter() = play(5 /* EFFECT_HEAVY_CLICK */, 28, 200)
}

class AndroidSounds(private val app: Context) : SoundManager {
    private var pool: SoundPool? = null
    private var click = 0; private val shutters = java.util.EnumMap<ShutterSound, Int>(ShutterSound::class.java)
    override fun load() {
        if (pool != null) return
        val p = SoundPool.Builder().setMaxStreams(3).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
        click = p.load(app, R.raw.click, 1); for (s in ShutterSound.entries) resource(s)?.let { shutters[s] = p.load(app, it, 1) }; pool = p
    }
    override fun click() { pool?.play(click, .35f, .35f, 1, 0, 1f) }
    override fun shutter(sound: ShutterSound) { shutters[sound]?.let { pool?.play(it, .8f, .8f, 2, 0, 1f) } }
    private fun resource(s: ShutterSound) = when (s) {
        ShutterSound.REFLEX -> R.raw.shutter_reflex
        ShutterSound.RANGEFINDER -> R.raw.shutter_rangefinder
        ShutterSound.MEDIUM -> R.raw.shutter_medium
        ShutterSound.INSTANT -> R.raw.shutter_instant
        ShutterSound.BOOTH -> R.raw.shutter_booth
        ShutterSound.CINE -> R.raw.shutter_cine
        ShutterSound.CAMCORDER -> R.raw.shutter_camcorder
        ShutterSound.DIGITAL -> R.raw.shutter_digital
        ShutterSound.NONE -> null
    }
}
