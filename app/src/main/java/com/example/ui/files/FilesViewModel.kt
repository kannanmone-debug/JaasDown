package com.example.ui.files

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.JaasApplication
import com.example.data.repository.DownloadRepository
import com.example.files.DuplicateGroup
import com.example.files.FileCategorizer
import com.example.files.FileCategory
import com.example.files.FileDiscoveryManager
import com.example.files.FileOperationResult
import com.example.files.FileSortField
import com.example.files.ManagedFileItem
import com.example.files.SortOrder
import com.example.files.StorageSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class MoveCopyRequest(
  val items: List<ManagedFileItem>,
  val isMove: Boolean
)

data class FilesFilterParams(
  val category: FileCategory = FileCategory.ALL,
  val searchQuery: String = "",
  val sortField: FileSortField = FileSortField.DATE,
  val sortOrder: SortOrder = SortOrder.DESCENDING,
  val isGridView: Boolean = false,
  val pageLimit: Int = PAGE_SIZE
) {
  companion object {
    const val PAGE_SIZE = 60
  }
}

data class FilesDialogState(
  val isLoading: Boolean = true,
  val isScanningDuplicates: Boolean = false,
  val detailItem: ManagedFileItem? = null,
  val detailSha256: String? = null,
  val isComputingHash: Boolean = false,
  val pendingDeleteItems: List<ManagedFileItem> = emptyList(),
  val renameTarget: ManagedFileItem? = null,
  val bulkRenameTargets: List<ManagedFileItem> = emptyList(),
  val moveCopyRequest: MoveCopyRequest? = null,
  val showCreateFolderDialog: Boolean = false,
  val duplicateGroups: List<DuplicateGroup> = emptyList(),
  val showDuplicatesDialog: Boolean = false,
  val statusMessage: String? = null,
  val permissionGuidanceMessage: String? = null
)

data class FilesUiState(
  val isLoading: Boolean = true,
  val isScanningDuplicates: Boolean = false,
  val selectedCategory: FileCategory = FileCategory.ALL,
  val searchQuery: String = "",
  val sortField: FileSortField = FileSortField.DATE,
  val sortOrder: SortOrder = SortOrder.DESCENDING,
  val isGridView: Boolean = false,
  val totalDiscoveredCount: Int = 0,
  val totalFilteredCount: Int = 0,
  val visibleFiles: List<ManagedFileItem> = emptyList(),
  val allFilteredFiles: List<ManagedFileItem> = emptyList(),
  val hasMorePages: Boolean = false,
  val selectedIds: Set<String> = emptySet(),
  val storageSummary: StorageSummary? = null,
  val subfolders: List<File> = emptyList(),
  val safTreeUris: List<Uri> = emptyList(),
  val detailItem: ManagedFileItem? = null,
  val detailSha256: String? = null,
  val isComputingHash: Boolean = false,
  val pendingDeleteItems: List<ManagedFileItem> = emptyList(),
  val renameTarget: ManagedFileItem? = null,
  val bulkRenameTargets: List<ManagedFileItem> = emptyList(),
  val moveCopyRequest: MoveCopyRequest? = null,
  val showCreateFolderDialog: Boolean = false,
  val duplicateGroups: List<DuplicateGroup> = emptyList(),
  val showDuplicatesDialog: Boolean = false,
  val statusMessage: String? = null,
  val permissionGuidanceMessage: String? = null
) {
  val selectedItems: List<ManagedFileItem>
    get() = allFilteredFiles.filter { it.id in selectedIds }

  val isSelectionMode: Boolean
    get() = selectedIds.isNotEmpty()
}

