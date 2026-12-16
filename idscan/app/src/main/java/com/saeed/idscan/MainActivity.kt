package com.saeed.idscan
import android.content.ClipData
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.PointF
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import java.io.File
import kotlin.concurrent.thread
class MainActivity : AppCompatActivity() {
    private lateinit var frontThumb: ImageView
    private lateinit var backThumb: ImageView
    private lateinit var frontEdit: Button
    private lateinit var backEdit: Button
    private lateinit var preview: ZoomableImageView
    private lateinit var status: TextView
    private lateinit var buildBtn: Button
    private lateinit var actions: LinearLayout
    private lateinit var waActions: LinearLayout
    private lateinit var addBackBtn: Button
    private lateinit var previewTitle: TextView
    private lateinit var slotsContainer: LinearLayout
    private lateinit var singleContainer: LinearLayout
    private lateinit var modeTwoBtn: Button
    private val sheetButtons = ArrayList<View>()
    /** Mean brightness under which a photo counts as black. */
    private val DARK_LUMA = 12f

    /** A card-shaped rectangle in the middle, used when no outline was found at all. */
    private fun centreQuad(w: Int, h: Int): List<PointF> {
        val aspect = 85.6f / 53.98f
        var cw = w * 0.82f
        if (cw / aspect > h * 0.82f) cw = h * 0.82f * aspect
        val ch = cw / aspect
        val cx = w / 2f
        val cy = h / 2f
        return listOf(
            PointF(cx - cw / 2f, cy - ch / 2f),
            PointF(cx + cw / 2f, cy - ch / 2f),
            PointF(cx + cw / 2f, cy + ch / 2f),
            PointF(cx - cw / 2f, cy + ch / 2f)
        )
    }

    private fun filterMode(): Int = getSharedPreferences("idscan", MODE_PRIVATE).getInt("filter", 0)

    private fun filterLabel(): String =
        listOf("ملوّن", "أبيض وأسود", "مستند").getOrElse(filterMode() % 3) { "ملوّن" }

