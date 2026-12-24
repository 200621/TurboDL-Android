package dev.turbodl.app

import android.os.Bundle
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/**
 * 设置页：暴露 TurboConfig 全部 50 个可调参数 + 插件开关 + 应用行为。
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var s: SettingsStore

    private lateinit var conn: EditText
    private lateinit var conc: EditText
    private lateinit var totalConn: EditText
    private lateinit var perHost: EditText
    private lateinit var idle: EditText
    private lateinit var keepAlive: EditText
    private lateinit var tailMin: EditText
    private lateinit var maxSplits: EditText
    private lateinit var minSeg: EditText
    private lateinit var block: EditText
    private lateinit var segPerConn: EditText
    private lateinit var maxSegPerTask: EditText
    private lateinit var backpressure: EditText
    private lateinit var warmUpCount: EditText
    private lateinit var warmUpParallel: EditText
    private lateinit var slowStartInit: EditText
    private lateinit var speed: EditText
    private lateinit var retry: EditText
    private lateinit var connTimeout: EditText
    private lateinit var readTimeout: EditText
    private lateinit var probeTimeout: EditText
    private lateinit var probeRetries: EditText
    private lateinit var stallTimeout: EditText
    private lateinit var maxStall: EditText
    private lateinit var warmUpTimeout: EditText
    private lateinit var proxyMode: EditText
    private lateinit var proxyHost: EditText
    private lateinit var proxyPort: EditText
    private lateinit var proxyUser: EditText
    private lateinit var proxyPass: EditText
    private lateinit var ua: EditText
    private lateinit var ioBuf: EditText
    private lateinit var ioBudget: EditText
    private lateinit var progressMs: EditText
    private lateinit var adaptiveMode: EditText
    private lateinit var dnsMode: EditText
    private lateinit var dnsHosts: EditText
    private lateinit var dnsDoh: EditText
    private lateinit var httpPolicy: EditText
    private lateinit var workDir: EditText

    private lateinit var cHls: CheckBox
    private lateinit var cParser: CheckBox
    private lateinit var cJs: CheckBox
    private lateinit var cDynSeg: CheckBox
    private lateinit var cTail: CheckBox
    private lateinit var cOverlap: CheckBox
    private lateinit var cBuffered: CheckBox
    private lateinit var cWarmUp: CheckBox
    private lateinit var cSlowStart: CheckBox
    private lateinit var cAdaptive: CheckBox
    private lateinit var cForceHttp1: CheckBox
    private lateinit var cTrustAll: CheckBox
    private lateinit var cSkipProbe: CheckBox
    private lateinit var cTrustWeak: CheckBox
    private lateinit var cDirectIo: CheckBox
    private lateinit var cFg: CheckBox
    private lateinit var cNotify: CheckBox
    private lateinit var cWifi: CheckBox

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        s = SettingsStore(this)
        bind()
        load()
        findViewById<Button>(R.id.cancelBtn).setOnClickListener { finish() }
        findViewById<Button>(R.id.resetBtn).setOnClickListener { resetToDefaults() }
        findViewById<Button>(R.id.saveBtn).setOnClickListener { saveAndApply() }
    }

    private fun bind() {
        conn = findViewById(R.id.connInput)
        conc = findViewById(R.id.concurrentInput)
        totalConn = findViewById(R.id.totalConnInput)
        perHost = findViewById(R.id.perHostInput)
        idle = findViewById(R.id.idleInput)
        keepAlive = findViewById(R.id.keepAliveInput)
        tailMin = findViewById(R.id.tailMinInput)
        maxSplits = findViewById(R.id.maxSplitsInput)
        minSeg = findViewById(R.id.minSegInput)
        block = findViewById(R.id.blockInput)
        segPerConn = findViewById(R.id.segPerConnInput)
        maxSegPerTask = findViewById(R.id.maxSegPerTaskInput)
        backpressure = findViewById(R.id.backpressureInput)
        warmUpCount = findViewById(R.id.warmUpCountInput)
        warmUpParallel = findViewById(R.id.warmUpParallelInput)
        slowStartInit = findViewById(R.id.slowStartInitInput)
        speed = findViewById(R.id.speedInput)
        retry = findViewById(R.id.retryInput)
        connTimeout = findViewById(R.id.connTimeoutInput)
        readTimeout = findViewById(R.id.readTimeoutInput)
        probeTimeout = findViewById(R.id.probeTimeoutInput)
        probeRetries = findViewById(R.id.probeRetriesInput)
        stallTimeout = findViewById(R.id.stallTimeoutInput)
        maxStall = findViewById(R.id.maxStallInput)
        warmUpTimeout = findViewById(R.id.warmUpTimeoutInput)
        proxyMode = findViewById(R.id.proxyModeInput)
        proxyHost = findViewById(R.id.proxyHostInput)
        proxyPort = findViewById(R.id.proxyPortInput)
        proxyUser = findViewById(R.id.proxyUserInput)
        proxyPass = findViewById(R.id.proxyPassInput)
        ua = findViewById(R.id.uaInput)
        ioBuf = findViewById(R.id.ioBufInput)
        ioBudget = findViewById(R.id.ioBudgetInput)
        progressMs = findViewById(R.id.progressMsInput)
        adaptiveMode = findViewById(R.id.adaptiveModeInput)
        dnsMode = findViewById(R.id.dnsModeInput)
        dnsHosts = findViewById(R.id.dnsHostsInput)
        dnsDoh = findViewById(R.id.dnsDohInput)
        httpPolicy = findViewById(R.id.httpPolicyInput)
        workDir = findViewById(R.id.workDirInput)

        cHls = findViewById(R.id.hlsCheck)
        cParser = findViewById(R.id.parserCheck)
        cJs = findViewById(R.id.jsCheck)
        cDynSeg = findViewById(R.id.dynSegCheck)
        cTail = findViewById(R.id.tailAssistCheck)
        cOverlap = findViewById(R.id.overlapCheck)
        cBuffered = findViewById(R.id.bufferedWriteCheck)
        cWarmUp = findViewById(R.id.warmUpCheck)
        cSlowStart = findViewById(R.id.slowStartCheck)
        cAdaptive = findViewById(R.id.adaptiveCheck)
        cForceHttp1 = findViewById(R.id.forceHttp1Check)
        cTrustAll = findViewById(R.id.trustAllCheck)
        cSkipProbe = findViewById(R.id.skipProbeCheck)
        cTrustWeak = findViewById(R.id.trustWeakCheck)
        cDirectIo = findViewById(R.id.directIoCheck)
        cFg = findViewById(R.id.fgCheck)
        cNotify = findViewById(R.id.notifyCheck)
        cWifi = findViewById(R.id.wifiCheck)
    }

    private fun EditText.num(v: Long) {
        setText(v.toString())
    }

    private fun load() {
        conn.num(s.maxConnectionsPerTask.toLong())
        conc.num(s.maxConcurrentTasks.toLong())
        totalConn.num(s.maxTotalConnections.toLong())
        perHost.num(s.maxConnectionsPerHost.toLong())
        idle.num(s.maxIdleConnections.toLong())
        keepAlive.num(s.keepAliveSeconds.toLong())
        tailMin.num(s.tailAssistMinKB.toLong())
        maxSplits.num(s.maxSplitsPerSegment.toLong())
        minSeg.num(s.minSegmentSizeKB.toLong())
        block.num(s.blockSizeKB.toLong())
        segPerConn.num(s.segmentsPerConnection.toLong())
        maxSegPerTask.num(s.maxSegmentsPerTask.toLong())
        backpressure.num(s.backpressureConsecutiveFailures.toLong())
        warmUpCount.num(s.warmUpConnectionCount.toLong())
        warmUpParallel.num(s.warmUpMaxParallel.toLong())
        slowStartInit.num(s.slowStartInitial.toLong())
        speed.num(s.globalSpeedLimitKBps.toLong())
        retry.num(s.maxRetries.toLong())
        connTimeout.num(s.connectTimeoutMs)
        readTimeout.num(s.readTimeoutMs)
        probeTimeout.num(s.probeTimeoutMs)
        probeRetries.num(s.probeRetries.toLong())
        stallTimeout.num(s.stallTimeoutMs)
        maxStall.num(s.maxStallRecoveries.toLong())
        warmUpTimeout.num(s.warmUpTimeoutMs)
        proxyMode.setText(s.proxyMode)
        proxyHost.setText(s.proxyHost)
        proxyPort.num(s.proxyPort.toLong())
        proxyUser.setText(s.proxyUser)
        proxyPass.setText(s.proxyPass)
        ua.setText(s.userAgent)
        ioBuf.num(s.ioBufferSizeKB.toLong())
        ioBudget.num(s.ioBufferTotalBudgetMB.toLong())
        progressMs.num(s.progressIntervalMs.toLong())
        adaptiveMode.setText(s.adaptiveConcurrencyMode)
        dnsMode.setText(s.dnsMode)
        dnsHosts.setText(s.dnsHosts)
        dnsDoh.setText(s.dnsDohUrl)
        httpPolicy.setText(s.httpVersionPolicy)
        workDir.setText(s.workDir)

        cHls.isChecked = s.useHls
        cParser.isChecked = s.useParser
        cJs.isChecked = s.useJsLoader
        cDynSeg.isChecked = s.dynamicSegmentation
        cTail.isChecked = s.tailAssist
        cOverlap.isChecked = s.overlapMerge
        cBuffered.isChecked = s.bufferedSegmentWrite
        cWarmUp.isChecked = s.warmUpConnections
        cSlowStart.isChecked = s.slowStart
        cAdaptive.isChecked = s.adaptiveConcurrency
        cForceHttp1.isChecked = s.forceHttp1
        cTrustAll.isChecked = s.trustAllCerts
        cSkipProbe.isChecked = s.skipProbeWhenSizeKnown
        cTrustWeak.isChecked = s.trustWeakValidator
        cDirectIo.isChecked = s.useDirectIoBuffers
        cFg.isChecked = s.foregroundService
        cNotify.isChecked = s.notifications
        cWifi.isChecked = s.wifiOnly

        findViewById<TextView>(R.id.hintText).text =
            "当前引擎：每任务 " + s.maxConnectionsPerTask + " 连接 · 并发 " +
                s.maxConcurrentTasks + " 任务 · 插件 " +
                listOfNotNull(
                    "HLS".takeIf { s.useHls },
                    "解析器".takeIf { s.useParser },
                    "JS".takeIf { s.useJsLoader },
                ).joinToString("+").ifBlank { "无" }
    }

    private fun EditText.intOr(def: Int) = text.toString().trim().toIntOrNull() ?: def
    private fun EditText.longOr(def: Long) = text.toString().trim().toLongOrNull() ?: def

    private fun saveAndApply() {
        s.maxConnectionsPerTask = conn.intOr(s.maxConnectionsPerTask)
        s.maxConcurrentTasks = conc.intOr(s.maxConcurrentTasks)
        s.maxTotalConnections = totalConn.intOr(s.maxTotalConnections)
        s.maxConnectionsPerHost = perHost.intOr(s.maxConnectionsPerHost)
        s.maxIdleConnections = idle.intOr(s.maxIdleConnections)
        s.keepAliveSeconds = keepAlive.intOr(s.keepAliveSeconds)
        s.tailAssistMinKB = tailMin.intOr(s.tailAssistMinKB)
        s.maxSplitsPerSegment = maxSplits.intOr(s.maxSplitsPerSegment)
        s.minSegmentSizeKB = minSeg.intOr(s.minSegmentSizeKB)
        s.blockSizeKB = block.intOr(s.blockSizeKB)
        s.segmentsPerConnection = segPerConn.intOr(s.segmentsPerConnection)
        s.maxSegmentsPerTask = maxSegPerTask.intOr(s.maxSegmentsPerTask)
        s.backpressureConsecutiveFailures = backpressure.intOr(s.backpressureConsecutiveFailures)
        s.warmUpConnectionCount = warmUpCount.intOr(s.warmUpConnectionCount)
        s.warmUpMaxParallel = warmUpParallel.intOr(s.warmUpMaxParallel)
        s.slowStartInitial = slowStartInit.intOr(s.slowStartInitial)
        s.globalSpeedLimitKBps = speed.intOr(s.globalSpeedLimitKBps)
        s.maxRetries = retry.intOr(s.maxRetries)
        s.connectTimeoutMs = connTimeout.longOr(s.connectTimeoutMs)
        s.readTimeoutMs = readTimeout.longOr(s.readTimeoutMs)
        s.probeTimeoutMs = probeTimeout.longOr(s.probeTimeoutMs)
        s.probeRetries = probeRetries.intOr(s.probeRetries)
        s.stallTimeoutMs = stallTimeout.longOr(s.stallTimeoutMs)
        s.maxStallRecoveries = maxStall.intOr(s.maxStallRecoveries)
        s.warmUpTimeoutMs = warmUpTimeout.longOr(s.warmUpTimeoutMs)
        s.proxyMode = proxyMode.text.toString().trim().lowercase().ifBlank { "direct" }
        s.proxyHost = proxyHost.text.toString().trim()
        s.proxyPort = proxyPort.intOr(0)
        s.proxyUser = proxyUser.text.toString().trim()
        s.proxyPass = proxyPass.text.toString()
        s.userAgent = ua.text.toString().trim().ifBlank { SettingsStore.DEFAULT_UA }
        s.ioBufferSizeKB = ioBuf.intOr(s.ioBufferSizeKB)
        s.ioBufferTotalBudgetMB = ioBudget.intOr(s.ioBufferTotalBudgetMB)
        s.progressIntervalMs = progressMs.intOr(s.progressIntervalMs)
        s.adaptiveConcurrencyMode = adaptiveMode.text.toString().trim().uppercase().ifBlank { "DOWNWARD" }
        s.dnsMode = dnsMode.text.toString().trim().lowercase().ifBlank { "system" }
        s.dnsHosts = dnsHosts.text.toString().trim()
        s.dnsDohUrl = dnsDoh.text.toString().trim()
        s.httpVersionPolicy = httpPolicy.text.toString().trim().uppercase().ifBlank { "UNSET" }
        s.workDir = workDir.text.toString().trim()

        s.useHls = cHls.isChecked
        s.useParser = cParser.isChecked
        s.useJsLoader = cJs.isChecked
        s.dynamicSegmentation = cDynSeg.isChecked
        s.tailAssist = cTail.isChecked
        s.overlapMerge = cOverlap.isChecked
        s.bufferedSegmentWrite = cBuffered.isChecked
        s.warmUpConnections = cWarmUp.isChecked
        s.slowStart = cSlowStart.isChecked
        s.adaptiveConcurrency = cAdaptive.isChecked
        s.forceHttp1 = cForceHttp1.isChecked
        s.trustAllCerts = cTrustAll.isChecked
        s.skipProbeWhenSizeKnown = cSkipProbe.isChecked
        s.trustWeakValidator = cTrustWeak.isChecked
        s.useDirectIoBuffers = cDirectIo.isChecked
        s.foregroundService = cFg.isChecked
        s.notifications = cNotify.isChecked
        s.wifiOnly = cWifi.isChecked

        DownloadManager.rebuild(s)
        Toast.makeText(this, "已保存，引擎已重建", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun resetToDefaults() {
        val sp = getSharedPreferences("turbodl_settings", MODE_PRIVATE)
        sp.edit().clear().apply()
        s = SettingsStore(this)
        load()
        Toast.makeText(this, "已恢复默认（点保存生效）", Toast.LENGTH_SHORT).show()
    }
}
