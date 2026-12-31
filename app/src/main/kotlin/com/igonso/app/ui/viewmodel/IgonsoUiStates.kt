package com.igonso.app.ui.viewmodel

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import com.igonso.app.data.DecodedReaderMedia
import com.igonso.app.ui.theme.IgonsoPalette
import com.igonso.eh.model.ControlPlaneProbeResult
import com.igonso.eh.model.EhAuthCookie
import com.igonso.eh.model.EhCategory
import com.igonso.eh.model.EhHathPolicy
import com.igonso.eh.model.EhNetworkConfig
import com.igonso.eh.model.EhSite
import com.igonso.eh.model.FavoriteFolder
import com.igonso.eh.model.FavoritesSortOrder
import com.igonso.eh.model.GalleryDetail
import com.igonso.eh.model.GallerySummary
import com.igonso.eh.model.GalleryTorrent
import com.igonso.eh.model.HathNodeStats
import com.igonso.eh.model.ImageLimits
import com.igonso.eh.model.PageTokenEntry
import com.igonso.eh.model.SearchTab
import com.igonso.eh.model.ToplistPeriod
import com.igonso.eh.network.EhBatchCoverAudit
import com.igonso.eh.network.EhDohProbeEntry
import com.igonso.eh.network.EhIpProbeEntry
import com.igonso.eh.network.EhNewVsPopularAudit
import com.igonso.eh.network.EhNlProtocolAudit
import com.igonso.eh.network.EhPtokenAudit
import com.igonso.eh.network.EhSimulatedReadingAudit
import com.igonso.eh.network.EhSpriteAudit
import com.igonso.eh.network.EhSpriteCdnAudit
import com.igonso.eh.network.EhTraceEvent
import com.igonso.eh.pipeline.EhBenchmarkReport
import com.igonso.eh.pipeline.EhPageLoadResult
import com.igonso.eh.pipeline.EhPipelineMetrics
import com.igonso.eh.tags.EhTagSuggestion

@Immutable
data class CbzExportProgress(
    val gid: Long,
    val title: String,
    val done: Int,
    val total: Int,
)

@Immutable
data class BrowseUiState(
    val tab: SearchTab = SearchTab.POPULAR,
    val toplistPeriod: ToplistPeriod = ToplistPeriod.YESTERDAY,
    val toplistPage: Int = 0,
    val toplistHasMore: Boolean = true,
    val keyword: String = "",
    val suggestions: List<EhTagSuggestion> = emptyList(),
    val selectedCategories: Set<EhCategory> = emptySet(),
    val minRating: Int = 0,
    val minPages: Int = 0,
    val maxPages: Int = 0,
    val showExpunged: Boolean = false,
    val onlyChineseOverride: Boolean? = null,
    val hideAiOverride: Boolean? = null,
    val jump: String? = null,
    val range: Int? = null,
    val activeResumeCursor: String? = null,
    val items: List<GallerySummary> = emptyList(),
    val nextCursor: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isEmptyResult: Boolean = false,
    val isImageLookupResult: Boolean = false,
    val error: String = "",
    val loadMoreError: String = "",
    val lastErrorTrace: EhTraceEvent? = null,
    val site: EhSite = EhSite.E_HENTAI,
)

@Immutable
data class WatchedUiState(
    val items: List<GallerySummary> = emptyList(),
    val nextCursor: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isEmptyResult: Boolean = false,
    val hasLoadedOnce: Boolean = false,
    val error: String = "",
    val loadMoreError: String = "",
)

@Immutable
data class MyTagsUiState(
    val apiUid: Long = 0L,
    val apiKey: String = "",
    val tags: List<com.igonso.eh.model.EhMyTagEntry> = emptyList(),
    val isLoading: Boolean = false,
    val isSubmitting: Boolean = false,
    val hasLoadedOnce: Boolean = false,
    val error: String = "",
)

@Immutable
data class FavoritesUiState(
    val folders: List<FavoriteFolder> = (0..9).map { FavoriteFolder(it, "收藏夹 ${it + 1}", 0) },
    val selectedSlot: Int? = null,
    val keyword: String = "",
    val sortOrder: FavoritesSortOrder = FavoritesSortOrder.BY_FAVORITED,
    val items: List<GallerySummary> = emptyList(),
    val nextCursor: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: String = "",
    val loadMoreError: String = "",
)

@Immutable
data class DetailUiState(
    val requestedGid: Long = 0L,
    val isLoading: Boolean = false,
    val detail: GalleryDetail? = null,
    val isOfflineSnapshot: Boolean = false,
    val allPageTokens: List<PageTokenEntry> = emptyList(),
    val loadedPreviewPages: Int = 0,
    val totalPreviewPages: Int = 1,
    val reachedPreviewEnd: Boolean = false,
    val firstSpriteSheetReady: Boolean = false,
    val isLoadingMorePreviews: Boolean = false,
    val previewLoadError: String = "",
    val fallbackCoverUrl: String = "",
    val spriteRetryCount: Int = 0,
    val savedProgressPage: Int = 1,
    val torrents: List<GalleryTorrent> = emptyList(),
    val isLoadingTorrents: Boolean = false,
    val torrentsError: String = "",
    val isUpdatingFavorite: Boolean = false,
    val favoriteNote: String = "",
    val isSubmittingRating: Boolean = false,
    val isSubmittingComment: Boolean = false,
    val actionBanner: String = "",
    val error: String = "",
) {
    val hasMorePreviews: Boolean
        get() {
            if (reachedPreviewEnd) return false
            val d = detail ?: return false
            if (loadedPreviewPages < totalPreviewPages) return true
            return d.pages > 0 && allPageTokens.size < d.pages
        }
}

