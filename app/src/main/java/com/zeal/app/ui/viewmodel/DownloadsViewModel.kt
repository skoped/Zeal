package com.zeal.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zeal.app.data.repository.DownloadManager
import com.zeal.app.domain.DownloadItem
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    private val downloadManager: DownloadManager,
) : ViewModel() {
    val items: StateFlow<List<DownloadItem>> = downloadManager.items

    val freeBytes: StateFlow<Long> = downloadManager.items
        .map { downloadManager.freeBytes() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), downloadManager.freeBytes())

    fun pause(id: String) = downloadManager.pause(id)
    fun resume(id: String) = downloadManager.resume(id)
    fun retry(id: String) = downloadManager.retry(id)
    fun remove(id: String) = downloadManager.remove(id)
}
