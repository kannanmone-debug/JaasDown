package com.example.ui.social

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.JaasApplication
import com.example.data.repository.DownloadRepository
import com.example.engine.FileMerger
import com.example.service.DownloadCoordinator
import com.example.social.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class SocialTabMode {
  SINGLE,
  BATCH
}

enum class BatchFilter {
  ALL,
  READY,
  RESTRICTED,
  ERROR
}

data class BatchEnqueueSummary(
  val enqueuedCount: Int,
  val skippedCount: Int,
  val duplicateCount: Int,
  val message: String
)

data class SocialMediaUiState(
  val activeTab: SocialTabMode = SocialTabMode.SINGLE,
  // Single mode
  val urlInput: String = "",
  val isResolving: Boolean = false,
  val singleResult: SocialResolutionResult? = null,
  val selectedFormatIndex: Int = 0,
  val customFileName: String = "",
  val customSubfolder: String = "",
  val isDuplicate: Boolean = false,
  val statusMessage: String? = null,
  // Batch mode
  val batchInput: String = "",
  val isProcessingBatch: Boolean = false,
  val batchItems: List<BatchSocialItem> = emptyList(),
  val batchFilter: BatchFilter = BatchFilter.ALL,
  val batchSummary: BatchEnqueueSummary? = null
)