enum class ReaderMode(val label: String) {
    PAGER_LTR("页漫"),
    PAGER_RTL("日漫"),
    DOUBLE_LTR("双页"),
    DOUBLE_RTL("双页日漫"),
    WEBTOON("条漫");

    val isDoublePage: Boolean get() = this == DOUBLE_LTR || this == DOUBLE_RTL
    val isRtl: Boolean get() = this == PAGER_RTL || this == DOUBLE_RTL

    companion object {
        fun fromName(name: String): ReaderMode = entries.firstOrNull { it.name == name } ?: WEBTOON
    }
}

@Immutable
data class ReaderPageState(
    val pageIndex: Int,
    val media: DecodedReaderMedia? = null,
    val placeholderSprite: Bitmap? = null,
    val result: EhPageLoadResult? = null,
    val isLoading: Boolean = false,
    val statusText: String = "",
    val error: String = "",
    val isOriginQuality: Boolean = false,
    val downloadBytesRead: Long = 0L,
    val downloadContentLength: Long = -1L,
    val downloadSpeedKbPerSec: Long = 0L,
) {
    val bitmap: Bitmap? get() = media?.bitmap?.takeIf { !it.isRecycled }
    val hasContent: Boolean get() = media != null && (bitmap != null || media.animatedDrawable != null)
    val downloadProgress: Float?
        get() = if (downloadContentLength > 0L && downloadBytesRead > 0L) {
            (downloadBytesRead.toFloat() / downloadContentLength.toFloat()).coerceIn(0f, 1f)
        } else null
}

@Immutable
data class ReaderUiState(
    val gid: Long = 0L,
    val token: String = "",
    val title: String = "",
    val coverUrl: String = "",
    val categoryName: String = EhCategory.MISC.name,
    val rating: Float = 0f,
    val language: String = "",
    val totalPages: Int = 1,
    val currentPage: Int = 1,
    val mode: ReaderMode = ReaderMode.WEBTOON,
    val pages: Map<Int, ReaderPageState> = emptyMap(),
    val showHud: Boolean = false,
    val favoriteSlot: Int? = null,
    val jumpToPageEvent: Pair<Int, Long>? = null,
    val isOfflineSession: Boolean = false,
    val allPageTokens: List<PageTokenEntry> = emptyList(),
    val resolvedAspectRatios: Map<Int, Float> = emptyMap(),
    val showDirectOptimizationHint: Boolean = false,
) {
    val currentPageState: ReaderPageState
        get() = pages[currentPage] ?: ReaderPageState(currentPage)
}

@Immutable
data class NetworkLabUiState(
    val config: EhNetworkConfig = EhNetworkConfig(),
    val customHostsText: String = "",
    val cookieInput: String = "",
    val authCookie: EhAuthCookie = EhAuthCookie(),
    val isLoggingIn: Boolean = false,
    val loginMessage: String = "",
    val loginError: Boolean = false,
    val accountHathPolicy: EhHathPolicy? = null,
    val isUpdatingHathPolicy: Boolean = false,
    val hathPolicyMessage: String = "",
    val accountResampleSize: com.igonso.eh.model.EhImageResampleSize? = null,
    val isUpdatingResampleSize: Boolean = false,
    val resampleSizeMessage: String = "",
    val palette: IgonsoPalette = IgonsoPalette.LINEAR,
    val isProbing: Boolean = false,
    val probeResult: ControlPlaneProbeResult? = null,
    val ehProbeResult: ControlPlaneProbeResult? = null,
    val exProbeResult: ControlPlaneProbeResult? = null,
    val isScanningMatrix: Boolean = false,
    val matrixResults: List<EhIpProbeEntry> = emptyList(),
    val isTestingCover: Boolean = false,
    val coverAudit: EhBatchCoverAudit? = null,
    val isTestingSprite: Boolean = false,
    val spriteAudit: EhSpriteAudit? = null,
    val isTestingPtoken: Boolean = false,
    val ptokenAudit: EhPtokenAudit? = null,
    val isTestingDoh: Boolean = false,
    val dohProbes: List<EhDohProbeEntry> = emptyList(),
    val isTestingNl: Boolean = false,
    val nlAudit: EhNlProtocolAudit? = null,
    val isTestingNewVsPopular: Boolean = false,
    val newVsPopularAudit: EhNewVsPopularAudit? = null,
    val isTestingSpriteCdn: Boolean = false,
    val spriteCdnAudit: EhSpriteCdnAudit? = null,
    val isTestingSimReading: Boolean = false,
    val simReadingAudit: EhSimulatedReadingAudit? = null,
    val isRunningAdvancedSuite: Boolean = false,
    val isRunningFullSuite: Boolean = false,
    val isFetchingLimits: Boolean = false,
    val imageLimits: ImageLimits? = null,
    val limitsError: String = "",
    val isBenchmarking: Boolean = false,
    val benchmarkReport: EhBenchmarkReport? = null,
    val benchmarkError: String = "",
    val hathNodes: List<HathNodeStats> = emptyList(),
    val pipelineMetrics: EhPipelineMetrics? = null,
    val statusBanner: String = "",
)
