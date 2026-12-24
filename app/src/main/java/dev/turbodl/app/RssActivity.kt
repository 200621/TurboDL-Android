package dev.turbodl.app

import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 订阅（RSS）管理：增删订阅、关键词过滤、自动下载开关、手动抓取。
 */
class RssActivity : AppCompatActivity() {

    private lateinit var store: RssStore
    private lateinit var list: LinearLayout
    private lateinit var empty: TextView
    private var feeds = mutableListOf<RssFeed>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_rss)
        store = RssStore(this)
        list = findViewById(R.id.feedList)
        empty = findViewById(R.id.emptyText)
        findViewById<View>(R.id.backBtn).setOnClickListener { finish() }
        findViewById<View>(R.id.addBtn).setOnClickListener { showNewDialog() }
        findViewById<View>(R.id.fetchAllBtn).setOnClickListener { fetchAll() }
        feeds = store.loadFeeds()
        render()
    }

    private fun render() {
        list.removeAllViews()
        empty.visibility = if (feeds.isEmpty()) View.VISIBLE else View.GONE
        for (f in feeds) {
            val row = LayoutInflater.from(this).inflate(R.layout.item_feed, list, false)
            row.findViewById<TextView>(R.id.feedName).text =
                f.name.ifBlank { f.url }
            val sub = row.findViewById<TextView>(R.id.feedSub)
            val parts = mutableListOf<String>()
            parts += if (f.enabled) "已启用" else "已暂停"
            if (f.include.isNotBlank()) parts += "含:" + f.include
            if (f.exclude.isNotBlank()) parts += "排除:" + f.exclude
            if (f.autoDownload) parts += "自动下载"
            if (f.lastFetchedAt > 0) parts += fmtTime(f.lastFetchedAt)
            sub.text = parts.joinToString("  ·  ")
            sub.setTextColor(
                ContextCompat.getColor(this, if (f.enabled) R.color.inkMuted else R.color.inkFaint)
            )
            val dot = row.findViewById<View>(R.id.feedDot)
            dot.background.mutate().setTint(
                ContextCompat.getColor(this, if (f.enabled) R.color.mint else R.color.catOther)
            )
            row.findViewById<ImageView>(R.id.feedAction).apply {
                setImageResource(R.drawable.ic_retry)
                setColorFilter(ContextCompat.getColor(this@RssActivity, R.color.inkMuted))
                setOnClickListener { fetchOne(f) }
            }
            row.setOnClickListener { showMenu(f) }
            list.addView(row)
        }
    }

    private fun showMenu(f: RssFeed) {
        val items = arrayOf(
            "编辑",
            if (f.enabled) "暂停订阅" else "启用订阅",
            if (f.autoDownload) "关闭自动下载" else "开启自动下载",
            "立即抓取",
            "删除",
        )
        AlertDialog.Builder(this)
            .setTitle(f.name.ifBlank { f.url })
            .setItems(items) { _, i ->
                when (i) {
                    0 -> showEditorDialog(f)
                    1 -> update(f.copy(enabled = !f.enabled))
                    2 -> update(f.copy(autoDownload = !f.autoDownload))
                    3 -> fetchOne(f)
                    4 -> {
                        feeds.removeAll { it.id == f.id }
                        store.saveFeeds(feeds)
                        render()
                    }
                }
            }
            .show()
    }

    private fun showEditorDialog(f: RssFeed) {
        val v = LayoutInflater.from(this).inflate(R.layout.dialog_feed, null)
        val name = v.findViewById<EditText>(R.id.fName)
        val url = v.findViewById<EditText>(R.id.fUrl)
        val inc = v.findViewById<EditText>(R.id.fInclude)
        val exc = v.findViewById<EditText>(R.id.fExclude)
        name.setText(f.name)
        url.setText(f.url)
        inc.setText(f.include)
        exc.setText(f.exclude)
        AlertDialog.Builder(this)
            .setTitle("编辑订阅")
            .setView(v)
            .setPositiveButton("保存") { _, _ ->
                val n = name.text.toString().trim()
                val u = url.text.toString().trim()
                if (u.isBlank()) {
                    Toast.makeText(this, "地址不能为空", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                update(
                    f.copy(
                        name = n,
                        url = u,
                        include = inc.text.toString().trim(),
                        exclude = exc.text.toString().trim(),
                    )
                )
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showNewDialog() {
        val v = LayoutInflater.from(this).inflate(R.layout.dialog_feed, null)
        v.findViewById<EditText>(R.id.fUrl).inputType = InputType.TYPE_TEXT_VARIATION_URI
        AlertDialog.Builder(this)
            .setTitle("新增订阅")
            .setView(v)
            .setPositiveButton("添加") { _, _ ->
                val url = v.findViewById<EditText>(R.id.fUrl).text.toString().trim()
                if (!url.startsWith("http")) {
                    Toast.makeText(this, "请输入 http(s) 地址", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val feed = RssFeed(
                    id = System.currentTimeMillis().toString(),
                    name = v.findViewById<EditText>(R.id.fName).text.toString().trim(),
                    url = url,
                    include = v.findViewById<EditText>(R.id.fInclude).text.toString().trim(),
                    exclude = v.findViewById<EditText>(R.id.fExclude).text.toString().trim(),
                )
                feeds.add(feed)
                store.saveFeeds(feeds)
                render()
                fetchOne(feed)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun update(f: RssFeed) {
        val i = feeds.indexOfFirst { it.id == f.id }
        if (i >= 0) feeds[i] = f
        store.saveFeeds(feeds)
        render()
    }

    private fun fetchOne(f: RssFeed) {
        Toast.makeText(this, "正在抓取…", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val r = store.fetch(f)
            val items = r.getOrNull()
            if (items == null) {
                Toast.makeText(
                    this@RssActivity,
                    "抓取失败：" + (r.exceptionOrNull()?.message ?: "未知错误"),
                    Toast.LENGTH_LONG
                ).show()
                return@launch
            }
            val seen = store.loadSeen()
            val matched = items.filter { store.matches(f, it) }
            val fresh = matched.filter { it.guid !in seen }
            update(f.copy(lastFetchedAt = System.currentTimeMillis()))
            Toast.makeText(
                this@RssActivity,
                "共 " + items.size + " 条，匹配 " + matched.size + " 条，新增 " + fresh.size + " 条",
                Toast.LENGTH_LONG
            ).show()

            if (f.autoDownload && fresh.isNotEmpty()) {
                var queued = 0
                for (it in fresh) {
                    val url = it.url
                    if (!url.startsWith("http")) continue
                    val dest = File(downloadDir(), guessName(it.title, url))
                    val id = withContext(Dispatchers.IO) { DownloadManager.submit(url, dest) }
                    if (id != null) {
                        queued++
                        seen += it.guid
                    }
                }
                store.saveSeen(seen)
                Toast.makeText(this@RssActivity, "已加入队列 " + queued + " 个", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun fetchAll() {
        val targets = feeds.filter { it.enabled }
        if (targets.isEmpty()) {
            Toast.makeText(this, "没有启用的订阅", Toast.LENGTH_SHORT).show()
            return
        }
        lifecycleScope.launch {
            var ok = 0
            var failed = 0
            var queued = 0
            val seen = store.loadSeen()
            for (f in targets) {
                val r = store.fetch(f)
                val items = r.getOrNull()
                if (items == null) {
                    failed++
                    continue
                }
                ok++
                val fresh = items.filter { store.matches(f, it) && it.guid !in seen }
                if (f.autoDownload) {
                    for (it in fresh) {
                        if (!it.url.startsWith("http")) continue
                        val dest = File(downloadDir(), guessName(it.title, it.url))
                        val id = withContext(Dispatchers.IO) { DownloadManager.submit(it.url, dest) }
                        if (id != null) {
                            queued++
                            seen += it.guid
                        }
                    }
                }
                update(f.copy(lastFetchedAt = System.currentTimeMillis()))
            }
            store.saveSeen(seen)
            Toast.makeText(
                this@RssActivity,
                "抓取完成：成功 " + ok + "，失败 " + failed + "，新增下载 " + queued,
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun downloadDir(): File =
        getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS) ?: filesDir

    private fun guessName(title: String, url: String): String {
        val last = url.substringBefore('?').substringAfterLast('/')
        if (last.contains('.')) return last
        val safe = title.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(120).ifBlank { "rss_" + System.currentTimeMillis() }
        return if (safe.contains('.')) safe else safe + ".bin"
    }

    private fun fmtTime(ms: Long): String =
        java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date(ms))
}