class SocialMediaViewModel(
  application: Application,
  private val downloadRepository: DownloadRepository,
  private val coordinator: DownloadCoordinator,
  private val destinationDirProvider: () -> File,
  private val resolver: SocialMediaResolver = SocialMediaResolver()
) : AndroidViewModel(application) {

  private val _uiState = MutableStateFlow(SocialMediaUiState())
  val uiState: StateFlow<SocialMediaUiState> = _uiState.asStateFlow()

  fun setTabMode(mode: SocialTabMode) {
    _uiState.update { it.copy(activeTab = mode, statusMessage = null) }
  }

  fun updateUrlInput(input: String) {
    _uiState.update { it.copy(urlInput = input, statusMessage = null) }
  }

  fun pasteFromClipboard(context: Context) {
    try {
      val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
      val clip = clipboard?.primaryClip
      if (clip != null && clip.itemCount > 0) {
        val text = clip.getItemAt(0)?.text?.toString()?.trim()
        if (!text.isNullOrBlank()) {
          if (_uiState.value.activeTab == SocialTabMode.SINGLE) {
            updateUrlInput(text)
            resolveSingleUrl(text)
          } else {
            updateBatchInput(text)
          }
        }
      }
    } catch (_: Exception) {
      // Safe fallback
    }
  }

  fun resolveSingleUrl(overrideUrl: String? = null) {
    val targetUrl = (overrideUrl ?: _uiState.value.urlInput).trim()
    if (targetUrl.isBlank()) return

    _uiState.update {
      it.copy(
        isResolving = true,
        singleResult = null,
        statusMessage = null,
        isDuplicate = false,
        selectedFormatIndex = 0
      )
    }

    viewModelScope.launch {
      val result = resolver.resolve(targetUrl)
      var suggestedName = ""
      var isDup = false

      if (result is SocialResolutionResult.Success) {
        val meta = result.metadata
        val format = meta.formats.firstOrNull()
        val ext = format?.fileExtension ?: "mp4"
        val rawTitle = meta.title.ifBlank { "download_${System.currentTimeMillis()}" }
        suggestedName = "${FileMerger.sanitizeFileName(rawTitle)}.$ext"

        val active = downloadRepository.getActiveDownloadByUrl(format?.downloadUrl ?: targetUrl)
        isDup = active != null
      }

      _uiState.update {
        it.copy(
          isResolving = false,
          singleResult = result,
          customFileName = suggestedName,
          isDuplicate = isDup
        )
      }
    }
  }

  fun selectFormat(index: Int) {
    _uiState.update { state ->
      val res = state.singleResult
      if (res is SocialResolutionResult.Success && index in res.metadata.formats.indices) {
        val format = res.metadata.formats[index]
        val baseName = state.customFileName.substringBeforeLast('.')
        val newName = "$baseName.${format.fileExtension}"
        state.copy(selectedFormatIndex = index, customFileName = newName)
      } else {
        state.copy(selectedFormatIndex = index)
      }
    }
  }

  fun updateCustomFileName(name: String) {
    _uiState.update { it.copy(customFileName = name) }
  }

  fun updateCustomSubfolder(subfolder: String) {
    _uiState.update { it.copy(customSubfolder = subfolder) }
  }

  fun enqueueCurrentDownload(onComplete: (Boolean) -> Unit = {}) {
    val state = _uiState.value
    val result = state.singleResult as? SocialResolutionResult.Success ?: return
    val format = result.metadata.formats.getOrNull(state.selectedFormatIndex) ?: return

    val sanitized = FileMerger.sanitizeFileName(
      state.customFileName.ifBlank { "${result.metadata.title}.${format.fileExtension}" }
    )

    viewModelScope.launch {
      val existing = downloadRepository.getActiveDownloadByUrl(format.downloadUrl)
      if (existing != null) {
        _uiState.update { it.copy(isDuplicate = true, statusMessage = "Already downloading: ${existing.fileName}") }
        onComplete(false)
        return@launch
      }

      coordinator.enqueueDownload(
        url = format.downloadUrl,
        fileName = sanitized,
        mimeType = format.mimeType,
        transientHeaders = null
      )

      _uiState.update {
        it.copy(
          statusMessage = "Queued for download: $sanitized",
          isDuplicate = false
        )
      }
      onComplete(true)
    }
  }

  fun clearCurrent() {
    _uiState.update {
      it.copy(
        urlInput = "",
        isResolving = false,
        singleResult = null,
        selectedFormatIndex = 0,
        customFileName = "",
        statusMessage = null,
        isDuplicate = false
      )
    }
  }

  // --- Batch Operations ---

  fun updateBatchInput(text: String) {
    _uiState.update { it.copy(batchInput = text, batchSummary = null) }
  }

  fun setBatchFilter(filter: BatchFilter) {
    _uiState.update { it.copy(batchFilter = filter) }
  }

  fun parseAndResolveBatch() {
    val rawText = _uiState.value.batchInput
    val lines = rawText.lineSequence()
      .map { it.trim() }
      .filter { it.isNotBlank() }
      .distinct()
      .toList()

    if (lines.isEmpty()) {
      _uiState.update { it.copy(statusMessage = "No URLs entered for batch processing") }
      return
    }

    val initialItems = lines.map { url ->
      BatchSocialItem(
        url = url,
        status = BatchItemStatus.PENDING,
        selected = true
      )
    }

    _uiState.update {
      it.copy(
        isProcessingBatch = true,
        batchItems = initialItems,
        batchSummary = null,
        statusMessage = null
      )
    }

    viewModelScope.launch(Dispatchers.IO) {
      val resolvedItems = lines.map { url ->
        async {
          val res = resolver.resolve(url)
          val status = when (res) {
            is SocialResolutionResult.Success -> BatchItemStatus.READY
            is SocialResolutionResult.Restricted -> BatchItemStatus.RESTRICTED
            is SocialResolutionResult.Error -> BatchItemStatus.ERROR
          }
          val active = if (res is SocialResolutionResult.Success) {
            val format = res.metadata.formats.firstOrNull()
            downloadRepository.getActiveDownloadByUrl(format?.downloadUrl ?: url) != null
          } else false

          BatchSocialItem(
            url = url,
            status = status,
            result = res,
            selected = status == BatchItemStatus.READY && !active,
            isDuplicate = active
          )
        }
      }.awaitAll()

      _uiState.update {
        it.copy(
          isProcessingBatch = false,
          batchItems = resolvedItems
        )
      }
    }
  }

  fun toggleItemSelection(id: String) {
    _uiState.update { state ->
      val updated = state.batchItems.map { item ->
        if (item.id == id) item.copy(selected = !item.selected) else item
      }
      state.copy(batchItems = updated)
    }
  }

  fun selectAll(filter: BatchFilter? = null) {
    _uiState.update { state ->
      val updated = state.batchItems.map { item ->
        val shouldSelect = when (filter) {
          BatchFilter.READY -> item.status == BatchItemStatus.READY
          BatchFilter.RESTRICTED -> item.status == BatchItemStatus.RESTRICTED
          BatchFilter.ERROR -> item.status == BatchItemStatus.ERROR
          BatchFilter.ALL, null -> true
        }
        item.copy(selected = shouldSelect)
      }
      state.copy(batchItems = updated)
    }
  }

  fun deselectAll() {
    _uiState.update { state ->
      val updated = state.batchItems.map { it.copy(selected = false) }
      state.copy(batchItems = updated)
    }
  }

  fun updateItemFormat(id: String, formatIndex: Int) {
    _uiState.update { state ->
      val updated = state.batchItems.map { item ->
        if (item.id == id) item.copy(selectedFormatIndex = formatIndex) else item
      }
      state.copy(batchItems = updated)
    }
  }

  fun enqueueSelectedBatch() {
    val items = _uiState.value.batchItems.filter { it.selected && it.status == BatchItemStatus.READY }
    if (items.isEmpty()) {
      _uiState.update { it.copy(statusMessage = "No ready items selected for download") }
      return
    }

    viewModelScope.launch {
      var enqueued = 0
      var duplicates = 0

      for (item in items) {
        val success = item.result as? SocialResolutionResult.Success ?: continue
        val format = success.metadata.formats.getOrNull(item.selectedFormatIndex) ?: continue

        val existing = downloadRepository.getActiveDownloadByUrl(format.downloadUrl)
        if (existing != null) {
          duplicates++
          continue
        }

        val sanitized = FileMerger.sanitizeFileName("${success.metadata.title}.${format.fileExtension}")
        coordinator.enqueueDownload(
          url = format.downloadUrl,
          fileName = sanitized,
          mimeType = format.mimeType,
          transientHeaders = null
        )
        enqueued++
      }

      val summary = BatchEnqueueSummary(
        enqueuedCount = enqueued,
        skippedCount = items.size - enqueued,
        duplicateCount = duplicates,
        message = "Successfully queued $enqueued items (${duplicates} duplicates skipped)."
      )

      _uiState.update {
        it.copy(batchSummary = summary, statusMessage = summary.message)
      }
    }
  }

  fun clearBatch() {
    _uiState.update {
      it.copy(
        batchInput = "",
        batchItems = emptyList(),
        isProcessingBatch = false,
        batchSummary = null,
        statusMessage = null
      )
    }
  }

  fun dismissStatusMessage() {
    _uiState.update { it.copy(statusMessage = null) }
  }

  class Factory(private val app: JaasApplication) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      if (modelClass.isAssignableFrom(SocialMediaViewModel::class.java)) {
        return SocialMediaViewModel(
          application = app,
          downloadRepository = app.repository,
          coordinator = app.coordinator,
          destinationDirProvider = { app.downloadDirectoryFile }
        ) as T
      }
      throw IllegalArgumentException("Unknown ViewModel class ${modelClass.name}")
    }
  }
}
