package com.glassprint.scanner.app.presentation.pdfedit

import android.app.Application
import android.graphics.Bitmap
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.util.ErrorMapper
import com.glassprint.scanner.app.util.ui.FeedbackKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** One-shot message for the UI. */
data class EditMessage(
    val text: String,
    val kind: FeedbackKind,
    val actionLabel: String? = null,
    val action: (() -> Unit)? = null
)

class PdfEditViewModel(app: Application) : AndroidViewModel(app) {

    private var session: PdfEditSession? = null
    val store = AnnotationStore()

    var renderer: PageRenderer? = null
        private set

    private val _revision = MutableLiveData(0)
    /** Increments whenever the current PDF version (and so the page list) changes. */
    val revision: LiveData<Int> = _revision

    private val _busy = MutableLiveData(false)
    val busy: LiveData<Boolean> = _busy

    private val _message = MutableLiveData<EditMessage?>()
    val message: LiveData<EditMessage?> = _message

    private val _reader = MutableLiveData<List<String>?>()
    /** Extracted text per page for the Reader tab (null = not loaded yet). */
    val reader: LiveData<List<String>?> = _reader

    /** Page last tapped in the Pages tab; used as the "insert after" position. */
    var focusedPage: Int? = null

    var signature: Bitmap? = null

    // UI state that must survive rotation
    var tabId: Int = 0
    var tool: EditTool = EditTool.SELECT
    var readerSizeSp: Float = 16f
    val toolColors = hashMapOf(
        EditTool.DRAW to android.graphics.Color.parseColor("#1E88E5"),
        EditTool.HIGHLIGHT to android.graphics.Color.parseColor("#FFD600"),
        EditTool.UNDERLINE to android.graphics.Color.parseColor("#E53935"),
        EditTool.STRIKEOUT to android.graphics.Color.parseColor("#E53935"),
        EditTool.TEXT to android.graphics.Color.BLACK
    )
    var ready = false
        private set

    val original: File get() = session!!.original
    val current: File get() = session!!.current
    val isDirty: Boolean get() = (session?.isDirty ?: false) || store.hasAny()
    val canUndoDoc get() = session?.canUndo ?: false
    val canRedoDoc get() = session?.canRedo ?: false
    val pageCount get() = renderer?.pageCount ?: 0

    fun init(file: File) {
        if (session != null) return
        busy(true)
        viewModelScope.launch {
            try {
                val s = withContext(Dispatchers.IO) { PdfEditSession(getApplication(), file) }
                session = s
                // Make sure pdfbox can open it (encrypted files can't be edited).
                withContext(Dispatchers.IO) { PdfEditOps.pageCount(getApplication(), s.current) }
                openRenderer()
                ready = true
                _revision.value = (_revision.value ?: 0) + 1
            } catch (e: Exception) {
                Log.e("PdfEditViewModel", "Open failed", e)
                post(if (e is PdfEditOps.ProtectedPdfException) getApplication<Application>().getString(R.string.err_pdf_protected)
                     else ErrorMapper.message(getApplication(), e), FeedbackKind.ERROR)
                _revision.value = -1 // tells the activity to close
            } finally {
                busy(false)
            }
        }
    }

    private fun openRenderer() {
        renderer?.close()
        val s = session!!
        renderer = PageRenderer(s.current, s.versionIndex * 1000 + (System.nanoTime() % 997).toInt())
    }

    private fun bump() {
        openRenderer()
        _reader.value = null
        _revision.value = (_revision.value ?: 0) + 1
    }

    fun busy(value: Boolean) { _busy.postValue(value) }

    fun post(text: String, kind: FeedbackKind, actionLabel: String? = null, action: (() -> Unit)? = null) {
        _message.postValue(EditMessage(text, kind, actionLabel, action))
    }

    fun consumeMessage() { _message.value = null }

    fun string(@StringRes res: Int, vararg args: Any): String = getApplication<Application>().getString(res, *args)

    // ---- operations -------------------------------------------------------------------------

