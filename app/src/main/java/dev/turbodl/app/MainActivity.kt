package dev.turbodl.app

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var settings: SettingsStore
    private lateinit var urlInput: EditText
    private lateinit var inputPanel: View
    private lateinit var taskContainer: LinearLayout
    private lateinit var tabRow: LinearLayout
    private lateinit var chipRow: LinearLayout
    private lateinit var historyTitle: TextView
    private lateinit var headerTitle: TextView
    private lateinit var speedValue: TextView
    private lateinit var speedUnit: TextView
    private lateinit var uploadText: TextView
    private lateinit var activeText: TextView
    private lateinit var freeText: TextView
    private lateinit var globalPauseBtn: ImageView
    private lateinit var waveRow: LinearLayout
    private lateinit var hostDot: View

    /** FluxDown 的 StatusFolder 顺序 */
    private val tabs = listOf("全部", "下载中", "已完成", "做种中", "失败", "已暂停")
    private var tabFilter = 0
    private var categoryFilter = "全部"
    private var searchQuery: String? = null

    private val cards = LinkedHashMap<Long, TaskCard>()
    private val tabViews = mutableListOf<TabView>()
    private val waveBars = mutableListOf<View>()
    private var lastOrder = ""
    private var lastTabCounts = ""
    private var lastChipCounts = ""
    private var globalPaused = false

    private class TaskCard(
        val row: View,
        val tileBg: View,
        val icon: ImageView,
        val name: TextView,
        val status: TextView,
        val segBar: LinearLayout,
        val action: ImageView,
        val catDot: View,
        val seriesTag: TextView,
        val segments: List<View>,
    )

    private class TabView(val text: TextView, val count: TextView, val indicator: View, val root: View)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        settings = SettingsStore(this)
        DownloadManager.init(this)

        urlInput = findViewById(R.id.urlInput)
        inputPanel = findViewById(R.id.inputPanel)
        taskContainer = findViewById(R.id.taskContainer)
        tabRow = findViewById(R.id.tabRow)
        chipRow = findViewById(R.id.chipRow)
        historyTitle = findViewById(R.id.historyTitle)
        headerTitle = findViewById(R.id.headerTitle)
        speedValue = findViewById(R.id.speedValue)
        speedUnit = findViewById(R.id.speedUnit)
        uploadText = findViewById(R.id.uploadText)
        activeText = findViewById(R.id.activeText)
        freeText = findViewById(R.id.freeText)
        globalPauseBtn = findViewById(R.id.globalPauseBtn)
        waveRow = findViewById(R.id.waveRow)
        hostDot = findViewById(R.id.hostDot)

        buildTabs()
        buildWave()

        findViewById<View>(R.id.pasteBtn).setOnClickListener { pasteFromClipboard() }
        findViewById<View>(R.id.downloadBtn).setOnClickListener { startDownload() }
        findViewById<View>(R.id.fab).setOnClickListener {
            inputPanel.visibility = if (inputPanel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            if (inputPanel.visibility == View.VISIBLE) urlInput.requestFocus()
        }
        findViewById<View>(R.id.searchBtn).setOnClickListener { showSearchDialog() }
        findViewById<View>(R.id.filterBtn).setOnClickListener { showViewOptions() }
        findViewById<View>(R.id.hostPill).setOnClickListener {
            val engine = if (NativeEngine.available) "官方 native 引擎已加载" else "native 引擎不可用（走内置 HTTP）"
            Toast.makeText(
                this,
                engine + "\n" + downloadDir().absolutePath,
                Toast.LENGTH_LONG,
            ).show()
        }
        findViewById<View>(R.id.navSettings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<View>(R.id.navDevice).setOnClickListener {
            Toast.makeText(this, "保存目录：" + downloadDir().absolutePath, Toast.LENGTH_SHORT).show()
        }
        findViewById<View>(R.id.navSubscribe).setOnClickListener {
            startActivity(Intent(this, RssActivity::class.java))
        }
        globalPauseBtn.setOnClickListener { toggleAll() }

        requestPermissionsIfNeeded()
        observeTasks()
        render(DownloadManager.tasks.value)
        // 冷启动时由浏览器/分享打开：onNewIntent 不会触发，这里补一次
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        render(DownloadManager.tasks.value)
        // RSS 定时抓取：前台期间每 30 分钟跑一轮（FluxDown 的定时队列）
        RssAutoFetch.maybeRun(this)
    }

    private fun requestPermissionsIfNeeded() {
        val req = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            req.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (req.isNotEmpty()) ActivityCompat.requestPermissions(this, req.toTypedArray(), 1001)
    }

    private fun observeTasks() {
        lifecycleScope.launch {
            DownloadManager.tasks.collect { list -> render(list) }
        }
    }

    // ===== ScopeTabs =====
    private fun buildTabs() {
        tabViews.clear()
        tabRow.removeAllViews()
        for ((i, t) in tabs.withIndex()) {
            val v = LayoutInflater.from(this).inflate(R.layout.item_tab, tabRow, false)
            val tv = TabView(
                text = v.findViewById(R.id.tabText),
                count = v.findViewById(R.id.tabCount),
                indicator = v.findViewById(R.id.tabIndicator),
                root = v,
            )
            tv.text.text = t
            v.setOnClickListener { selectTab(i) }
            tabViews.add(tv)
            tabRow.addView(v)
        }
        selectTab(0)
    }

    private fun selectTab(i: Int) {
        tabFilter = i
        for ((idx, tv) in tabViews.withIndex()) {
            val on = idx == i
            tv.text.setTextColor(ContextCompat.getColor(this, if (on) R.color.ink else R.color.inkMuted))
            tv.text.setTypeface(null, if (on) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
            tv.indicator.visibility = if (on) View.VISIBLE else View.INVISIBLE
        }
        // 切到某个状态 Tab 时清掉分类过滤，符合 FluxDown「状态 / 分类」单选语义
        if (i != 0) {
            categoryFilter = "全部"
            lastChipCounts = ""
        }
        lastOrder = ""
        render(DownloadManager.tasks.value)
    }

    private fun countFor(list: List<TaskView>, i: Int): Int = when (i) {
        0 -> list.size
        1 -> list.count { it.isActive() }
        2 -> list.count { it.state == "COMPLETED" }
        3 -> list.count { it.state == "SEEDING" }
        4 -> list.count { it.state == "FAILED" }
        5 -> list.count { it.state == "PAUSED" }
        else -> 0
    }

    // ===== 英雄卡波形 =====
    private fun buildWave() {
        waveBars.clear()
        waveRow.removeAllViews()
        for (i in 0 until 40) {
            val bar = View(this)
            val lp = LinearLayout.LayoutParams(0, 4, 1f).also { it.marginEnd = 2 }
            bar.layoutParams = lp
            bar.setBackgroundColor(ContextCompat.getColor(this, R.color.flowRemain))
            waveBars.add(bar)
            waveRow.addView(bar)
        }
    }

    private fun updateWave(active: Boolean, speed: Long) {
        waveRow.visibility = if (active) View.VISIBLE else View.GONE
        if (!active) return
        val t = System.currentTimeMillis() / 120L
        val done = ContextCompat.getColor(this, R.color.accentHi)
        val dim = ContextCompat.getColor(this, R.color.flowRemain)
        val maxH = (waveRow.height.takeIf { it > 0 } ?: dp(26))
        val amp = (0.15f + (speed.coerceAtMost(20L * 1024 * 1024) / (20f * 1024 * 1024)) * 0.85f)
        for ((i, bar) in waveBars.withIndex()) {
            val p = ((t + i * 0.7) % 6.28)
            val h = ((0.45 + 0.55 * Math.abs(Math.sin(p))) * amp * maxH).toInt().coerceIn(dp(2), maxH)
            val lp = bar.layoutParams as LinearLayout.LayoutParams
            lp.height = h
            bar.layoutParams = lp
            bar.setBackgroundColor(if (h > maxH / 3) done else dim)
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    // ===== 吞吐 =====
    private fun render(all: List<TaskView>) {
        val speed = all.filter { it.isActive() }.sumOf { it.speed }
        val (num, unit) = splitSpeed(speed)
        speedValue.text = num
        speedUnit.text = unit
        val active = all.count { it.isActive() }
        uploadText.text = "0 B/s"
        activeText.text = active.toString()
        freeText.text = fmtBytes(freeSpace())
        if (active == 0) globalPaused = false
        globalPauseBtn.setImageResource(if (globalPaused) R.drawable.ic_play else R.drawable.ic_pause)
        hostDot.setBackgroundResource(if (active > 0) R.drawable.bg_fab else R.drawable.bg_dot_off)
        updateWave(active > 0 || speed > 0, speed)

        // Tab 计数
        val counts = tabs.indices.joinToString(",") { countFor(all, it).toString() }
        if (counts != lastTabCounts) {
            for ((i, tv) in tabViews.withIndex()) tv.count.text = countFor(all, i).toString()
            lastTabCounts = counts
        }

        renderChips(all)
        val show = filtered(all)
        historyTitle.text = "历史 " + show.size + " 个任务"
        headerTitle.text = if (searchQuery != null) "搜索" else "下载"
        renderList(show)
    }

    private fun splitSpeed(speed: Long): Pair<String, String> {
        if (speed < 1024) return speed.toString() to "B/s"
        val kb = speed / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1f", kb) to "KB/s"
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.1f", mb) to "MB/s"
        return String.format(Locale.US, "%.2f", mb / 1024.0) to "GB/s"
    }

    private fun toggleAll() {
        val list = DownloadManager.tasks.value
        if (globalPaused) {
            list.filter { it.state == "PAUSED" }.forEach { DownloadManager.resume(it.taskId) }
            globalPaused = false
        } else {
            val active = list.filter { it.isActive() }
            if (active.isEmpty()) {
                Toast.makeText(this, "没有正在下载的任务", Toast.LENGTH_SHORT).show()
                return
            }
            active.forEach { DownloadManager.pause(it.taskId) }
            globalPaused = true
        }
        globalPauseBtn.setImageResource(if (globalPaused) R.drawable.ic_play else R.drawable.ic_pause)
    }

    private fun freeSpace(): Long = runCatching {
        StatFs(downloadDir().absolutePath).availableBytes
    }.getOrDefault(0L)

    // ===== 过滤 =====
    private fun filtered(list: List<TaskView>): List<TaskView> {
        var out = when (tabFilter) {
            1 -> list.filter { it.isActive() }
            2 -> list.filter { it.state == "COMPLETED" }
            3 -> list.filter { it.state == "SEEDING" }
            4 -> list.filter { it.state == "FAILED" }
            5 -> list.filter { it.state == "PAUSED" }
            else -> list
        }
        if (categoryFilter != "全部") out = out.filter { categoryOf(it.fileName) == categoryFilter }
        val q = searchQuery
        if (!q.isNullOrBlank()) {
            out = out.filter { it.fileName.contains(q, true) || it.url.contains(q, true) }
        }
        return out.sortedByDescending { it.taskId }
    }

    /** FluxDown 的 FileCategory 映射到 8 个分类 */
    private fun categoryOf(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "mp4", "mkv", "avi", "mov", "webm", "flv", "m4v", "ts", "m3u8" -> "视频"
            "mp3", "flac", "aac", "wav", "m4a", "ogg", "opus" -> "音频"
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv" -> "文档"
            "jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "heic" -> "图片"
            "apk", "exe", "msi", "dmg", "ipa", "deb", "rpm", "appimage" -> "程序"
            "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "iso" -> "压缩包"
            "epub", "mobi", "azw3", "fb2" -> "电子书"
            else -> "其他"
        }
    }

    private fun catColor(cat: String): Int = ContextCompat.getColor(
        this,
        when (cat) {
            "视频" -> R.color.catVideo
            "音频" -> R.color.catAudio
            "文档" -> R.color.catDocument
            "图片" -> R.color.catImage
            "程序" -> R.color.catProgram
            "压缩包" -> R.color.catArchive
            "电子书" -> R.color.catEbook
            else -> R.color.catOther
        }
    )

    private fun catIcon(cat: String): Int = when (cat) {
        "视频", "音频", "图片" -> R.drawable.ic_media
        "压缩包", "程序" -> R.drawable.ic_folder
        "文档", "电子书" -> R.drawable.ic_file
        else -> R.drawable.ic_file
    }

    private fun renderChips(all: List<TaskView>) {
        val cats = listOf("全部", "视频", "音频", "文档", "图片", "程序", "压缩包", "电子书", "其他")
        val counts = cats.associateWith { c ->
            if (c == "全部") all.size else all.count { categoryOf(it.fileName) == c }
        }
        val key = cats.joinToString(",") { "$it=${counts[it]}" } + "|" + categoryFilter
        if (key == lastChipCounts) return
        lastChipCounts = key

        chipRow.removeAllViews()
        for (c in cats) {
            // 计数为 0 的非「全部」分类不显示，避免空胶囊堆积
            if (c != "全部" && (counts[c] ?: 0) == 0 && c != categoryFilter) continue
            val v = LayoutInflater.from(this).inflate(R.layout.item_chip, chipRow, false)
            val dot = v.findViewById<View>(R.id.chipDot)
            val label = v.findViewById<TextView>(R.id.chipText)
            val count = v.findViewById<TextView>(R.id.chipCount)
            val on = c == categoryFilter
            v.setBackgroundResource(if (on) R.drawable.bg_chip_on else R.drawable.bg_chip)
            label.text = c
            label.setTextColor(ContextCompat.getColor(this, if (on) R.color.accentHi else R.color.inkMuted))
            count.text = (counts[c] ?: 0).toString()
            count.setTextColor(ContextCompat.getColor(this, if (on) R.color.accentHi else R.color.inkFaint))
            dot.visibility = if (c == "全部") View.GONE else View.VISIBLE
            if (c != "全部") dot.background.mutate().setTint(catColor(c))
            v.setOnClickListener {
                categoryFilter = if (categoryFilter == c && c != "全部") "全部" else c
                lastOrder = ""
                render(DownloadManager.tasks.value)
            }
            chipRow.addView(v)
        }
    }

    private fun showSearchDialog() {
        val input = EditText(this).apply {
            hint = "按文件名或链接搜索"
            setText(searchQuery ?: "")
            setTextColor(ContextCompat.getColor(context, R.color.ink))
            setHintTextColor(ContextCompat.getColor(context, R.color.inkFaint))
            setPadding(40, 30, 40, 30)
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("搜索任务")
            .setView(input)
            .setPositiveButton("搜索") { _, _ ->
                searchQuery = input.text.toString().trim().ifBlank { null }
                lastOrder = ""
                render(DownloadManager.tasks.value)
            }
            .setNegativeButton("清除") { _, _ ->
                searchQuery = null
                lastOrder = ""
                render(DownloadManager.tasks.value)
            }
            .show()
    }

    private fun showViewOptions() {
        val items = arrayOf(
            "全部任务", "只看下载中", "只看已完成", "只看失败", "只看已暂停",
            "清除搜索与分类", "导出链接清单（TXT）",
        )
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("视图选项")
            .setItems(items) { _, i ->
                when (i) {
                    0 -> { categoryFilter = "全部"; searchQuery = null; selectTab(0) }
                    1 -> selectTab(1)
                    2 -> selectTab(2)
                    3 -> selectTab(4)
                    4 -> selectTab(5)
                    5 -> { categoryFilter = "全部"; searchQuery = null; lastOrder = "" }
                    6 -> exportTxt()
                }
                render(DownloadManager.tasks.value)
            }
            .show()
    }

    /** 批量导出：把当前筛选结果的链接、目标路径、状态写成 TXT（对齐 FluxDown 的批量 TXT 导出）。 */
    private fun exportTxt() {
        val list = filtered(DownloadManager.tasks.value)
        if (list.isEmpty()) {
            Toast.makeText(this, "当前没有可导出的任务", Toast.LENGTH_SHORT).show()
            return
        }
        lifecycleScope.launch(Dispatchers.IO) {
            val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                .format(java.util.Date())
            val out = File(downloadDir(), "turbodl_export_$stamp.txt")
            val ok = runCatching {
                out.writeText(
                    list.joinToString("\n") {
                        listOf(it.url, it.destPath, it.state, fmtBytes(it.total))
                            .joinToString("\t")
                    }
                )
            }.isSuccess
            withContext(Dispatchers.Main) {
                Toast.makeText(
                    this@MainActivity,
                    if (ok) "已导出 " + list.size + " 条 → " + out.absolutePath else "导出失败",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // ===== 列表 =====
    private fun renderList(show: List<TaskView>) {
        val order = show.joinToString(",") { it.taskId.toString() }
        if (order != lastOrder) {
            taskContainer.removeAllViews()
            cards.clear()
            if (show.isEmpty()) {
                val tv = TextView(this).apply {
                    text = when {
                        !searchQuery.isNullOrBlank() -> "没有匹配「" + searchQuery + "」的任务"
                        tabFilter == 1 -> "没有正在下载的任务"
                        tabFilter == 2 -> "还没有完成的任务"
                        tabFilter == 4 -> "没有失败的任务"
                        else -> "还没有任务，点右下角 + 粘贴链接开始下载"
                    }
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.inkFaint))
                    textSize = 13f
                    setPadding(8, 64, 8, 64)
                    gravity = android.view.Gravity.CENTER
                }
                taskContainer.addView(tv)
                lastOrder = ""
                return
            }
            for (v in show) {
                val row = LayoutInflater.from(this).inflate(R.layout.item_task, taskContainer, false)
                val bar = row.findViewById<LinearLayout>(R.id.segBar)
                val segs = (0 until SEGMENTS).map {
                    View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                            .also { lp -> lp.marginEnd = if (it == SEGMENTS - 1) 0 else 2 }
                        setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.flowRemain))
                    }
                }
                segs.forEach { bar.addView(it) }
                val card = TaskCard(
                    row = row,
                    tileBg = row.findViewById(R.id.typeTileBg),
                    icon = row.findViewById(R.id.typeIcon),
                    name = row.findViewById(R.id.taskName),
                    status = row.findViewById(R.id.taskStatus),
                    segBar = bar,
                    action = row.findViewById(R.id.actionBtn),
                    catDot = row.findViewById(R.id.catDot),
                    seriesTag = row.findViewById(R.id.seriesTag),
                    segments = segs,
                )
                card.action.setOnClickListener { onAction(v.taskId) }
                row.setOnLongClickListener { showTaskMenu(v); true }
                cards[v.taskId] = card
                updateCard(card, v)
                taskContainer.addView(row)
            }
            lastOrder = order
        } else {
            for (v in show) cards[v.taskId]?.let { updateCard(it, v) }
        }
    }

    private fun showTaskMenu(v: TaskView) {
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(v.fileName)
            .setItems(arrayOf("复制下载链接", "移除任务（保留文件）", "移除任务并删除文件")) { _, i ->
                when (i) {
                    0 -> {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("url", v.url))
                        Toast.makeText(this, "已复制链接", Toast.LENGTH_SHORT).show()
                    }
                    1 -> DownloadManager.cancel(v.taskId, false)
                    2 -> DownloadManager.cancel(v.taskId, true)
                }
            }
            .show()
    }

    private fun onAction(id: Long) {
        val v = DownloadManager.tasks.value.firstOrNull { it.taskId == id } ?: return
        // 从磁盘恢复的历史记录不在引擎里：暂停/继续对它们无效，只能重新提交
        if (!v.resumable) {
            if (v.state == "COMPLETED") {
                Toast.makeText(this, v.destPath, Toast.LENGTH_LONG).show()
            } else {
                retry(v)
            }
            return
        }
        when {
            v.state == "FAILED" -> retry(v)
            v.state == "PAUSED" -> DownloadManager.resume(id)
            v.state == "COMPLETED" -> Toast.makeText(this, v.destPath, Toast.LENGTH_LONG).show()
            v.isActive() -> DownloadManager.pause(id)
            else -> retry(v)
        }
    }

    private fun retry(v: TaskView) {
        if (v.url.isBlank()) {
            Toast.makeText(this, "缺少原始链接，无法重试", Toast.LENGTH_SHORT).show()
            return
        }
        DownloadManager.cancel(v.taskId, false)
        lifecycleScope.launch(Dispatchers.IO) {
            val id = DownloadManager.submit(v.url, File(v.destPath))
            withContext(Dispatchers.Main) {
                if (id == null) Toast.makeText(this@MainActivity, "重试提交失败", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun updateCard(card: TaskCard, v: TaskView) {
        card.name.text = v.fileName
        val cat = categoryOf(v.fileName)
        val color = catColor(cat)
        card.tileBg.background.mutate().setTint(
            Color.argb(46, Color.red(color), Color.green(color), Color.blue(color))
        )
        card.icon.setImageResource(catIcon(cat))
        card.icon.setColorFilter(color)
        card.catDot.background.mutate().setTint(color)

        // 剧集分组：同一部剧的多集折叠在同一组内（FluxDown 的 series grouping）
        val series = SeriesTitle.of(v.fileName)
        if (series == null) {
            card.seriesTag.visibility = View.GONE
        } else {
            val episodes = DownloadManager.tasks.value.count { SeriesTitle.of(it.fileName) == series }
            card.seriesTag.text = if (episodes > 1) "$series · $episodes 集" else series
            card.seriesTag.visibility = View.VISIBLE
        }

        val pct = if (v.total > 0) (v.downloaded * 100 / v.total).toInt().coerceIn(0, 100) else -1
        val failed = v.state == "FAILED"

        card.status.text = when (v.state) {
            "COMPLETED" -> fmtBytes(v.total) + "  ·  " + fmtTime(v.createdAt) + "  ·  HTTP"
            "FAILED" -> v.error ?: "下载失败"
            "PAUSED" -> "已暂停 · " + (if (pct >= 0) "$pct%  " else "") +
                fmtBytes(v.downloaded) + " / " + fmtBytes(v.total)
            "QUEUED" -> "排队中"
            "PROBING" -> "探测中"
            "MERGING" -> "合并分片" + (if (pct >= 0) " $pct%" else "")
            "CANCELED" -> "已取消"
            else -> {
                val sb = StringBuilder()
                if (pct >= 0) sb.append(pct).append("%  ")
                sb.append(fmtBytes(v.downloaded))
                if (v.total > 0) sb.append(" / ").append(fmtBytes(v.total))
                if (v.speed > 0) sb.append("  ·  ").append(fmtBytes(v.speed)).append("/s")
                if (v.connections > 0) sb.append("  ·  ").append(v.connections).append(" 连接")
                if (v.etaMillis > 0) sb.append("  ·  ").append(fmtEta(v.etaMillis))
                sb.toString()
            }
        }
        card.status.setTextColor(
            ContextCompat.getColor(
                this,
                when (v.state) {
                    "FAILED" -> R.color.coralText
                    "PAUSED" -> R.color.amberText
                    else -> R.color.inkMuted
                }
            )
        )

        val filled = if (pct >= 0) (pct * SEGMENTS / 100.0).toInt().coerceIn(0, SEGMENTS) else 0
        val segColor = when {
            failed -> R.color.flowFail
            v.state == "COMPLETED" -> R.color.flowDone
            v.state == "PAUSED" -> R.color.amber
            else -> R.color.accentHi
        }
        for (i in 0 until SEGMENTS) {
            card.segments[i].setBackgroundColor(
                ContextCompat.getColor(this, if (i < filled) segColor else R.color.flowRemain)
            )
        }

        card.action.setImageResource(
            when {
                v.state == "FAILED" -> R.drawable.ic_retry
                v.state == "PAUSED" -> R.drawable.ic_play
                v.state == "COMPLETED" -> R.drawable.ic_folder
                v.isActive() -> R.drawable.ic_pause
                else -> R.drawable.ic_retry
            }
        )
        card.action.setColorFilter(ContextCompat.getColor(this, if (failed) R.color.coralText else R.color.inkMuted))
    }

    // ===== 输入 =====
    private fun pasteFromClipboard() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip
        val text = if (clip != null && clip.itemCount > 0)
            clip.getItemAt(0).coerceToText(this).toString().trim() else ""
        val url = text.lines().firstOrNull { it.startsWith("http://") || it.startsWith("https://") }
        if (url != null) {
            urlInput.setText(url)
            Toast.makeText(this, "已粘贴链接", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "剪贴板里没有链接", Toast.LENGTH_SHORT).show()
        }
    }

    private fun isWifiConnected(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val n = cm.activeNetwork ?: return false
        val c = cm.getNetworkCapabilities(n) ?: return false
        return c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    private fun startDownload() {
        val url = urlInput.text.toString().trim()
        val isMagnet = url.startsWith("magnet:")
        val isTorrent = url.startsWith("http://") || url.startsWith("https://")
        if (!isMagnet && !isTorrent) {
            Toast.makeText(this, "请输入 HTTP/HTTPS 直链或 magnet 磁力链", Toast.LENGTH_SHORT).show()
            return
        }
        // BitTorrent / Magnet 走官方 native 引擎，目标必须是目录
        if (isMagnet || url.endsWith(".torrent", ignoreCase = true)) {
            if (!NativeEngine.available) {
                Toast.makeText(this, "native 引擎未加载，无法下载 BT", Toast.LENGTH_LONG).show()
                return
            }
            urlInput.setText("")
            inputPanel.visibility = View.GONE
            val dir = File(downloadDir(), "BT_" + System.currentTimeMillis())
            lifecycleScope.launch(Dispatchers.IO) {
                val id = DownloadManager.submitTorrent(url, dir)
                withContext(Dispatchers.Main) {
                    if (id == null) {
                        Toast.makeText(this@MainActivity, "BT 提交失败", Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(this@MainActivity, "已加入队列：" + dir.name, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            return
        }
        if (settings.wifiOnly && !isWifiConnected()) {
            Toast.makeText(this, "已设置仅 Wi-Fi 下载，当前不在 Wi-Fi", Toast.LENGTH_LONG).show()
            return
        }
        val dest = File(downloadDir(), guessFileName(url))
        urlInput.setText("")
        inputPanel.visibility = View.GONE
        selectTab(1)

        lifecycleScope.launch(Dispatchers.IO) {
            val id = DownloadManager.submit(url, dest)
            withContext(Dispatchers.Main) {
                if (id == null) Toast.makeText(this@MainActivity, "提交失败，请检查设置", Toast.LENGTH_LONG).show()
                else Toast.makeText(this@MainActivity, "已加入队列：" + dest.name, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun downloadDir(): File {
        val pub = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        return if (pub != null && (pub.exists() || pub.mkdirs())) pub else filesDir
    }

    private fun guessFileName(url: String): String {
        val path = url.substringBefore('?').substringBefore('#')
        var last = path.substringAfterLast('/')
        if (last.isBlank() || last.contains('?')) last = "download_" + System.currentTimeMillis()
        return if (last.contains('.')) last else last + ".bin"
    }

    private fun fmtBytes(b: Long): String {
        if (b < 0) return "--"
        if (b < 1024) return b.toString() + " B"
        val kb = b / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }

    private fun fmtEta(ms: Long): String {
        val s = ms / 1000
        if (s < 60) return s.toString() + "s"
        val m = s / 60
        if (m < 60) return m.toString() + "m" + (s % 60) + "s"
        return (m / 60).toString() + "h" + (m % 60) + "m"
    }

    private fun fmtTime(ms: Long): String =
        java.text.SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(java.util.Date(ms))

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val text = when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        }
        if (!text.isNullOrBlank()) {
            val url = text.trim().lines().firstOrNull {
                it.startsWith("http://") || it.startsWith("https://")
            } ?: return
            urlInput.setText(url)
            inputPanel.visibility = View.VISIBLE
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onStop() {
        super.onStop()
        DownloadManager.persist(this)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (!settings.foregroundService) DownloadManager.shutdown()
    }

    companion object {
        private const val SEGMENTS = 24
    }
}

private fun TaskView.isActive(): Boolean =
    state == "QUEUED" || state == "PROBING" || state == "DOWNLOADING" || state == "MERGING"

/** 引擎中正在运行（含排队）。 */
internal fun TaskView.isRunning(): Boolean = isActive()
