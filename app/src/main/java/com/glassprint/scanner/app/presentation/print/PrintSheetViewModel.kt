package com.glassprint.scanner.app.presentation.print

import android.app.Application
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.glassprint.scanner.app.presentation.printer.PrintJobRunner
import com.glassprint.scanner.app.util.ui.ReviewPrompter
import com.glassprint.scanner.app.presentation.printer.PrinterHealth
import com.glassprint.scanner.app.presentation.printer.PrinterInfo
import com.glassprint.scanner.app.presentation.printer.PrinterRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

/** Holds the print sheet state so a running job survives rotation. */
class PrintSheetViewModel(app: Application) : AndroidViewModel(app) {

    sealed class Phase {
        object Setup : Phase()
        object Connecting : Phase()
        data class Sending(val current: Int, val total: Int) : Phase()
        data class Success(val printerName: String, val pages: Int, val copies: Int) : Phase()
        data class Failure(val kind: Kind, val printerName: String) : Phase()
    }

    enum class Kind { UNREACHABLE, NOT_READY, FAILED }

    private val _phase = MutableLiveData<Phase>(Phase.Setup)
    val phase: LiveData<Phase> = _phase

    private val _settings = MutableLiveData(PrintSettingsStore.load(app))
    val settings: LiveData<PrintSettings> = _settings

    private val _printer = MutableLiveData(PrinterRepository.load(app))
    val printer: LiveData<PrinterInfo?> = _printer

    private val _health = MutableLiveData(PrinterHealth.CHECKING)
    val health: LiveData<PrinterHealth> = _health

    private val _pageCount = MutableLiveData(0)
    val pageCount: LiveData<Int> = _pageCount

    private val _thumbnail = MutableLiveData<Bitmap?>()
    val thumbnail: LiveData<Bitmap?> = _thumbnail

    lateinit var file: File
        private set
    lateinit var jobName: String
        private set
    private var initialised = false
    private var job: Job? = null
    private var healthJob: Job? = null

    fun init(file: File, jobName: String) {
        if (initialised) return
        initialised = true
        this.file = file
        this.jobName = jobName
        viewModelScope.launch {
            val count = PrintJobRunner.pageCount(file)
            _pageCount.value = count
            _settings.value = _settings.value!!.copy(fromPage = 1, toPage = count.coerceAtLeast(1))
            _thumbnail.value = PrintJobRunner.renderThumbnail(file, 220)
        }
        refreshHealth()
    }

    fun update(transform: (PrintSettings) -> PrintSettings) {
        _settings.value = transform(_settings.value!!)
    }

    fun setPrinter(printer: PrinterInfo) {
        _printer.value = printer
        refreshHealth()
    }

    fun refreshHealth() {
        val p = _printer.value ?: return
        healthJob?.cancel()
        _health.value = PrinterHealth.CHECKING
        healthJob = viewModelScope.launch { _health.value = PrintJobRunner.checkHealth(p) }
    }

    /** Pages (zero-based) the current settings select, or null if the range is invalid. */
    fun selectedPages(): List<Int>? {
        val total = _pageCount.value ?: 0
        val s = _settings.value!!
        if (total == 0) return null
        if (s.allPages) return (0 until total).toList()
        if (s.fromPage < 1 || s.toPage > total || s.fromPage > s.toPage) return null
        return ((s.fromPage - 1) until s.toPage).toList()
    }

    fun start() {
        val printer = _printer.value ?: return
        val pages = selectedPages() ?: return
        val settings = _settings.value!!
        PrintSettingsStore.save(getApplication(), settings)
        job = viewModelScope.launch {
            val outcome = try {
                PrintJobRunner.run(
                    printer, file, settings, pages,
                    onConnecting = { _phase.value = Phase.Connecting },
                    onProgress = { current, total -> _phase.value = Phase.Sending(current, total) }
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                _phase.value = Phase.Setup
                throw e
            }
            when (outcome) {
                PrintJobRunner.Outcome.Success -> {
                    record(printer, pages.size, settings.copies, true)
                    ReviewPrompter.recordSuccess(getApplication())
                    _phase.value = Phase.Success(printer.name, pages.size, settings.copies)
                }
                PrintJobRunner.Outcome.Unreachable -> {
                    record(printer, pages.size, settings.copies, false)
                    _phase.value = Phase.Failure(Kind.UNREACHABLE, printer.name)
                }
                PrintJobRunner.Outcome.NotReady -> {
                    record(printer, pages.size, settings.copies, false)
                    _phase.value = Phase.Failure(Kind.NOT_READY, printer.name)
                }
                is PrintJobRunner.Outcome.Failed -> {
                    Log.e("PrintSheetViewModel", "Print failed", outcome.error)
                    record(printer, pages.size, settings.copies, false)
                    _phase.value = Phase.Failure(Kind.FAILED, printer.name)
                }
            }
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        _phase.value = Phase.Setup
    }

    fun backToSetup() {
        _phase.value = Phase.Setup
        refreshHealth()
    }

    private fun record(printer: PrinterInfo, pages: Int, copies: Int, success: Boolean) {
        PrintHistoryStore.add(
            getApplication(),
            PrintRecord(
                id = System.currentTimeMillis(), documentName = jobName, printerName = printer.name,
                pages = pages, copies = copies, timestamp = System.currentTimeMillis(),
                success = success, filePath = file.absolutePath
            )
        )
    }
}