class FilesViewModel(
  application: Application,
  private val fileManager: FileDiscoveryManager,
  private val downloadRepository: DownloadRepository
) : AndroidViewModel(application) {

  private val allFiles = MutableStateFlow<List<ManagedFileItem>>(emptyList())
  private val filterParams = MutableStateFlow(FilesFilterParams())
  private val selectedIds = MutableStateFlow<Set<String>>(emptySet())
  private val storageSummary = MutableStateFlow<StorageSummary?>(null)
  private val subfolders = MutableStateFlow<List<File>>(emptyList())
  private val safTreeUris = MutableStateFlow<List<Uri>>(emptyList())
  private val dialogState = MutableStateFlow(FilesDialogState())

  private val filteredFilesFlow = combine(allFiles, filterParams) { items, params ->
    val sortedFiltered = FileCategorizer.filterAndSort(
      items = items,
      category = params.category,
      searchQuery = params.searchQuery,
      sortField = params.sortField,
      sortOrder = params.sortOrder
    )
    Triple(items.size, params, sortedFiltered)
  }.flowOn(Dispatchers.Default)

  val uiState: StateFlow<FilesUiState> = combine(
    filteredFilesFlow,
    selectedIds,
    storageSummary,
    combine(subfolders, safTreeUris, dialogState) { dirs, safs, dlg -> Triple(dirs, safs, dlg) }
  ) { (totalCount, params, filtered), selIds, summary, (dirs, safs, dlg) ->
    val validIds = filtered.map { it.id }.toSet()
    val cleanedSelIds = selIds.intersect(validIds)
    val visible = filtered.take(params.pageLimit)

    FilesUiState(
      isLoading = dlg.isLoading,
      isScanningDuplicates = dlg.isScanningDuplicates,
      selectedCategory = params.category,
      searchQuery = params.searchQuery,
      sortField = params.sortField,
      sortOrder = params.sortOrder,
      isGridView = params.isGridView,
      totalDiscoveredCount = totalCount,
      totalFilteredCount = filtered.size,
      visibleFiles = visible,
      allFilteredFiles = filtered,
      hasMorePages = filtered.size > visible.size,
      selectedIds = cleanedSelIds,
      storageSummary = summary,
      subfolders = dirs,
      safTreeUris = safs,
      detailItem = dlg.detailItem,
      detailSha256 = dlg.detailSha256,
      isComputingHash = dlg.isComputingHash,
      pendingDeleteItems = dlg.pendingDeleteItems,
      renameTarget = dlg.renameTarget,
      bulkRenameTargets = dlg.bulkRenameTargets,
      moveCopyRequest = dlg.moveCopyRequest,
      showCreateFolderDialog = dlg.showCreateFolderDialog,
      duplicateGroups = dlg.duplicateGroups,
      showDuplicatesDialog = dlg.showDuplicatesDialog,
      statusMessage = dlg.statusMessage,
      permissionGuidanceMessage = dlg.permissionGuidanceMessage
    )
  }.stateIn(viewModelScope, SharingStarted.Eagerly, FilesUiState())

  init {
    refreshFiles()
    viewModelScope.launch {
      downloadRepository.completedDownloads
        .map { it.size }
        .distinctUntilChanged()
        .collect {
          refreshFiles()
        }
    }
  }

  fun refreshFiles() {
    viewModelScope.launch {
      dialogState.update { it.copy(isLoading = true) }
      try {
        val discovered = fileManager.discoverAllFiles()
        val summary = fileManager.computeStorageSummary(discovered)
        val dirs = fileManager.listSubfolders()
        val safs = fileManager.getPersistedSafTreeUris()

        allFiles.value = discovered
        storageSummary.value = summary
        subfolders.value = dirs
        safTreeUris.value = safs
      } finally {
        dialogState.update { it.copy(isLoading = false) }
      }
    }
  }

  fun selectCategory(category: FileCategory) {
    filterParams.update {
      it.copy(category = category, pageLimit = FilesFilterParams.PAGE_SIZE)
    }
  }

  fun updateSearchQuery(query: String) {
    filterParams.update {
      it.copy(searchQuery = query, pageLimit = FilesFilterParams.PAGE_SIZE)
    }
  }

  fun setSort(field: FileSortField, order: SortOrder = filterParams.value.sortOrder) {
    filterParams.update { it.copy(sortField = field, sortOrder = order) }
  }

  fun toggleSortOrder() {
    filterParams.update {
      val next = if (it.sortOrder == SortOrder.ASCENDING) SortOrder.DESCENDING else SortOrder.ASCENDING
      it.copy(sortOrder = next)
    }
  }

  fun toggleGridView() {
    filterParams.update { it.copy(isGridView = !it.isGridView) }
  }

  fun loadMore() {
    filterParams.update { it.copy(pageLimit = it.pageLimit + FilesFilterParams.PAGE_SIZE) }
  }

  fun toggleSelection(id: String) {
    selectedIds.update { current ->
      if (id in current) current - id else current + id
    }
  }

  fun selectAll() {
    val ids = uiState.value.allFilteredFiles.map { it.id }.toSet()
    selectedIds.value = ids
  }

  fun deselectAll() {
    selectedIds.value = emptySet()
  }

  fun buildOpenIntent(item: ManagedFileItem): Intent? = fileManager.buildOpenIntent(item)

  fun buildShareIntent(items: List<ManagedFileItem>): Intent? = fileManager.buildShareIntent(items)

  fun openFileDetails(item: ManagedFileItem) {
    dialogState.update {
      it.copy(detailItem = item, detailSha256 = null, isComputingHash = true)
    }
    viewModelScope.launch {
      val hash = fileManager.computeFileSha256(item)
      dialogState.update {
        if (it.detailItem?.id == item.id) {
          it.copy(detailSha256 = hash ?: "Unavailable", isComputingHash = false)
        } else it
      }
    }
  }

  fun dismissFileDetails() {
    dialogState.update { it.copy(detailItem = null, detailSha256 = null, isComputingHash = false) }
  }

  fun requestRename(item: ManagedFileItem) {
    dialogState.update { it.copy(renameTarget = item) }
  }

  fun dismissRename() {
    dialogState.update { it.copy(renameTarget = null) }
  }

  fun confirmRename(newName: String) {
    val target = dialogState.value.renameTarget ?: return
    dialogState.update { it.copy(renameTarget = null) }
    viewModelScope.launch {
      val result = fileManager.renameFile(target, newName)
      handleOperationResult(result)
    }
  }

  fun requestBulkRename() {
    val selected = uiState.value.selectedItems
    if (selected.isEmpty()) return
    dialogState.update { it.copy(bulkRenameTargets = selected) }
  }

  fun dismissBulkRename() {
    dialogState.update { it.copy(bulkRenameTargets = emptyList()) }
  }

  fun confirmBulkRename(prefix: String) {
    val targets = dialogState.value.bulkRenameTargets
    dialogState.update { it.copy(bulkRenameTargets = emptyList()) }
    if (targets.isEmpty()) return
    viewModelScope.launch {
      val result = fileManager.bulkRename(targets, prefix)
      selectedIds.value = emptySet()
      handleOperationResult(result)
    }
  }

  fun requestDelete(items: List<ManagedFileItem>) {
    if (items.isEmpty()) return
    dialogState.update { it.copy(pendingDeleteItems = items) }
  }

  fun dismissDeleteConfirmation() {
    dialogState.update { it.copy(pendingDeleteItems = emptyList()) }
  }

  fun confirmDelete() {
    val items = dialogState.value.pendingDeleteItems
    dialogState.update { it.copy(pendingDeleteItems = emptyList()) }
    if (items.isEmpty()) return
    viewModelScope.launch {
      val result = fileManager.deleteFiles(items)
      selectedIds.value = selectedIds.value - items.map { it.id }.toSet()
      if (dialogState.value.showDuplicatesDialog) {
        val remainingIds = items.map { it.id }.toSet()
        dialogState.update { dlg ->
          val updatedGroups = dlg.duplicateGroups
            .map { g -> g.copy(files = g.files.filterNot { f -> f.id in remainingIds }) }
            .filter { g -> g.files.size > 1 }
          dlg.copy(duplicateGroups = updatedGroups)
        }
      }
      handleOperationResult(result)
    }
  }

  fun requestMoveOrCopy(items: List<ManagedFileItem>, isMove: Boolean) {
    if (items.isEmpty()) return
    dialogState.update { it.copy(moveCopyRequest = MoveCopyRequest(items, isMove)) }
  }

  fun dismissMoveOrCopy() {
    dialogState.update { it.copy(moveCopyRequest = null) }
  }

  fun confirmMoveOrCopy(targetLocalDir: File? = null, targetSafUri: Uri? = null) {
    val request = dialogState.value.moveCopyRequest ?: return
    dialogState.update { it.copy(moveCopyRequest = null) }
    viewModelScope.launch {
      var successCount = 0
      var lastPermissionMessage: String? = null
      var lastErrorMessage: String? = null

      for (item in request.items) {
        val res = if (request.isMove) {
          fileManager.moveFile(item, targetLocalDir, targetSafUri)
        } else {
          fileManager.copyFile(item, targetLocalDir, targetSafUri)
        }
        when (res) {
          is FileOperationResult.Success -> successCount++
          is FileOperationResult.PermissionRequired -> lastPermissionMessage = res.message
          is FileOperationResult.Error -> lastErrorMessage = res.message
        }
      }

      selectedIds.value = emptySet()
      val actionWord = if (request.isMove) "Moved" else "Copied"
      val combined = when {
        successCount == request.items.size -> FileOperationResult.Success("$actionWord $successCount file(s)")
        lastPermissionMessage != null && successCount == 0 -> FileOperationResult.PermissionRequired(lastPermissionMessage)
        successCount > 0 -> FileOperationResult.Success("$actionWord $successCount of ${request.items.size} file(s)")
        else -> FileOperationResult.Error(lastErrorMessage ?: "Operation failed")
      }
      handleOperationResult(combined)
    }
  }

  fun setShowCreateFolderDialog(show: Boolean) {
    dialogState.update { it.copy(showCreateFolderDialog = show) }
  }

  fun createFolder(name: String, parentSafUri: Uri? = null) {
    dialogState.update { it.copy(showCreateFolderDialog = false) }
    viewModelScope.launch {
      val result = fileManager.createFolder(name, fileManager.getJaasDownloadsDir(), parentSafUri)
      handleOperationResult(result)
    }
  }

  fun onSafFolderGranted(uri: Uri?) {
    if (uri == null) {
      dialogState.update {
        it.copy(permissionGuidanceMessage = "Folder selection cancelled. You can still manage all files in JAAS Downloads, or grant SAF access anytime to browse external folders.")
      }
      return
    }
    try {
      val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
      getApplication<Application>().contentResolver.takePersistableUriPermission(uri, takeFlags)
    } catch (_: SecurityException) {
      try {
        getApplication<Application>().contentResolver.takePersistableUriPermission(
          uri,
          Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
      } catch (_: Throwable) {
      }
    } catch (_: Throwable) {
    }
    dialogState.update { it.copy(statusMessage = "Folder access granted") }
    refreshFiles()
  }

  fun removeSafFolder(uri: Uri) {
    try {
      val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
      getApplication<Application>().contentResolver.releasePersistableUriPermission(uri, flags)
    } catch (_: Throwable) {
    }
    dialogState.update { it.copy(statusMessage = "Folder access removed") }
    refreshFiles()
  }

  fun scanForDuplicates() {
    if (dialogState.value.isScanningDuplicates) return
    dialogState.update { it.copy(isScanningDuplicates = true) }
    viewModelScope.launch {
      val groups = fileManager.findDuplicates(allFiles.value)
      dialogState.update {
        it.copy(
          isScanningDuplicates = false,
          duplicateGroups = groups,
          showDuplicatesDialog = true
        )
      }
    }
  }

  fun dismissDuplicatesDialog() {
    dialogState.update { it.copy(showDuplicatesDialog = false) }
  }

  fun showStatusMessage(message: String) {
    dialogState.update { it.copy(statusMessage = message) }
  }

  fun clearStatusMessage() {
    dialogState.update { it.copy(statusMessage = null) }
  }

  fun dismissPermissionGuidance() {
    dialogState.update { it.copy(permissionGuidanceMessage = null) }
  }

  private fun handleOperationResult(result: FileOperationResult) {
    when (result) {
      is FileOperationResult.Success -> {
        dialogState.update { it.copy(statusMessage = result.message) }
        refreshFiles()
      }
      is FileOperationResult.Error -> {
        dialogState.update { it.copy(statusMessage = result.message) }
      }
      is FileOperationResult.PermissionRequired -> {
        dialogState.update { it.copy(permissionGuidanceMessage = result.message) }
      }
    }
  }

  class Factory(private val app: JaasApplication) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return FilesViewModel(
        application = app,
        fileManager = app.fileDiscoveryManager,
        downloadRepository = app.repository
      ) as T
    }
  }
}