    private fun printPage() {
        val jpeg = pageJpeg
        if (jpeg == null || !jpeg.exists()) {
            Toast.makeText(this, "اعمل صفحة الأول", Toast.LENGTH_SHORT).show()
            return
        }
        thread {
            try {
                val bmp = ThumbCache.decodeFile(jpeg, 2000) ?: return@thread
                runOnUiThread {
                    try {
                        val helper = androidx.print.PrintHelper(this)
                        helper.scaleMode = androidx.print.PrintHelper.SCALE_MODE_FIT
                        helper.colorMode = androidx.print.PrintHelper.COLOR_MODE_COLOR
                        helper.printBitmap("S can - " + jpeg.name, bmp)
                    } catch (t: Throwable) {
                        recordError(t)
                        Toast.makeText(this, "الطباعة مش متاحة", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (t: Throwable) {
                recordError(t)
                runOnUiThread { Toast.makeText(this, "الطباعة مش متاحة", Toast.LENGTH_SHORT).show() }
            }
        }
    }

    private fun requestUnlock() {
        try {
            val km = getSystemService(android.app.KeyguardManager::class.java)
            val intent = km?.createConfirmDeviceCredentialIntent("S can", "افتح التطبيق")
            if (intent != null) lockLauncher.launch(intent)
        } catch (t: Throwable) {
            recordError(t)
        }
    }

    private var tabViews: List<View> = emptyList()
    private val tabButtons = ArrayList<TextView>()
    private lateinit var diag: TextView
    private lateinit var zoomRow: LinearLayout
    private lateinit var dataRow: View
    private lateinit var filterLabel: TextView
    private val ocrBySlot = arrayOfNulls<CardOcr>(2)
    private lateinit var settingsBox: LinearLayout
    private lateinit var sheetStatus: TextView
    private lateinit var homeCount: TextView
    private lateinit var storedBox: LinearLayout
    private var errorCopy: Button? = null
    private var lastErrorText: String = ""
    private lateinit var searchInput: EditText
    private lateinit var nameInput: EditText
    private lateinit var idInput: EditText
    private lateinit var mobileInput: EditText
    private lateinit var modeOneBtn: Button
    private val batchCards = ArrayList<String>()
    private val cardPaths = arrayOfNulls<String>(2)
    private val sourceUris = arrayOfNulls<String>(2)
    private val sourceQuads = arrayOfNulls<List<PointF>>(2)
    private var pendingSlot = 0
    private var singleMode = false
    private var cameraFile: File? = null
    private var pageJpeg: File? = null
    private var pagePdf: File? = null
    private var frontTilt = 0f
    private var backTilt = 0f
    private var whitePage = false
    private var sheetIndex = 0
    private val scanCameraLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                val source = result.data?.getStringExtra(ScanCameraActivity.EXTRA_OUT)
                if (!source.isNullOrEmpty()) onSourcePicked(source)
            } else {
                status.text = ""
            }
        }
    private val batchLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                val paths = result.data?.getStringArrayListExtra(ScanCameraActivity.EXTRA_LIST)
                if (!paths.isNullOrEmpty()) processBatch(paths) else status.text = ""
            } else {
                status.text = ""
            }
        }
    private val lockLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != RESULT_OK) finish()
        }
    private val galleryLauncher = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onSourcePicked(uri.toString())
    }
    private val cameraLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = cameraFile
        if (ok && file != null && file.length() > 0) onSourcePicked(file.absolutePath)
        else status.text = ""
    }
    private val cropLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val out = result.data?.getStringExtra(CropActivity.EXTRA_OUT)
            if (out != null) {
                cardPaths[pendingSlot] = out
                refreshSlot(pendingSlot)
                updateBuildState()
            }
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyTheme()
        sheetIndex = getSharedPreferences("idscan", MODE_PRIVATE).getInt("sheet", 0)
        if (sheetIndex !in PageComposer.SHEETS.indices) sheetIndex = 0
        sheetIndex = getSharedPreferences("idscan", MODE_PRIVATE).getInt("sheet", 0)
        if (sheetIndex !in PageComposer.SHEETS.indices) sheetIndex = 0
        setContentView(buildUi())
        // OpenCV and the encrypted sheet file are both slow; never on the UI thread
        thread { CardDetector.ensureLoaded() }
        SheetStore.warm(this) { refreshStoredCards() }
        updateBuildState()
    }
    // ---------- UI ----------
    private var C_BG = Color.parseColor("#F6F8F7")
    private var C_SURF = Color.WHITE
    private var C_PRI = Color.parseColor("#12A66A")
    private var C_PRI_D = Color.parseColor("#0A7C4E")
    private var C_TXT = Color.parseColor("#12211C")
    private var C_MUT = Color.parseColor("#6B7B75")
    private var C_BORD = Color.parseColor("#E3EAE7")
    private var C_SOFT = Color.parseColor("#EAF6F0")
    private var C_ON_PRI = Color.WHITE
    private fun themeMode(): String =
        getSharedPreferences("idscan", MODE_PRIVATE).getString("theme", "light") ?: "light"
    private fun isDarkTheme(): Boolean = when (themeMode()) {
        "dark" -> true
        "system" -> (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        else -> false
    }
    /** Light and dark palettes; both follow the approved mockup. */
    private fun applyTheme() {
        if (isDarkTheme()) {
            C_BG = Color.parseColor("#101917")
            C_SURF = Color.parseColor("#16211D")
            C_PRI = Color.parseColor("#2A9D82")
            C_PRI_D = Color.parseColor("#7FD6BE")
            C_TXT = Color.parseColor("#E8F0EC")
            C_MUT = Color.parseColor("#93A59F")
            C_BORD = Color.parseColor("#22312C")
            C_SOFT = Color.parseColor("#132320")
            C_ON_PRI = Color.parseColor("#06120E")
        } else {
            C_BG = Color.parseColor("#F4F6F4")
            C_SURF = Color.parseColor("#FFFFFF")
            C_PRI = Color.parseColor("#1F8A70")
            C_PRI_D = Color.parseColor("#146350")
            C_TXT = Color.parseColor("#1B2A26")
            C_MUT = Color.parseColor("#6B7B75")
            C_BORD = Color.parseColor("#E3E9E5")
            C_SOFT = Color.parseColor("#E7F1ED")
            C_ON_PRI = Color.WHITE
        }
    }
    private fun qualityMode(): String =
        getSharedPreferences("idscan", MODE_PRIVATE).getString("quality", "high") ?: "high"
    private fun qualityLabel(): String = when (qualityMode()) {
        "medium" -> "JPEG متوسط"
        "pdf" -> "PDF فقط"
        else -> "JPEG عالي + PDF"
    }
    private fun round(color: Int, radiusDp: Int, stroke: Int? = null, strokeDp: Int = 0): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(color)
            if (stroke != null) setStroke(dp(strokeDp), stroke)
        }
    private fun primaryButton(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 17f
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setTextColor(C_ON_PRI)
        background = android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), round(darken(C_PRI, 0.85f), 26))
            addState(intArrayOf(), round(C_PRI, 26))
        }
        setOnClickListener { onClick() }
    }
    private fun quietButton(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 15f
        setTextColor(C_TXT)
        background = round(C_SURF, 22, C_BORD, 1)
        setOnClickListener { onClick() }
    }
    /** A slightly darker shade of the brand colour, used for the pressed state. */
    private fun darken(color: Int, factor: Float): Int {
        val r = (Color.red(color) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }
    private fun sectionLabel(t: String) = TextView(this).apply {
        text = t
        setTextColor(C_TXT)
        textSize = 15f
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setPadding(0, dp(18), 0, dp(8))
    }
    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(C_BG)
            setPadding(dp(20), dp(16), dp(20), dp(28))
        }
        // The app mark: the chosen icon in a dark circle, the name right under it.
        // It is added above the tabs, so it stays put on every tab.
        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(C_BG)
            setPadding(dp(20), dp(16), dp(20), dp(6))
        }
        val badge = FrameLayout(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(Color.parseColor("#0B1412"))
                setStroke(dp(1), Color.parseColor("#2A3B35"))
            }
        }
        badge.addView(ImageView(this).apply {
            setImageResource(R.drawable.logo_badge)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(7), dp(7), dp(7), dp(7))
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        brand.addView(badge, LinearLayout.LayoutParams(dp(72), dp(72)))
        brand.addView(TextView(this).apply {
            text = getString(R.string.app_name)
            setTextColor(C_TXT)
            textSize = 21f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, dp(7), 0, 0)
        })
        brand.addView(TextView(this).apply {
            text = "by Saeed team"
            setTextColor(C_MUT)
            textSize = 11f
            setPadding(0, dp(1), 0, 0)
        })

        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(this).apply {
            text = getString(R.string.subtitle)
            setTextColor(C_MUT)
            textSize = 12f
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(quietButton("الإعدادات") { if (tabViews.isNotEmpty()) showTab(tabViews, 2) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)))
        root.addView(header)
        // hero + primary action
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = round(C_SOFT, 28)
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        hero.addView(TextView(this).apply {
            text = "جاهز للاسكان؟"
            setTextColor(C_PRI_D)
            textSize = 17f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        hero.addView(TextView(this).apply {
            text = "حط البطاقة على الورقة وصوّرها، والتطبيق بيقص ويكوّن الورقة لوحده."
            setTextColor(C_MUT)
            textSize = 13f
            setPadding(0, dp(6), 0, dp(14))
        })
        hero.addView(primaryButton("ابدأ اسكان") { startScan() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)))
        root.addView(hero, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(16) })
        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        modeTwoBtn = quietButton("صورتين منفصلتين") { setMode(false) }
        modeOneBtn = quietButton("صورة واحدة فيها الاتنين") { setMode(true) }
        modeRow.addView(modeTwoBtn, LinearLayout.LayoutParams(0, dp(46), 1f).apply { rightMargin = dp(6) })
        modeRow.addView(modeOneBtn, LinearLayout.LayoutParams(0, dp(46), 1f).apply { leftMargin = dp(6) })
        root.addView(modeRow)
        root.addView(quietButton("دفعة — صوّر كذا بطاقة ورا بعض") { shootBatch() },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)).apply { topMargin = dp(8) })
        root.addView(sectionLabel("الورقة"))
        val sheetRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        sheetButtons.clear()
        PageComposer.SHEETS.forEachIndexed { i, sheet ->
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(8), dp(8), dp(8))
                setOnClickListener { selectSheet(i) }
            }
            val thumb = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            cell.addView(thumb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(130)))
            // 2480 px template, decoded small and off the UI thread, then cached
            ThumbCache.load(this, "asset:" + sheet.asset, thumb, dp(170), dp(210))
            cell.addView(TextView(this).apply {
                text = sheet.label
                setTextColor(C_TXT)
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(0, dp(6), 0, 0)
            })
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            lp.setMargins(dp(5), 0, dp(5), 0)
            sheetRow.addView(cell, lp)
            sheetButtons.add(cell)
        }
        root.addView(sheetRow)
        refreshSheetButtons()
        root.addView(sectionLabel("البطاقات"))
        slotsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        slotsContainer.addView(buildSlot(0, getString(R.string.front_title)) { frontThumb to frontEdit })
        slotsContainer.addView(buildSlot(1, getString(R.string.back_title)) { backThumb to backEdit })
        root.addView(slotsContainer)
        addBackBtn = primaryButton("ضيف الضهر") { takePhoto(1) }
        addBackBtn.visibility = View.GONE
        root.addView(addBackBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply { topMargin = dp(4) })
        diag = TextView(this).apply {
            setTextColor(C_MUT)
            textSize = 11f
            setPadding(0, dp(8), 0, 0)
        }
        root.addView(diag)
        singleContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = round(C_SURF, 24, C_BORD, 1)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        singleContainer.addView(TextView(this).apply {
            text = "اختار صورة واحدة فيها الوش والضهر مع بعض، والتطبيق بيفصلهم لوحده."
            setTextColor(C_TXT)
            textSize = 14f
        })
        val singleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(12), 0, 0) }
        singleRow.addView(quietButton(getString(R.string.pick_gallery)) { pickSingleImage() }, LinearLayout.LayoutParams(0, dp(46), 1f).apply { rightMargin = dp(6) })
        singleRow.addView(quietButton(getString(R.string.take_photo)) { shootSingleImage() }, LinearLayout.LayoutParams(0, dp(46), 1f).apply { leftMargin = dp(6) })
        singleContainer.addView(singleRow)
        root.addView(singleContainer)
        setMode(false)
        buildBtn = primaryButton(getString(R.string.build_page)) { buildPage() }
        buildBtn.visibility = View.GONE
        root.addView(buildBtn)
        val advancedBtn = quietButton("إعدادات متقدمة") {
            val row = findViewById<View>(R.id.advanced_row)
            row.visibility = if (row.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        root.addView(advancedBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)).apply { topMargin = dp(12) })
        val advanced = LinearLayout(this).apply {
            id = R.id.advanced_row
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, dp(10), 0, 0)
        }
        advanced.addView(tiltRow("ميل الوش", 6.84f) { v -> frontTilt = v; if (pageJpeg != null) buildPage() })
        advanced.addView(tiltRow("ميل الضهر", 0f) { v -> backTilt = v; if (pageJpeg != null) buildPage() })
        val whiteBox = android.widget.CheckBox(this).apply {
            text = "صفحة بيضا بدل الورقة الممسوحة"
            setTextColor(C_TXT)
            setOnCheckedChangeListener { _, checked ->
                whitePage = checked
                if (pageJpeg != null) buildPage()
            }
        }
        advanced.addView(whiteBox)
        root.addView(advanced)
        status = TextView(this).apply {
            setTextColor(C_MUT)
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(4))
        }
        root.addView(status)
        errorCopy = quietButton("انسخ التفاصيل") { copyLastError() }.apply { visibility = View.GONE }
        root.addView(errorCopy)
        previewTitle = TextView(this).apply {
            text = getString(R.string.preview)
            setTextColor(C_TXT)
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            visibility = View.GONE
            setPadding(0, dp(10), 0, dp(6))
        }
        root.addView(previewTitle)
        preview = ZoomableImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
            setBackgroundColor(Color.WHITE)
        }
        preview.onTap = { openViewer(pageJpeg?.absolutePath, "الصفحة") }
        root.addView(preview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        zoomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
            setPadding(0, dp(8), 0, 0)
        }
        zoomRow.addView(quietButton("تكبير +") { preview.zoomIn() }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { rightMargin = dp(6) })
        zoomRow.addView(quietButton("تصغير −") { preview.zoomOut() }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { leftMargin = dp(6) })
        root.addView(zoomRow)
        waActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
            setPadding(0, dp(10), 0, 0)
        }
        waActions.addView(primaryButton("مشاركة على واتساب") { shareWhatsApp() }, LinearLayout.LayoutParams(0, dp(52), 1f).apply { rightMargin = dp(6) })
        waActions.addView(quietButton("واتساب للرقم") { whatsappToNumber() }, LinearLayout.LayoutParams(0, dp(52), 1f).apply { leftMargin = dp(6) })
        root.addView(waActions)
        actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
            setPadding(0, dp(10), 0, 0)
        }
        actions.addView(quietButton(getString(R.string.save)) { saveFiles() }, LinearLayout.LayoutParams(0, dp(46), 1f).apply { rightMargin = dp(5) })
        actions.addView(quietButton("تعديل") {
            if (sourceUris[0] != null) editSlot(0) else if (sourceUris[1] != null) editSlot(1)
            else Toast.makeText(this, "مفيش صورة أصلية للتعديل", Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(0, dp(46), 1f).apply { leftMargin = dp(5); rightMargin = dp(5) })
        actions.addView(quietButton("تصدير") { showExport() }, LinearLayout.LayoutParams(0, dp(46), 1f).apply { leftMargin = dp(5) })
        root.addView(actions)
        val scanScroll = ScrollView(this)
        scanScroll.setBackgroundColor(C_BG)
        scanScroll.addView(root)
        val host = FrameLayout(this)
        host.addView(scanScroll)
        val sheetTab = buildSheetTab()
        host.addView(sheetTab)
        val settingsTab = buildSettingsTab()
        host.addView(settingsTab)
        val tabs = listOf<View>(scanScroll, sheetTab, settingsTab)
        tabViews = tabs
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(C_SURF)
            setPadding(dp(8), 0, dp(8), dp(4))
        }
        tabButtons.clear()
        listOf("سكان", "شيت", "الإعدادات").forEachIndexed { i, label ->
            val b = TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = 15f
                setPadding(0, dp(16), 0, dp(16))
                setOnClickListener { showTab(tabs, i) }
            }
            bar.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            tabButtons.add(b)
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(C_BG)
        }
        box.addView(brand, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        box.addView(host, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        box.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        showTab(tabs, 0)
        return box
    }
    private fun showTab(tabs: List<View>, index: Int) {
        tabs.forEachIndexed { i, v -> v.visibility = if (i == index) View.VISIBLE else View.GONE }
        tabButtons.forEachIndexed { i, b ->
            b.setTextColor(if (i == index) C_PRI else C_MUT)
            b.setTypeface(null, if (i == index) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        }
    }
    private fun tabTitle(text: String) = TextView(this).apply {
        this.text = text
        setTextColor(C_TXT)
        textSize = 24f
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setPadding(0, dp(4), 0, dp(12))
    }
    /** Tab 2: three fields, save, the sheets, the search, and the current sheet's table. */
    private fun buildSheetTab(): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(C_BG)
            setPadding(dp(20), dp(16), dp(20), dp(24))
        }
        box.addView(tabTitle("شيت"))
        box.addView(TextView(this).apply {
            text = "اكتب الاسم والرقم القومي والموبايل، واضغط «حفظ». كل صف بيتحفظ في الشيت اللي انت عليه."
            setTextColor(C_MUT)
            textSize = 13f
            setPadding(0, 0, 0, dp(2))
        })

        fun label(t: String) = TextView(this).apply {
            text = t
            setTextColor(C_TXT)
            textSize = 13f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, dp(12), 0, dp(6))
        }
        fun field(hintText: String, numeric: Boolean): EditText = EditText(this).apply {
            hint = hintText
            setTextColor(C_TXT)
            setHintTextColor(C_MUT)
            textSize = 15f
            setSingleLine()
            if (numeric) inputType = InputType.TYPE_CLASS_NUMBER else inputType = InputType.TYPE_CLASS_TEXT
            background = round(C_SURF, 16, C_BORD, 1)
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }

        box.addView(label("الاسم"))
        nameInput = field("اكتب اسم صاحب البطاقة", false)
        box.addView(nameInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        box.addView(label("الرقم القومي"))
        idInput = field("مثال: 30001010000000", true)
        box.addView(idInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        box.addView(label("رقم الموبايل"))
        mobileInput = field("مثال: 01012345678", true)
        box.addView(mobileInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(14), 0, 0) }
        row1.addView(primaryButton("حفظ") { saveRow() }, LinearLayout.LayoutParams(0, dp(50), 1f).apply { marginStart = dp(6) })
        row1.addView(quietButton("تصدير إكسل") { exportCurrentSheet() }, LinearLayout.LayoutParams(0, dp(50), 1f).apply { marginEnd = dp(6) })
        box.addView(row1)

        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(10), 0, 0) }
        row2.addView(quietButton("شيت جديد") { newSheet() }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(6) })
        row2.addView(quietButton("الشيتات") { showSheets() }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) })
        box.addView(row2)

        sheetStatus = TextView(this).apply {
            setTextColor(C_MUT)
            textSize = 13f
            setPadding(0, dp(10), 0, dp(4))
        }
        box.addView(sheetStatus)

        searchInput = EditText(this).apply {
            hint = "دوّر بالاسم أو الموبايل أو الرقم القومي"
            setTextColor(C_TXT)
            setHintTextColor(C_MUT)
            textSize = 14f
            setSingleLine()
            background = round(C_SURF, 18, C_BORD, 1)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            addTextChangedListener(object : android.text.TextWatcher {
                private val handler = android.os.Handler(android.os.Looper.getMainLooper())
                private val tick = Runnable { renderSheetRows() }
                override fun afterTextChanged(s: android.text.Editable?) {
                    handler.removeCallbacks(tick)
                    handler.postDelayed(tick, 250)
                }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        box.addView(searchInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })

        storedBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        box.addView(storedBox)
        if (SheetStore.isReady()) {
            refreshStoredCards()
        } else {
            sheetStatus.text = "بيحمّل الشيت…"
            SheetStore.warm(this) { refreshStoredCards() }
        }
        return ScrollView(this).apply { addView(box) }
    }

    /** Asks for the sheet name (default: the name it already has) and saves under it. */
    private fun promptSheetName() {
        val cur = SheetStore.current(this)
        val input = EditText(this).apply {
            setText(cur.name)
            setSelection(cur.name.length)
            setSingleLine()
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("اسم الشيت")
            .setView(input)
            .setPositiveButton("حفظ") { _, _ ->
                val name = input.text.toString().ifBlank { cur.name }
                SheetStore.rename(this, cur.id, name)
                refreshStoredCards()
                Toast.makeText(this, "اتحفظ باسم «" + name + "»", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    /** Saves the three fields as one row of the current sheet. */
    private fun saveRow() {
        val name = nameInput.text.toString().trim()
        val nid = normalizeDigits(idInput.text.toString()).trim()
        val mobile = normalizeDigits(mobileInput.text.toString()).trim()
        if (name.isEmpty() && nid.isEmpty() && mobile.isEmpty()) {
            Toast.makeText(this, "اكتب الاسم أو الرقم أو الموبايل الأول", Toast.LENGTH_SHORT).show()
            return
        }
        val before = SheetStore.current(this)
        val record = CardRecord(
            name = name,
            mobile = mobile,
            nationalId = nid,
            file = "",
            date = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.US).format(java.util.Date())
        )
        SheetStore.addRows(this, listOf(record))
        nameInput.setText("")
        idInput.setText("")
        mobileInput.setText("")
        refreshStoredCards()
        if (before.rows.isEmpty()) promptSheetName() else
            Toast.makeText(this, "اتضاف للشيت «" + SheetStore.current(this).name + "»", Toast.LENGTH_SHORT).show()
    }

    /** Arabic-Indic and Persian digits to plain digits, so a pasted id is read the same. */
    private fun normalizeDigits(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            sb.append(
                when (ch) {
                    in '\u0660'..'\u0669' -> ('0' + (ch - '\u0660'))
                    in '\u06F0'..'\u06F9' -> ('0' + (ch - '\u06F0'))
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    /** The rows of the current sheet only, as a 3-column table, filtered by the search box. */
    private fun renderSheetRows() {
        if (!::storedBox.isInitialized) return
        if (!SheetStore.isReady()) return
        storedBox.removeAllViews()
        val sheet = SheetStore.current(this)
        val query = if (::searchInput.isInitialized) searchInput.text.toString().trim() else ""
        val rows = sheet.rows.filter {
            query.isEmpty() || it.name.contains(query, true) || it.mobile.contains(query) || it.nationalId.contains(query)
        }
        storedBox.addView(tableHeader())
        if (rows.isEmpty()) {
            storedBox.addView(TextView(this).apply {
                text = if (query.isEmpty()) "الشيت ده لسه فاضي" else "مفيش نتيجة للبحث ده في «" + sheet.name + "»"
                setTextColor(C_MUT)
                textSize = 13f
                setPadding(dp(4), dp(10), dp(4), dp(10))
            })
            return
        }
        rows.forEach { record ->
            storedBox.addView(tableRow(record))
            storedBox.addView(divider())
        }
    }

    /** الاسم / الرقم القومي / رقم الموبايل — fixed header above every row. */
    private fun tableHeader(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = round(C_SOFT, 12, C_BORD, 1)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        row.addView(cellText("الاسم", bold = true), weight())
        row.addView(cellText("الرقم القومي", bold = true), weight())
        row.addView(cellText("رقم الموبايل", bold = true), weight())
        return row
    }

    private fun tableRow(record: CardRecord): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(8), dp(10), dp(8), dp(10))
            setOnLongClickListener {
                val line = listOf(record.name, record.nationalId, record.mobile)
                    .filter { it.isNotEmpty() }.joinToString(" | ")
                if (line.isBlank()) return@setOnLongClickListener false
                Errors.copy(this@MainActivity, line)
                Toast.makeText(this@MainActivity, "اتنسخت", Toast.LENGTH_SHORT).show()
                true
            }
        }
        row.addView(cellText(record.name, bold = false), weight())
        row.addView(cellText(record.nationalId, bold = false), weight())
        row.addView(cellText(record.mobile, bold = false), weight())
        return row
    }

    private fun cellText(value: String, bold: Boolean): TextView = TextView(this).apply {
        text = value.ifBlank { "—" }
        setTextColor(if (bold) C_TXT else C_TXT)
        textSize = if (bold) 13f else 13f
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        gravity = Gravity.CENTER
        maxLines = 2
    }

    private fun weight(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = dp(4)
            rightMargin = dp(4)
        }

    private fun divider(): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
        setBackgroundColor(C_BORD)
    }

    /** A new empty sheet: the old ones keep their own rows. */
    private fun newSheet() {
        val sheet = SheetStore.newSheet(this)
        nameInput.setText("")
        idInput.setText("")
        mobileInput.setText("")
        if (::searchInput.isInitialized) searchInput.setText("")
        sheetStatus.text = sheet.name + ": 0 صف — الشيت الجديد فاضي، اكتب أول صف واضغط «حفظ»"
        refreshStoredCards()
    }

    /** Pick an older sheet, rename it, or empty it. */
    private fun showSheets() {
        val all = SheetStore.all(this)
        val cur = SheetStore.current(this)
        val names = all.map { it.name + " (" + it.rows.size + " صف)" }.toTypedArray()
        val checked = all.indexOfFirst { it.id == cur.id }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("الشيتات")
            .setSingleChoiceItems(names, checked) { d, which ->
                d.dismiss()
                SheetStore.setCurrent(this, all[which].id)
                refreshStoredCards()
                sheetStatus.text = all[which].name + ": " + all[which].rows.size + " صف"
            }
            .setNeutralButton("امسح الشيت الحالي") { _, _ ->
                androidx.appcompat.app.AlertDialog.Builder(this)
                    .setMessage("هيتم مسح صفوف «" + cur.name + "» بس. الشيتات التانية مش هتتأثر.")
                    .setPositiveButton("امسح") { _, _ ->
                        SheetStore.clearRows(this, cur.id)
                        refreshStoredCards()
                        sheetStatus.text = cur.name + ": 0 صف"
                    }
                    .setNegativeButton("إلغاء", null)
                    .show()
            }
            .setNegativeButton("تم", null)
            .show()
    }

    /** Excel for the sheet the user is on, and nothing else. */
    private fun exportCurrentSheet() {
        val sheet = SheetStore.current(this)
        if (sheet.rows.isEmpty()) {
            Toast.makeText(this, "الشيت ده فاضي — مفيش صفوف تتصدّر", Toast.LENGTH_SHORT).show()
            return
        }
        thread {
            try {
                val table = ArrayList<List<String>>()
                table.add(listOf("الاسم", "الرقم القومي", "رقم الموبايل"))
                sheet.rows.forEach { r -> table.add(listOf(r.name, r.nationalId, r.mobile)) }
                val safe = sheet.name.replace(" ", "-")
                val stamp = java.text.SimpleDateFormat("yyyy-MM-dd-HHmm", java.util.Locale.US).format(java.util.Date())
                val file = File(filesDir, "sheet-" + safe + "-" + stamp + ".xlsx")
                XlsxWriter.write(file, sheet.name, table)
                val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runOnUiThread { startActivity(Intent.createChooser(intent, "ابعت الشيت")) }
            } catch (t: Throwable) {
                showError("تصدير الشيت فشل — " + Errors.cause(t), t, "exportSheet")
            }
        }
    }

    private fun refreshStoredCards() {
        if (!::storedBox.isInitialized) return
        if (!SheetStore.isReady()) return
        val sheet = SheetStore.current(this)
        sheetStatus.text = sheet.name + ": " + sheet.rows.size + " صف"
        renderSheetRows()
    }
    /** Tab 3: the settings, as a normal list instead of a dialog. */
    private fun buildSettingsTab(): View {
        settingsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(C_BG)
            setPadding(dp(20), dp(16), dp(20), dp(24))
        }
        settingsBox.addView(tabTitle("الإعدادات"))
        fillSettingsRows()
        return ScrollView(this).apply { addView(settingsBox) }
    }
    private fun refreshSettings() {
        if (!::settingsBox.isInitialized) return
        while (settingsBox.childCount > 1) settingsBox.removeViewAt(1)
        fillSettingsRows()
    }
    private fun fillSettingsRows() {
        val prefs = getSharedPreferences("idscan", MODE_PRIVATE)
        fun row(title: String, value: String, action: (() -> Unit)? = null) {
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = round(C_SURF, 18, C_BORD, 1)
                setPadding(dp(16), dp(12), dp(16), dp(12))
                if (action != null) setOnClickListener { action() }
            }
            cell.addView(TextView(this).apply {
                text = title
                setTextColor(C_TXT)
                textSize = 15f
            })
            if (value.isNotEmpty()) {
                cell.addView(TextView(this).apply {
                    text = value
                    setTextColor(C_MUT)
                    textSize = 13f
                    setPadding(0, dp(4), 0, 0)
                })
            }
            settingsBox.addView(cell, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })
        }
        val version = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "" } catch (t: Throwable) { "" }
        row("الورقة الافتراضية", PageComposer.SHEETS.getOrElse(sheetIndex) { PageComposer.SHEETS[0] }.label) {
            selectSheet((sheetIndex + 1) % PageComposer.SHEETS.size)
            refreshSettings()
        }
        row("جودة التصدير", qualityLabel()) {
            val next = when (qualityMode()) { "high" -> "medium"; "medium" -> "pdf"; else -> "high" }
            prefs.edit().putString("quality", next).apply()
            if (pageJpeg != null || pagePdf != null) buildPage()
            refreshSettings()
        }
        row("مكان الحفظ", "Pictures/IdScan")
        row("الثيم", when (themeMode()) { "dark" -> "غامق"; "system" -> "حسب النظام"; else -> "فاتح" }) {
            val next = when (themeMode()) { "light" -> "dark"; "dark" -> "system"; else -> "light" }
            prefs.edit().putString("theme", next).apply()
            recreate()
        }
        row("الكشف الأوتوماتيك", if (prefs.getBoolean("autoDetect", true)) "مفعّل" else "مقفول") {
            prefs.edit().putBoolean("autoDetect", !prefs.getBoolean("autoDetect", true)).apply()
            refreshSettings()
        }
        row("عدد البطاقات في الصفحة", if (prefs.getInt("cardsPerPage", 2) == 1) "1" else "2") {
            val next = if (prefs.getInt("cardsPerPage", 2) == 1) 2 else 1
            prefs.edit().putInt("cardsPerPage", next).apply()
            if (pageJpeg != null) buildPage()
            refreshSettings()
        }
        val crashText = runCatching { File(filesDir, "last-crash.txt").readText().trim() }.getOrNull()
        val lastError = when {
            !crashText.isNullOrEmpty() -> crashText.lineSequence().firstOrNull() ?: "خطأ"
            else -> prefs.getString("lastError", "") ?: ""
        }
        row("سجل الأخطاء", if (Errors.read(this).isBlank()) "فاضي" else "فيه أخطاء") { showErrorLog() }
        row("آخر خطأ", if (lastError.isEmpty()) "مفيش" else lastError.take(70)) {
            prefs.edit().putString("lastError", "").apply()
            runCatching { File(filesDir, "last-crash.txt").delete() }
            refreshSettings()
        }
        row("فلتر الصور", filterLabel()) {
            prefs.edit().putInt("filter", (filterMode() + 1) % 3).apply()
            refreshSettings()
        }
        row("التصوير التلقائي", if (prefs.getBoolean("autoCapture", true)) "مفعّل" else "مقفول") {
            prefs.edit().putBoolean("autoCapture", !prefs.getBoolean("autoCapture", true)).apply()
            refreshSettings()
        }
        row("قفل التطبيق", if (prefs.getBoolean("appLock", false)) "مفعّل" else "مقفول") {
            val next = !prefs.getBoolean("appLock", false)
            prefs.edit().putBoolean("appLock", next).apply()
            if (next) requestUnlock()
            refreshSettings()
        }
        row("طباعة آخر صفحة", "") { printPage() }
        row("مسح كل الملفات المحفوظة", "") {
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setMessage("هيتم مسح الصور والـPDF المحفوظة. متأكد؟")
                .setPositiveButton("امسح") { _, _ -> clearAllData() }
                .setNegativeButton("إلغاء", null)
                .show()
        }
        row("عن التطبيق", "S can · by Saeed team · الإصدار " + version)
    }
    /** Name / mobile / national id for the page on screen, kept with the card list. */
    private fun showCardData() {
        val key = pageJpeg?.name ?: "id-page.jpg"
        val existing = CardStore.load(this).lastOrNull { it.file == key }
        val read = ocrBySlot[0] ?: ocrBySlot[1]
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), dp(10))
        }
        fun field(hint: String, value: String, numeric: Boolean): android.widget.EditText {
            return android.widget.EditText(this).apply {
                this.hint = hint
                setText(value)
                textSize = 16f
                if (numeric) inputType = android.text.InputType.TYPE_CLASS_NUMBER
                setPadding(0, dp(12), 0, dp(12))
            }
        }
        if (read != null && (read.hasAnything || existing == null)) {
            box.addView(TextView(this).apply {
                text = "قراءة تلقائية — الاسم " + read.nameConfidence + "% · الأرقام " + read.numberConfidence + "%"
                setTextColor(C_MUT)
                textSize = 13f
                setPadding(0, 0, 0, dp(4))
            })
            val doubts = read.doubts()
            if (doubts.isNotEmpty()) {
                box.addView(TextView(this).apply {
                    text = "راجع بنفسك: " + doubts.joinToString("، ") + " (الثقة أقل من 70%)"
                    setTextColor(Color.parseColor("#B45309"))
                    textSize = 13f
                    setPadding(0, 0, 0, dp(6))
                })
            }
        }
        val nameIn = field("الاسم", existing?.name ?: read?.name ?: "", false)
        val mobileIn = field("الموبايل", existing?.mobile ?: read?.mobile ?: "", true)
        val nidIn = field("الرقم القومي", existing?.nationalId ?: read?.nationalId ?: "", true)
        box.addView(nameIn)
        box.addView(mobileIn)
        box.addView(nidIn)
        box.addView(quietButton("انسخ البيانات") {
            val line = listOf(
                nameIn.text.toString().trim(),
                mobileIn.text.toString().trim(),
                nidIn.text.toString().trim()
            ).filter { it.isNotEmpty() }.joinToString(" | ")
            if (line.isEmpty()) {
                Toast.makeText(this, "مفيش بيانات تنسخ", Toast.LENGTH_SHORT).show()
            } else {
                val clipboard = getSystemService(android.content.ClipboardManager::class.java)
                clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("S can", line))
                Toast.makeText(this, "اتنسخت", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)).apply { topMargin = dp(6) })
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("بيانات البطاقة")
            .setView(android.widget.ScrollView(this).apply { addView(box) })
            .setPositiveButton("حفظ") { _, _ ->
                val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
                    .format(java.util.Date())
                val duplicate = CardStore.upsert(
                    this,
                    CardRecord(
                        name = nameIn.text.toString().trim(),
                        mobile = mobileIn.text.toString().trim(),
                        nationalId = nidIn.text.toString().trim(),
                        file = key,
                        date = stamp
                    )
                )
                Toast.makeText(
                    this,
                    if (duplicate) "البطاقة دي موجودة قبل كده — اتحدّثت" else "اتحفظت بيانات البطاقة",
                    Toast.LENGTH_SHORT
                ).show()
                refreshStoredCards()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }
    private fun showSettings() {
        val prefs = getSharedPreferences("idscan", MODE_PRIVATE)
        var dlg: androidx.appcompat.app.AlertDialog? = null
        fun reopen() { dlg?.dismiss(); showSettings() }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        fun row(title: String, value: String, action: (() -> Unit)? = null) {
            val t = TextView(this).apply {
                text = if (value.isEmpty()) title else title + "  ·  " + value
                setTextColor(if (action == null) C_MUT else C_TXT)
                textSize = 15f
                setPadding(0, dp(16), 0, dp(16))
            }
            if (action != null) t.setOnClickListener { action() }
            box.addView(t)
            box.addView(View(this).apply { setBackgroundColor(C_BORD); layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)) })
        }
        val version = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: ""
        } catch (t: Throwable) { "" }
        row("الورقة الافتراضية", PageComposer.SHEETS.getOrElse(sheetIndex) { PageComposer.SHEETS[0] }.label) {
            selectSheet((sheetIndex + 1) % PageComposer.SHEETS.size)
            reopen()
        }
        row("جودة التصدير", qualityLabel()) {
            val next = when (qualityMode()) { "high" -> "medium"; "medium" -> "pdf"; else -> "high" }
            prefs.edit().putString("quality", next).apply()
            if (pageJpeg != null || pagePdf != null) buildPage()
            reopen()
        }
        row("مكان الحفظ", "Pictures/IdScan")
        row("الثيم", when (themeMode()) { "dark" -> "غامق"; "system" -> "حسب النظام"; else -> "فاتح" }) {
            val next = when (themeMode()) { "light" -> "dark"; "dark" -> "system"; else -> "light" }
            prefs.edit().putString("theme", next).apply()
            recreate()
        }
        row("الكشف الأوتوماتيك", if (prefs.getBoolean("autoDetect", true)) "مفعّل" else "مقفول") {
            prefs.edit().putBoolean("autoDetect", !prefs.getBoolean("autoDetect", true)).apply()
            reopen()
        }
        row("عدد البطاقات في الصفحة", if (prefs.getInt("cardsPerPage", 2) == 1) "1" else "2") {
            val next = if (prefs.getInt("cardsPerPage", 2) == 1) 2 else 1
            prefs.edit().putInt("cardsPerPage", next).apply()
            if (pageJpeg != null) buildPage()
            reopen()
        }
        row("لزق نص وتحويله شيت", "") {
            startActivity(android.content.Intent(this, PasteSheetActivity::class.java))
        }
        row("تصدير كل البطاقات Excel", CardStore.load(this).size.toString() + " بطاقة") {
            exportAllCards()
        }
        row("مسح كل الملفات المحفوظة", "") {
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setMessage("هيتم مسح الصور والـPDF المحفوظة في Pictures/IdScan. متأكد؟")
                .setPositiveButton("امسح") { _, _ -> clearSavedFiles() }
                .setNegativeButton("إلغاء", null)
                .show()
        }
        val crashText = runCatching { java.io.File(filesDir, "last-crash.txt").readText().trim() }.getOrNull()
        val lastError = when {
            !crashText.isNullOrEmpty() -> crashText.lineSequence().firstOrNull() ?: "خطأ"
            else -> prefs.getString("lastError", "") ?: ""
        }
        row("سجل الأخطاء", if (Errors.read(this).isBlank()) "فاضي" else "فيه أخطاء") { showErrorLog() }
        row("آخر خطأ", if (lastError.isEmpty()) "مفيش" else lastError.take(60)) {
            prefs.edit().putString("lastError", "").apply()
            reopen()
        }
        row("عن التطبيق", "S can · by Saeed team · الإصدار " + version)
        dlg = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("الإعدادات")
            .setView(android.widget.ScrollView(this).apply { addView(box) })
            .setNegativeButton("تم", null)
            .create()
        dlg?.show()
    }
    /** Writes every stored card to an .xlsx and opens the share sheet with it. */
    private fun exportAllCards() {
        thread {
            try {
                doExportAllCards()
            } catch (t: Throwable) {
                recordError(t)
                runOnUiThread { Toast.makeText(this, "التصدير فشل", Toast.LENGTH_SHORT).show() }
            }
        }
    }
    private fun doExportAllCards() {
        val all = CardStore.load(this)
        if (all.isEmpty()) {
            runOnUiThread { Toast.makeText(this, "مفيش بطاقات محفوظة لسه", Toast.LENGTH_SHORT).show() }
            return
        }
        val table = ArrayList<List<String>>()
        table.add(listOf("الاسم", "الموبايل", "الرقم القومي", "الملف", "التاريخ"))
        all.forEach { r -> table.add(listOf(r.name, r.mobile, r.nationalId, r.file, r.date)) }
        val file = File(filesDir, "cards-all.xlsx")
        XlsxWriter.write(file, "بطاقات", table)
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runOnUiThread { startActivity(Intent.createChooser(intent, "ابعت الشيت")) }
    }
    /** Shows what actually went wrong, keeps the detail, and offers to copy it. */
    private fun showError(userMsg: String, t: Throwable? = null, extra: String = "") {
        val detail = Errors.log(this, userMsg, t, extra)
        lastErrorText = userMsg + "\n\n" + detail
        runOnUiThread {
            if (::status.isInitialized) {
                status.text = userMsg
                status.setTextColor(Color.parseColor("#B3261E"))
            }
            errorCopy?.visibility = View.VISIBLE
        }
    }

    private fun copyLastError() {
        if (lastErrorText.isBlank()) return
        Errors.copy(this, lastErrorText)
        Toast.makeText(this, "اتنسخت — ابعتھا في رسالة", Toast.LENGTH_SHORT).show()
    }

    /** Opens the full-screen viewer for a page or a card, or says exactly why it cannot. */
    private fun openViewer(source: String?, title: String) {
        if (source.isNullOrBlank()) {
            showError("مفيش صورة أفتحها")
            return
        }
        val isUri = source.startsWith("content://")
        if (!isUri && !File(source).exists()) {
            showError("الصورة مش موجودة — ممكن اتمسحت من التخزين")
            return
        }
        try {
            startActivity(ImageViewerActivity.intent(this, source, title))
        } catch (t: Throwable) {
            showError("مش قادر أفتح العارض — " + Errors.cause(t), t, "openViewer " + source.take(120))
        }
    }

    /** The local error log: read it, copy it, or clear it. */
    private fun showErrorLog() {
        val text = Errors.read(this)
        if (text.isBlank()) {
            Toast.makeText(this, "مفيش أخطاء مسجّلة", Toast.LENGTH_SHORT).show()
            return
        }
        val box = TextView(this).apply {
            this.text = text.takeLast(6000)
            textSize = 11f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("سجل الأخطاء")
            .setView(android.widget.ScrollView(this).apply { addView(box) })
            .setPositiveButton("انسخ") { _, _ ->
                Errors.copy(this, text)
                Toast.makeText(this, "اتنسخ", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("امسح") { _, _ -> Errors.clear(this) }
            .setNegativeButton("تم", null)
            .show()
    }

    private fun recordError(t: Throwable) {
        val stamp = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.US).format(java.util.Date())
        getSharedPreferences("idscan", MODE_PRIVATE).edit()
            .putString("lastError", stamp + " — " + t.javaClass.simpleName + ": " + (t.message ?: ""))
            .apply()
        Errors.log(this, "caught", t)
    }
    /** Wipes every card, page, cache entry and setting on the device. */
    private fun clearAllData() {
        try {
            filesDir.listFiles()?.forEach { if (it.isDirectory) it.deleteRecursively() else it.delete() }
            cacheDir.listFiles()?.forEach { it.deleteRecursively() }
            getSharedPreferences("idscan", MODE_PRIVATE).edit().clear().apply()
            cardPaths[0] = null
            cardPaths[1] = null
            pageJpeg = null
            pagePdf = null
            batchCards.clear()
            ocrBySlot[0] = null
            ocrBySlot[1] = null
            preview.visibility = View.GONE
            zoomRow.visibility = View.GONE
            previewTitle.visibility = View.GONE
            actions.visibility = View.GONE
            waActions.visibility = View.GONE
            refreshSlot(0)
            refreshSlot(1)
            updateBuildState()
            refreshStoredCards()
            refreshSettings()
            status.text = "كل البيانات اتمسحت"
            Toast.makeText(this, "كل البيانات اتمسحت", Toast.LENGTH_LONG).show()
        } catch (t: Throwable) {
            recordError(t)
            Toast.makeText(this, "المسح فشل", Toast.LENGTH_SHORT).show()
        }
    }
    private fun clearSavedFiles() {
        try {
            filesDir.listFiles()?.forEach { if (it.name.startsWith("id-page")) it.delete() }
            val dir = java.io.File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "IdScan")
            dir.listFiles()?.forEach { it.delete() }
            Toast.makeText(this, "اتمسحت الملفات المحفوظة", Toast.LENGTH_LONG).show()
        } catch (t: Throwable) {
            Toast.makeText(this, "مش قادر أمسح الملفات", Toast.LENGTH_LONG).show()
        }
    }
    /** Name / mobile / national id for the page on screen, kept with the card list. */


    /** Writes every stored card to an .xlsx and opens the share sheet with it. */



    private fun startScan() {
        singleMode = false
        takePhoto(0)
    }
    private fun buildSlot(slot: Int, title: String, refs: () -> Pair<ImageView, Button>): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = round(C_SURF, 24, C_BORD, 1)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) }
        }
        card.addView(TextView(this).apply {
            text = title
            setTextColor(C_TXT)
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        val thumb = ZoomableImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(C_SOFT)
            adjustViewBounds = true
        }
        card.addView(thumb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(120)).apply { topMargin = dp(10) })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(10), 0, 0) }
        val gallery = Button(this).apply {
            text = getString(R.string.pick_gallery)
            setOnClickListener {
                pendingSlot = slot
                singleMode = false
                galleryLauncher.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        }
        val camera = Button(this).apply {
            text = getString(R.string.take_photo)
            setOnClickListener { takePhoto(slot) }
        }
        val edit = Button(this).apply {
            text = getString(R.string.adjust_edges)
            isEnabled = false
            setOnClickListener { editSlot(slot) }
        }
        row.addView(gallery, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(camera, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(edit, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(row)
        if (slot == 0) { frontThumb = thumb; frontEdit = edit } else { backThumb = thumb; backEdit = edit }
        refs()
        return card
    }
    private fun setMode(oneImage: Boolean) {
        singleMode = oneImage
        if (::slotsContainer.isInitialized) {
            slotsContainer.visibility = if (oneImage) View.GONE else View.VISIBLE
            singleContainer.visibility = if (oneImage) View.VISIBLE else View.GONE
            paintModeButton(modeTwoBtn, !oneImage)
            paintModeButton(modeOneBtn, oneImage)
        }
    }
    private fun paintModeButton(b: Button, active: Boolean) {
        b.setBackgroundColor(if (active) Color.parseColor("#2EBD85") else Color.parseColor("#14231E"))
        b.setTextColor(if (active) Color.parseColor("#04150F") else Color.parseColor("#E9F7F0"))
    }
    private fun pickSingleImage() {
        pendingSlot = 0
        singleMode = true
        galleryLauncher.launch(
            androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }
    private fun shootSingleImage() {
        pendingSlot = 0
        singleMode = true
        val file = File(cacheDir, "capture_${System.currentTimeMillis()}.jpg")
        cameraFile = file
        try {
            scanCameraLauncher.launch(ScanCameraActivity.intent(this, file.absolutePath))
        } catch (t: Throwable) {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            cameraLauncher.launch(uri)
        }
    }
    /** Export sheet: PDF, a plain JPEG, or the normal Android share sheet. */
    private fun showExport() {
        val options = arrayOf("PDF", "صورة JPEG", "مشاركة")
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("تصدير")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> { saveFiles(); Toast.makeText(this, "اتحفظ الـPDF", Toast.LENGTH_SHORT).show() }
                    1 -> {
                        val jpeg = pageJpeg
                        if (jpeg == null) {
                            Toast.makeText(this, "مفيش صورة — جرّب تكوين الصفحة تاني", Toast.LENGTH_SHORT).show()
                        } else {
                            saveToGallery()
                        }
                    }
                    else -> shareFiles()
                }
            }
            .show()
    }
    private fun tiltRow(label: String, defaultDeg: Float, onChange: (Float) -> Unit): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(TextView(this).apply {
            text = label + ": " + String.format(java.util.Locale.US, "%.1f°", defaultDeg)
            setTextColor(Color.parseColor("#8FA7A0"))
            textSize = 12f
        })
        box.addView(SeekBar(this).apply {
            max = 200
            progress = 100
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val delta = (p - 100) / 10f
                    (box.getChildAt(0) as TextView).text =
                        label + ": " + String.format(java.util.Locale.US, "%.1f°", defaultDeg + delta)
                    onChange(delta)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    if (cardPaths[0] != null || cardPaths[1] != null) buildPage()
                }
            })
        })
        return box
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    // ---------- picking ----------
    private fun takePhoto(slot: Int) {
        pendingSlot = slot
        singleMode = false
        val file = File(cacheDir, "capture_${System.currentTimeMillis()}.jpg")
        cameraFile = file
        try {
            scanCameraLauncher.launch(ScanCameraActivity.intent(this, file.absolutePath))
        } catch (t: Throwable) {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            cameraLauncher.launch(uri)
        }
    }
    // ---------- batch ----------
    private fun shootBatch() {
        singleMode = false
        val file = File(cacheDir, "batch_" + System.currentTimeMillis() + ".jpg")
        cameraFile = file
        try {
            batchLauncher.launch(ScanCameraActivity.intent(this, file.absolutePath, true))
        } catch (t: Throwable) {
            recordError(t)
            status.text = "الكاميرا مش متاحة على الجهاز"
        }
    }
    /** Crops every photo of the batch in one pass, then builds the pages together. */
    private fun processBatch(paths: List<String>) {
        batchCards.clear()
        status.text = "بشتغل على الدفعة…"
        thread {
            var done = 0
            paths.forEachIndexed { index, path ->
                runOnUiThread {
                    status.text = "بحلّل صورة " + (index + 1) + " من " + paths.size + " — " + batchCards.size + " بطاقة"
                }
                try {
                    val bmp = ImageUtil.load(this, path, 4000)
                    if (bmp != null) {
                        if (ImageUtil.meanLuma(bmp) < DARK_LUMA) {
                            bmp.recycle()
                        } else {
                            var quads = CardDetector.detect(bmp, 2)
                            if (quads.size == 1) {
                                CardDetector.detectSecond(bmp, quads[0])?.let { second -> quads = quads + listOf(second) }
                            }
                            if (quads.isEmpty()) quads = listOf<List<PointF>>(centreQuad(bmp.width, bmp.height))
                            val sorted = quads.sortedBy { q -> q.map { it.y }.average() }
                            sorted.take(2).forEachIndexed { k, q ->
                                val card = CardDetector.warp(bmp, q)
                                if (card != null) {
                                    val out = File(filesDir, "batchcard_" + index + "_" + k + ".png")
                                    ImageUtil.savePng(card, out)
                                    ThumbCache.invalidate(out.absolutePath)
                                    batchCards.add(out.absolutePath)
                                }
                            }
                            bmp.recycle()
                        }
                    }
                } catch (t: Throwable) {
                    recordError(t)
                }
                done++
            }
            runOnUiThread {
                if (batchCards.isEmpty()) {
                    status.text = "مفيش بطاقة اتقرت من الدفعة — جرّب تاني"
                    diag.text = "دفعة: " + paths.size + " صورة، 0 بطاقة"
                    return@runOnUiThread
                }
                // show the first pair in the two slots so «تعديل» still works
                if (batchCards.isNotEmpty()) {
                    cardPaths[0] = batchCards[0]
                    refreshSlot(0)
                }
                if (batchCards.size > 1) {
                    cardPaths[1] = batchCards[1]
                    refreshSlot(1)
                }
                updateBuildState()
                buildBatchPages()
            }
        }
    }
    /** Two cards per sheet, one JPEG each, and one PDF with every page. */
    private fun buildBatchPages() {
        val cards = ArrayList(batchCards)
        if (cards.isEmpty()) {
            status.text = "مفيش بطاقات في الدفعة"
            return
        }
        val groups = cards.chunked(2)
        status.text = "بيكوّن " + groups.size + " صفحة…"
        thread {
            try {
                val pageFiles = ArrayList<File>()
                var firstPage: Bitmap? = null
                groups.forEachIndexed { i, pair ->
                    val front = PageComposer.loadCard(pair[0])
                    val back = pair.getOrNull(1)?.let { PageComposer.loadCard(it) }
                    val page = PageComposer.compose(
                        applicationContext, sheetIndex, front, back, whitePage, frontTilt, backTilt
                    )
                    val file = File(filesDir, "batch_page_" + (i + 1) + ".jpg")
                    PageComposer.saveJpeg(page, file, 95)
                    pageFiles.add(file)
                    if (firstPage == null) firstPage = page else page.recycle()
                    front?.recycle()
                    back?.recycle()
                    val done = i + 1
                    runOnUiThread { status.text = "بيكوّن الصفحات… " + done + "/" + groups.size }
                }
                val pdf = File(filesDir, "batch-all.pdf")
                PageComposer.savePdfFromFiles(pageFiles, pdf)
                val first = firstPage
                runOnUiThread {
                    pageJpeg = pageFiles.firstOrNull()
                    pagePdf = if (pdf.exists()) pdf else null
                    if (first != null && !first.isRecycled) {
                        preview.setImageBitmap(previewCopy(first))
                        preview.visibility = View.VISIBLE
                        zoomRow.visibility = View.VISIBLE
                        previewTitle.visibility = View.VISIBLE
                        actions.visibility = View.VISIBLE
                        waActions.visibility = View.VISIBLE
                    }
                    status.text = pageFiles.size.toString() + " صفحة · " + cards.size + " بطاقة"
                    diag.text = "دفعة: " + cards.size + " بطاقة في " + pageFiles.size + " صفحة"
                }
            } catch (t: Throwable) {
                recordError(t)
                runOnUiThread {
                    status.text = "مشكلة في تكوين صفحات الدفعة"
                    diag.text = t.javaClass.simpleName
                }
            }
        }
    }
    // ---------- batch ----------

    /** Crops every photo of the batch in one pass, then builds the pages together. */

    /** Two cards per sheet, one JPEG each, and one PDF with every page. */

    private fun onSourcePicked(source: String) {
        status.text = getString(R.string.detecting)
        if (singleMode) {
            thread {
              try {
                val bmp = ImageUtil.load(this, source, 4000)
                if (bmp == null) {
                    runOnUiThread { status.text = getString(R.string.error_open) }
                    return@thread
                }
                var quads = CardDetector.detect(bmp, 2)
                if (quads.size == 1) {
                    val second = CardDetector.detectSecond(bmp, quads[0])
                    if (second != null) quads = quads + listOf(second)
                }
                if (quads.isEmpty()) {
                    runOnUiThread {
                        status.text = getString(R.string.detect_failed)
                        openCrop(0, source, null)
                    }
                    return@thread
                }
                // One card or two, carry on with whatever was found: top card is the
                // front, bottom card is the back.
                val sorted = quads.sortedBy { q -> q.map { it.y }.average() }
                val outFront = File(filesDir, "card_front.png")
                val outBack = File(filesDir, "card_back.png")
                val front = sorted.getOrNull(0)?.let { CardDetector.warp(bmp, it) }
                val back = sorted.getOrNull(1)?.let { CardDetector.warp(bmp, it) }
                if (front != null) ImageUtil.savePng(front, outFront)
                if (back != null) ImageUtil.savePng(back, outBack)
                bmp.recycle()
                runOnUiThread {
                    if (front != null) { cardPaths[0] = outFront.absolutePath; sourceUris[0] = source; sourceQuads[0] = sorted[0]; refreshSlot(0) }
                    if (back != null) { cardPaths[1] = outBack.absolutePath; sourceUris[1] = source; sourceQuads[1] = sorted[1]; refreshSlot(1) }
                    status.text = "لقى " + sorted.size + " بطاقة — " + CardDetector.lastReport
                    Toast.makeText(this, status.text, Toast.LENGTH_LONG).show()
                    updateBuildState()
                    updateAddBack()
                    // show the two slots too, so a wrong crop can still be fixed by hand
                    slotsContainer.visibility = View.VISIBLE
                    if (front != null || back != null) buildPage()
                }
              } catch (t: Throwable) {
                recordError(t)
                runOnUiThread {
                    status.text = "حصلت مشكلة — جرّب صورة تانية"
                    diag.text = t.javaClass.simpleName
                }
              }
            }
            return
        }
        val slot = pendingSlot
        thread {
            val bmp = ImageUtil.load(this, source, 4000)
            if (bmp == null) {
                runOnUiThread { status.text = getString(R.string.error_open) }
                return@thread
            }
            val quads = CardDetector.detect(bmp, 1)
            val report = CardDetector.lastReport
            val card = if (quads.isNotEmpty()) CardDetector.warp(bmp, quads[0]) else null
            if (card == null) {
                runOnUiThread {
                    status.text = getString(R.string.detect_failed) + " — " + report
                    openCrop(slot, source, null)
                }
                return@thread
            }
            val out = File(filesDir, "card_$slot.png")
            ImageUtil.savePng(card, out)
            runOnUiThread {
                cardPaths[slot] = out.absolutePath
                sourceUris[slot] = source
                sourceQuads[slot] = quads[0]
                refreshSlot(slot)
                val msg = "لقى بطاقة واحدة — " + report
                status.text = msg
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                updateBuildState()
                buildPage()
                updateAddBack()
            }
        }
    }
    private fun updateAddBack() {
        val show = !singleMode && cardPaths[0] != null && cardPaths[1] == null
        if (::addBackBtn.isInitialized) addBackBtn.visibility = if (show) View.VISIBLE else View.GONE
    }
    private fun openCrop(slot: Int, source: String, quad: List<PointF>?) {
        pendingSlot = slot
        sourceUris[slot] = source
        val out = File(filesDir, "card_${slot}_${System.currentTimeMillis()}.png")
        cropLauncher.launch(CropActivity.intent(this, source, quad, out.absolutePath))
    }
    private fun editSlot(slot: Int) {
        val source = sourceUris[slot] ?: return
        openCrop(slot, source, sourceQuads[slot])
    }
    private fun refreshSlot(slot: Int) {
        val path = cardPaths[slot]
        val thumb = if (slot == 0) frontThumb else backThumb
        val edit = if (slot == 0) frontEdit else backEdit
        if (path != null) {
            ThumbCache.load(this, path, thumb, dp(150), dp(150))
            edit.isEnabled = true
        } else {
            thumb.setImageDrawable(null)
            edit.isEnabled = false
        }
    }
    /** A screen-sized copy of the page; the full-resolution one is only for the files. */
    private fun previewCopy(src: Bitmap): Bitmap = try {
        val longest = Math.max(src.width, src.height)
        val cap = dp(1600)
        if (longest <= cap) src else {
            val f = cap.toFloat() / longest
            Bitmap.createScaledBitmap(
                src,
                Math.max(1, (src.width * f).toInt()),
                Math.max(1, (src.height * f).toInt()),
                true
            )
        }
    } catch (t: Throwable) {
        recordError(t)
        src
    }

    private fun updateBuildState() {
        buildBtn.isEnabled = cardPaths[0] != null || cardPaths[1] != null
        buildBtn.alpha = if (buildBtn.isEnabled) 1f else 0.5f
    }
    // ---------- page ----------
    private fun selectSheet(i: Int) {
        if (i == sheetIndex) return
        sheetIndex = i
        getSharedPreferences("idscan", MODE_PRIVATE).edit().putInt("sheet", i).apply()
        refreshSheetButtons()
        if (cardPaths[0] != null || cardPaths[1] != null) {
            buildPage()
        } else {
            preview.visibility = View.GONE
            zoomRow.visibility = View.GONE
            previewTitle.visibility = View.GONE
            actions.visibility = View.GONE
            waActions.visibility = View.GONE
            dataRow.visibility = View.GONE
            pageJpeg = null
            pagePdf = null
        }
    }
    private fun refreshSheetButtons() {
        sheetButtons.forEachIndexed { i, v ->
            v.setBackgroundColor(Color.parseColor(if (i == sheetIndex) "#1F3B33" else "#101B18"))
        }
    }


    private fun buildPage() {
        if (cardPaths[0] == null && cardPaths[1] == null) {
            status.text = getString(R.string.need_one)
            return
        }
        status.text = "بيكوّن الورقة…"
        val frontPath = cardPaths[0]
        val backPath = cardPaths[1]
        thread {
            try {
            val front = frontPath?.let { PageComposer.loadCard(it) }
            val back = backPath?.let { PageComposer.loadCard(it) }
            val page = PageComposer.compose(applicationContext, sheetIndex, front, back, whitePage, frontTilt, backTilt)
            val jpeg = File(filesDir, "id-page.jpg")
            val pdf = File(filesDir, "id-page.pdf")
            val q = qualityMode()
            if (q != "pdf") PageComposer.saveJpeg(page, jpeg, if (q == "medium") 80 else 95) else jpeg.delete()
            if (q != "medium") PageComposer.savePdf(page, pdf) else pdf.delete()
            runOnUiThread { status.text = "بيحفظ…" }
            runOnUiThread {
                pageJpeg = if (jpeg.exists()) jpeg else null
                pagePdf = if (pdf.exists()) pdf else null
                preview.setImageBitmap(previewCopy(page))
                preview.visibility = View.VISIBLE
                zoomRow.visibility = View.VISIBLE
                previewTitle.visibility = View.VISIBLE
                actions.visibility = View.VISIBLE
                waActions.visibility = View.VISIBLE
                dataRow.visibility = View.VISIBLE
                status.text = ""
            }
            } catch (t: Throwable) {
                recordError(t)
                runOnUiThread {
                    status.text = "مشكلة في تكوين الورقة — جرّب تاني"
                    diag.text = t.javaClass.simpleName
                }
            }
        }
    }
    private fun saveFiles() {
        val jpeg = pageJpeg ?: return
        val target = File(getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: filesDir, jpeg.name)
        target.parentFile?.mkdirs()
        status.text = "بيحفظ…"
        thread {
            try {
                jpeg.copyTo(target, overwrite = true)
                runOnUiThread { status.text = getString(R.string.saved, target.absolutePath) }
            } catch (t: Throwable) {
                runOnUiThread { showError("الحفظ في الصور فشل — " + Errors.cause(t), t, "saveFiles") }
            }
        }
    }
    private fun saveToGallery() {
        val jpeg = pageJpeg ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "id-page-${System.currentTimeMillis()}.jpg")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/IdScan")
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        jpeg.inputStream().use { input -> input.copyTo(out) }
                    }
                    Toast.makeText(this, getString(R.string.saved, "Pictures/IdScan"), Toast.LENGTH_LONG).show()
                }
            } else {
                saveFiles()
            }
        } catch (t: Throwable) {
            showError("الحفظ في الصور فشل — " + Errors.cause(t), t, "saveToGallery")
        }
    }
    /** Opens WhatsApp with the page attached; the user picks the chat there. */
    private fun shareWhatsApp() {
        val jpeg = pageJpeg ?: run { shareFiles(); return }
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", jpeg)
            val base = Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val opened = try {
                startActivity(Intent(base).setPackage("com.whatsapp"))
                true
            } catch (t: Throwable) {
                false
            }
            if (!opened) {
                startActivity(Intent.createChooser(base, getString(R.string.share_title)))
                status.text = "واتساب مش متثبت — فتحت قائمة المشاركة العادية"
            }
        } catch (t: Throwable) {
            status.text = getString(R.string.error_open)
        }
    }
    /**
     * Saves the page to the gallery and opens the WhatsApp chat with the number.
     * WhatsApp has no public way to send a picture to a number from another app, so the
     * image is attached by hand from the chat.
     */
    private fun whatsappToNumber() {
        if (pageJpeg == null) return
        saveToGallery()
        val url = "https://wa.me/201287083997"
        try {
            val view = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            val opened = try {
                startActivity(Intent(view).setPackage("com.whatsapp"))
                true
            } catch (t: Throwable) {
                false
            }
            if (!opened) startActivity(view)
        } catch (t: Throwable) {
            status.text = getString(R.string.error_open)
        }
    }
    private fun shareFiles() {
        val jpeg = pageJpeg
        val pdf = pagePdf
        if (jpeg == null && pdf == null) return
        val uris = ArrayList<Uri>()
        if (jpeg != null) uris.add(FileProvider.getUriForFile(this, "$packageName.fileprovider", jpeg))
        if (pdf != null) uris.add(FileProvider.getUriForFile(this, "$packageName.fileprovider", pdf))
        if (uris.isEmpty()) return
        val intent = if (uris.size > 1) {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            }
        } else {
            Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uris[0])
            }
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = ClipData.newUri(contentResolver, "page", uris[0])
        startActivity(Intent.createChooser(intent, getString(R.string.share_title)))
    }
}