    /**
     * Flattens pending annotations into the PDF (so page indexes stay valid), then runs [op].
     * [op] receives the current file and a new output file and returns whether it wrote one.
     */
    fun perform(onDone: (() -> Unit)? = null, op: (input: File, output: File) -> Unit) {
        val s = session ?: return
        busy(true)
        viewModelScope.launch {
            try {
                commitOnWorker(s)
                val out = s.nextFile()
                withContext(Dispatchers.IO) { op(s.current, out) }
                s.push(out)
                bump()
                onDone?.invoke()
            } catch (e: Exception) {
                Log.e("PdfEditViewModel", "Operation failed", e)
                post(string(R.string.err_edit_failed), FeedbackKind.ERROR)
                // The annotation flatten may already have created a version; refresh either way.
                bump()
            } finally {
                busy(false)
            }
        }
    }

    /** Burn pending annotations into a new version. Safe to call when there are none. */
    fun commitAnnotations(after: (() -> Unit)? = null) {
        val s = session ?: return
        if (!store.hasAny()) { after?.invoke(); return }
        busy(true)
        viewModelScope.launch {
            try {
                commitOnWorker(s)
                bump()
                after?.invoke()
            } catch (e: Exception) {
                Log.e("PdfEditViewModel", "Annotation flatten failed", e)
                post(string(R.string.err_edit_failed), FeedbackKind.ERROR)
            } finally {
                busy(false)
            }
        }
    }

    /** Runs on a worker thread: flattens and registers the new version. The caller clears [store] on the main thread. */
    private fun commitAnnotationsInternal(s: PdfEditSession): Boolean {
        if (!store.hasAny()) return false
        val out = s.nextFile()
        PdfEditOps.applyAnnotations(getApplication(), s.current, out, store.all())
        s.push(out)
        return true
    }

    private suspend fun commitOnWorker(s: PdfEditSession) {
        if (withContext(Dispatchers.IO) { commitAnnotationsInternal(s) }) store.clear()
    }

    /** Writes new files derived from the current version (e.g. split / extract) without changing the session. */
    fun export(block: (current: File) -> List<File>, onDone: (List<File>) -> Unit) {
        val s = session ?: return
        busy(true)
        viewModelScope.launch {
            try {
                commitOnWorker(s)
                bump()
                val files = withContext(Dispatchers.IO) { block(s.current) }
                onDone(files)
            } catch (e: Exception) {
                Log.e("PdfEditViewModel", "Export failed", e)
                post(string(R.string.err_edit_failed), FeedbackKind.ERROR)
            } finally {
                busy(false)
            }
        }
    }

    fun undoDoc() { if (session?.undo() == true) bump() }
    fun redoDoc() { if (session?.redo() == true) bump() }

    // ---- text for the Reader tab ------------------------------------------------------------

    fun loadReaderText() {
        if (_reader.value != null) return
        val s = session ?: return
        viewModelScope.launch {
            // Pending annotations are not part of the text, so read the current committed version.
            val text = withContext(Dispatchers.IO) { runCatching { PdfEditOps.extractText(getApplication(), s.current) }.getOrDefault(emptyList()) }
            _reader.value = text
        }
    }

    // ---- saving -----------------------------------------------------------------------------

    /** Commits annotations then copies the result over [target]. */
    fun saveTo(target: File, onDone: (Boolean) -> Unit) {
        val s = session ?: return
        busy(true)
        viewModelScope.launch {
            try {
                commitOnWorker(s)
                withContext(Dispatchers.IO) {
                    // Write to a temp file first so a failure never corrupts the destination.
                    val tmp = File(target.parentFile, ".${target.name}.tmp")
                    s.current.copyTo(tmp, overwrite = true)
                    if (!tmp.renameTo(target)) { tmp.copyTo(target, overwrite = true); tmp.delete() }
                }
                bump()
                onDone(true)
            } catch (e: Exception) {
                Log.e("PdfEditViewModel", "Save failed", e)
                post(ErrorMapper.message(getApplication(), e), FeedbackKind.ERROR)
                onDone(false)
            } finally {
                busy(false)
            }
        }
    }

    override fun onCleared() {
        renderer?.close()
        session?.cleanup()
        super.onCleared()
    }
}
