package jai.novel.explainer.ui.crawler

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import jai.novel.explainer.AppContainer
import jai.novel.explainer.data.crawler.CrawlerCache
import jai.novel.explainer.data.crawler.CrawlerHttpClient
import jai.novel.explainer.data.crawler.DownloadPhase
import jai.novel.explainer.data.crawler.NovelSearchItem
import jai.novel.explainer.data.crawler.NovelSource
import jai.novel.explainer.ui.theme.LocalReaderPalette
import jai.novel.explainer.ui.theme.pressScale
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private enum class DiscoverTab(val id: String, val label: String) {
    SOURCES("sources", "Sources"),
    GLOBAL("global", "Global"),
    HOT("hot", "Hot"),
    LATEST("latest", "Latest Release"),
    COMPLETED("completed", "Completed")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    container: AppContainer,
    onOpenNovelDetail: (sourceId: String, novelUrl: String) -> Unit,
    onOpenBook: (bookId: String) -> Unit
) {
    val palette = LocalReaderPalette.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val sources by (container.novelSourceRegistry.browseSourcesFlow
        ?.collectAsState(initial = container.novelSourceRegistry.browseSources)
        ?: remember { mutableStateOf(container.novelSourceRegistry.browseSources) })

    var selectedTabId by rememberSaveable { mutableStateOf(DiscoverTab.GLOBAL.id) }
    var activeSourceId by rememberSaveable { mutableStateOf<String?>(null) }
    var searchVisible by rememberSaveable { mutableStateOf(false) }
    var searchInput by rememberSaveable { mutableStateOf("") }
    var activeQuery by rememberSaveable { mutableStateOf("") }

    var currentPage by remember { mutableIntStateOf(1) }
    var latestItems by remember { mutableStateOf<List<NovelSearchItem>>(emptyList()) }
    var hotItems by remember { mutableStateOf<List<NovelSearchItem>>(emptyList()) }
    var listItems by remember { mutableStateOf<List<NovelSearchItem>>(emptyList()) }

    var isLoading by remember { mutableStateOf(false) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var showUrlDialog by remember { mutableStateOf(false) }
    var isAddingSource by remember { mutableStateOf(false) }
    var addSourceError by remember { mutableStateOf<String?>(null) }

    val downloadState by container.novelDownloadManager.state.collectAsState()
    val selectedTab = remember(selectedTabId) {
        DiscoverTab.entries.firstOrNull { it.id == selectedTabId } ?: DiscoverTab.GLOBAL
    }
    val selectedTabIndex = DiscoverTab.entries.indexOf(selectedTab).coerceAtLeast(0)
    val openedSource = remember(activeSourceId, sources) {
        activeSourceId?.let { id -> sources.firstOrNull { it.id == id } }
    }

    val isSearching = activeQuery.isNotBlank()
    val isSourcesList = selectedTab == DiscoverTab.SOURCES && openedSource == null && !isSearching
    val isGlobalHome = selectedTab == DiscoverTab.GLOBAL && openedSource == null && !isSearching

    fun loadGlobalHome(forceRefresh: Boolean = false) {
        scope.launch {
            if (!forceRefresh) {
                val cachedLatest = CrawlerCache.getGlobalFeed("global:latest:1")?.items
                val cachedHot = CrawlerCache.getGlobalFeed("global:popular:1")?.items
                if (cachedLatest != null && cachedHot != null) {
                    latestItems = cachedLatest
                    hotItems = cachedHot
                    isLoading = false
                    errorText = null
                    return@launch
                }
            }
            isLoading = true
            errorText = null
            runCatching {
                coroutineScope {
                    val latestDeferred = async { container.novelSourceRegistry.globalLatest(1, forceRefresh) }
                    val hotDeferred = async { container.novelSourceRegistry.globalPopular(1, forceRefresh) }
                    latestDeferred.await() to hotDeferred.await()
                }
            }.onSuccess { (latestRes, hotRes) ->
                latestItems = latestRes.items
                hotItems = hotRes.items
                if (latestItems.isEmpty() && hotItems.isEmpty()) {
                    errorText = "Sources are currently unreachable. Try again or paste a novel URL."
                }
            }.onFailure { err ->
                errorText = err.message ?: "Failed to load discovery feeds."
            }
            isLoading = false
        }
    }

    fun loadList(reset: Boolean, page: Int = 1, forceRefresh: Boolean = false) {
        scope.launch {
            val cacheKey = when {
                openedSource != null && isSearching -> "src:${openedSource.id}:search:${activeQuery.trim().lowercase()}:$page"
                openedSource != null -> "src:${openedSource.id}:popular:$page"
                isSearching -> "global:search:${activeQuery.trim().lowercase()}:$page"
                selectedTab == DiscoverTab.HOT -> "global:popular:$page"
                selectedTab == DiscoverTab.LATEST -> "global:latest:$page"
                selectedTab == DiscoverTab.COMPLETED -> "global:completed:$page"
                else -> "global:popular:$page"
            }

            if (reset && !forceRefresh) {
                val cached = when {
                    openedSource != null -> CrawlerCache.getFeed(cacheKey)
                    else -> CrawlerCache.getGlobalFeed(cacheKey)?.items
                }
                if (cached != null) {
                    listItems = cached
                    currentPage = page
                    isLoading = false
                    errorText = null
                    return@launch
                }
            }

            if (reset) {
                isLoading = true
                errorText = null
            } else {
                isLoadingMore = true
            }

            val res = runCatching {
                when {
                    openedSource != null && isSearching -> {
                        val fetched = openedSource.search(activeQuery, page)
                        CrawlerCache.putFeed(cacheKey, fetched)
                        fetched
                    }
                    openedSource != null -> {
                        val fetched = openedSource.popular(page)
                        CrawlerCache.putFeed(cacheKey, fetched)
                        fetched
                    }
                    isSearching ->
                        container.novelSourceRegistry.globalSearch(activeQuery, page, forceRefresh).items
                    selectedTab == DiscoverTab.HOT ->
                        container.novelSourceRegistry.globalPopular(page, forceRefresh).items
                    selectedTab == DiscoverTab.LATEST ->
                        container.novelSourceRegistry.globalLatest(page, forceRefresh).items
                    selectedTab == DiscoverTab.COMPLETED ->
                        container.novelSourceRegistry.globalCompleted(page, forceRefresh).items
                    else -> emptyList()
                }
            }

            res.onSuccess { fetched ->
                listItems = if (reset) fetched else (listItems + fetched).distinctBy { it.url }
                currentPage = page
                errorText = null
            }.onFailure { err ->
                if (reset) listItems = emptyList()
                errorText = err.message ?: "Failed to load novels."
            }

            isLoading = false
            isLoadingMore = false
        }
    }

    LaunchedEffect(selectedTabId, activeSourceId, activeQuery) {
        when {
            isSourcesList -> {
                isLoading = false
                errorText = null
            }
            isGlobalHome -> loadGlobalHome(forceRefresh = false)
            else -> loadList(reset = true, page = 1, forceRefresh = false)
        }
    }

    if (showUrlDialog) {
        LinkAndSourceDialog(
            isAddingSource = isAddingSource,
            errorText = addSourceError,
            onDismiss = {
                if (!isAddingSource) {
                    addSourceError = null
                    showUrlDialog = false
                }
            },
            onOpenNovelUrl = { url ->
                addSourceError = null
                showUrlDialog = false
                val matched = container.novelSourceRegistry.matchUrl(url)
                onOpenNovelDetail(matched.id, url.trim())
            },
            onAddSource = { siteUrl ->
                scope.launch {
                    isAddingSource = true
                    addSourceError = null
                    runCatching { container.novelSourceRegistry.addCustomSourceByUrl(siteUrl) }
                        .onSuccess { (newSource, _) ->
                            isAddingSource = false
                            addSourceError = null
                            showUrlDialog = false
                            activeQuery = ""
                            searchInput = ""
                            selectedTabId = DiscoverTab.SOURCES.id
                            activeSourceId = newSource.id
                        }
                        .onFailure { err ->
                            isAddingSource = false
                            addSourceError = err.message ?: "Could not add source."
                        }
                }
            }
        )
    }

    Scaffold(
        containerColor = palette.background,
        topBar = {
            Column(modifier = Modifier.background(palette.background)) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = palette.background,
                        titleContentColor = palette.textPrimary
                    ),
                    navigationIcon = {
                        if (openedSource != null) {
                            IconButton(onClick = {
                                activeSourceId = null
                                if (isSearching) {
                                    searchInput = ""
                                    activeQuery = ""
                                }
                            }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                    contentDescription = "Back to Sources",
                                    tint = palette.textPrimary
                                )
                            }
                        }
                    },
                    title = {
                        Text(
                            text = openedSource?.name ?: "Discover",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary
                        )
                    },
                    actions = {
                        if (!isSourcesList) {
                            IconButton(onClick = {
                                if (isGlobalHome) loadGlobalHome(forceRefresh = true)
                                else loadList(reset = true, page = 1, forceRefresh = true)
                            }) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = "Refresh",
                                    tint = palette.textSecondary
                                )
                            }
                        }
                        IconButton(onClick = {
                            searchVisible = !searchVisible
                            if (!searchVisible && activeQuery.isNotBlank()) {
                                searchInput = ""
                                activeQuery = ""
                            }
                        }) {
                            Icon(
                                imageVector = if (searchVisible) Icons.Outlined.Clear else Icons.Outlined.Search,
                                contentDescription = "Search",
                                tint = palette.textPrimary
                            )
                        }
                        IconButton(onClick = { showUrlDialog = true }) {
                            Icon(
                                imageVector = Icons.Outlined.Link,
                                contentDescription = "Paste novel URL or add source",
                                tint = palette.accent
                            )
                        }
                    }
                )

                // Expandable search bar
                AnimatedVisibility(
                    visible = searchVisible,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    OutlinedTextField(
                        value = searchInput,
                        onValueChange = { searchInput = it },
                        placeholder = {
                            Text(
                                text = if (openedSource != null) {
                                    "Search ${openedSource.name}…"
                                } else {
                                    "Search all sources…"
                                },
                                color = palette.textMuted
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = null,
                                tint = palette.textSecondary
                            )
                        },
                        trailingIcon = {
                            if (searchInput.isNotEmpty()) {
                                IconButton(onClick = {
                                    searchInput = ""
                                    activeQuery = ""
                                }) {
                                    Icon(
                                        imageVector = Icons.Outlined.Clear,
                                        contentDescription = "Clear search",
                                        tint = palette.textSecondary
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = palette.surface,
                            unfocusedContainerColor = palette.surface,
                            focusedBorderColor = palette.accent,
                            unfocusedBorderColor = palette.divider,
                            focusedTextColor = palette.textPrimary,
                            unfocusedTextColor = palette.textPrimary
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                activeQuery = searchInput.trim()
                                focusManager.clearFocus()
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }

                // Category tabs: Sources (left of Global) | Global | Hot | Latest Release | Completed
                if (openedSource == null) {
                    ScrollableTabRow(
                        selectedTabIndex = selectedTabIndex,
                        containerColor = palette.background,
                        contentColor = palette.accent,
                        edgePadding = 12.dp,
                        divider = { HorizontalDivider(color = palette.divider.copy(alpha = 0.7f)) },
                        indicator = { tabPositions ->
                            if (selectedTabIndex < tabPositions.size) {
                                TabRowDefaults.SecondaryIndicator(
                                    modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTabIndex]),
                                    height = 3.dp,
                                    color = palette.accent
                                )
                            }
                        }
                    ) {
                        DiscoverTab.entries.forEachIndexed { index, tab ->
                            val selected = index == selectedTabIndex
                            Tab(
                                selected = selected,
                                onClick = {
                                    if (selectedTabId != tab.id) {
                                        selectedTabId = tab.id
                                        activeSourceId = null
                                    }
                                },
                                text = {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (selected) palette.accent else palette.textSecondary,
                                        maxLines = 1
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Live download banner when a crawl is active or just finished
            if (downloadState.phase != DownloadPhase.IDLE) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.divider),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Download,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = when (downloadState.phase) {
                                        DownloadPhase.DOWNLOADING ->
                                            "Crawling ${downloadState.completedChapters}/${downloadState.totalChapters} · ${downloadState.novelTitle}"
                                        DownloadPhase.SAVING -> "Saving ${downloadState.novelTitle}…"
                                        DownloadPhase.COMPLETED -> "Added: ${downloadState.novelTitle}"
                                        DownloadPhase.FAILED -> "Failed: ${downloadState.errorMessage.orEmpty()}"
                                        DownloadPhase.CANCELLED -> "Download cancelled"
                                        DownloadPhase.IDLE -> ""
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            when {
                                downloadState.isActive -> TextButton(
                                    onClick = { container.novelDownloadManager.cancelDownload() }
                                ) { Text("Cancel", color = palette.danger) }
                                downloadState.phase == DownloadPhase.COMPLETED && downloadState.savedBookId != null -> TextButton(
                                    onClick = {
                                        val bookId = downloadState.savedBookId!!
                                        container.novelDownloadManager.clearCompletedOrError()
                                        onOpenBook(bookId)
                                    }
                                ) { Text("Read", color = palette.accent) }
                                else -> TextButton(
                                    onClick = { container.novelDownloadManager.clearCompletedOrError() }
                                ) { Text("Dismiss", color = palette.textMuted) }
                            }
                        }
                        if (downloadState.isActive) {
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { downloadState.progress },
                                color = palette.accent,
                                trackColor = palette.surfaceElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                            )
                        }
                    }
                }
            }

            when {
                isSourcesList -> {
                    SourcesListView(
                        sources = sources,
                        isCustom = { id -> container.novelSourceRegistry.isCustomSource(id) },
                        onOpenSource = { source ->
                            activeSourceId = source.id
                            activeQuery = ""
                            searchInput = ""
                        },
                        onRemoveCustom = { id ->
                            container.novelSourceRegistry.removeCustomSource(id)
                        },
                        onAddSourceClick = { showUrlDialog = true }
                    )
                }
                isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = palette.accent, strokeWidth = 2.5.dp)
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = if (openedSource != null) "Loading ${openedSource.name}…" else "Loading novels…",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary
                            )
                        }
                    }
                }
                errorText != null && (if (isGlobalHome) latestItems.isEmpty() && hotItems.isEmpty() else listItems.isEmpty()) -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = errorText.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textSecondary
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = {
                                        if (isGlobalHome) loadGlobalHome(forceRefresh = true)
                                        else loadList(reset = true, page = 1, forceRefresh = true)
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                                ) {
                                    Text("Retry")
                                }
                                OutlinedButton(onClick = { showUrlDialog = true }) {
                                    Text("Paste URL", color = palette.textPrimary)
                                }
                            }
                        }
                    }
                }
                isGlobalHome -> {
                    LazyColumn(
                        contentPadding = PaddingValues(top = 16.dp, bottom = 104.dp),
                        verticalArrangement = Arrangement.spacedBy(24.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (latestItems.isNotEmpty()) {
                            item {
                                DiscoveryCarouselSection(
                                    title = "Latest Release",
                                    items = latestItems,
                                    rowsPerColumn = 2,
                                    http = container.crawlerHttpClient,
                                    onSeeAll = { selectedTabId = DiscoverTab.LATEST.id },
                                    onNovelClick = { onOpenNovelDetail(it.sourceId, it.url) }
                                )
                            }
                        }
                        if (hotItems.isNotEmpty()) {
                            item {
                                DiscoveryCarouselSection(
                                    title = "HOT Novels",
                                    items = hotItems,
                                    rowsPerColumn = 3,
                                    http = container.crawlerHttpClient,
                                    onSeeAll = { selectedTabId = DiscoverTab.HOT.id },
                                    onNovelClick = { onOpenNovelDetail(it.sourceId, it.url) }
                                )
                            }
                        }
                    }
                }
                listItems.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isSearching) "No results for \"$activeQuery\"." else "No novels found.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                    }
                }
                else -> {
                    val useVerticalGrid = openedSource == null && !isSearching && (
                        selectedTab == DiscoverTab.HOT ||
                            selectedTab == DiscoverTab.LATEST ||
                            selectedTab == DiscoverTab.COMPLETED
                        )
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
                        verticalArrangement = Arrangement.spacedBy(if (useVerticalGrid) 16.dp else 10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (openedSource != null && container.novelSourceRegistry.isCustomSource(openedSource.id)) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = openedSource.baseUrl,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = {
                                            container.novelSourceRegistry.removeCustomSource(openedSource.id)
                                            activeSourceId = null
                                        }
                                    ) {
                                        Text("Remove source", color = palette.danger, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                        if (isSearching) {
                            item {
                                Text(
                                    text = "Results for \"$activeQuery\"",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = palette.textSecondary,
                                    modifier = Modifier.padding(bottom = 4.dp)
                                )
                            }
                        }
                        if (useVerticalGrid) {
                            val rows = listItems.chunked(2)
                            items(rows, key = { row -> row.joinToString("_") { it.url } }) { rowNovels ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    rowNovels.forEach { novel ->
                                        NovelGridCard(
                                            item = novel,
                                            http = container.crawlerHttpClient,
                                            modifier = Modifier.weight(1f),
                                            onClick = { onOpenNovelDetail(novel.sourceId, novel.url) }
                                        )
                                    }
                                    if (rowNovels.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        } else {
                            items(listItems, key = { it.url }) { novel ->
                                NovelResultCard(
                                    item = novel,
                                    http = container.crawlerHttpClient,
                                    onClick = { onOpenNovelDetail(novel.sourceId, novel.url) }
                                )
                            }
                        }
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isLoadingMore) {
                                    CircularProgressIndicator(
                                        color = palette.accent,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(24.dp)
                                    )
                                } else {
                                    OutlinedButton(
                                        onClick = { loadList(reset = false, page = currentPage + 1, forceRefresh = false) },
                                        border = BorderStroke(1.dp, palette.divider)
                                    ) {
                                        Text("Load more", color = palette.textPrimary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SourcesListView(
    sources: List<NovelSource>,
    isCustom: (String) -> Boolean,
    onOpenSource: (NovelSource) -> Unit,
    onRemoveCustom: (String) -> Unit,
    onAddSourceClick: () -> Unit
) {
    val palette = LocalReaderPalette.current
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Available Sources (${sources.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary
                )
                TextButton(onClick = onAddSourceClick) {
                    Text("+ Add Source", color = palette.accent, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        items(sources, key = { it.id }) { source ->
            val custom = isCustom(source.id)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.divider),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenSource(source) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(palette.accentSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Public,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = source.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary
                        )
                        Text(
                            text = source.description,
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (custom) {
                        TextButton(onClick = { onRemoveCustom(source.id) }) {
                            Text("Remove", color = palette.danger, style = MaterialTheme.typography.labelSmall)
                        }
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = "Open source",
                            tint = palette.textMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoveryCarouselSection(
    title: String,
    items: List<NovelSearchItem>,
    rowsPerColumn: Int,
    http: CrawlerHttpClient,
    onSeeAll: () -> Unit,
    onNovelClick: (NovelSearchItem) -> Unit
) {
    val palette = LocalReaderPalette.current
    val columns = remember(items, rowsPerColumn) { items.chunked(rowsPerColumn) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary
            )
            Text(
                text = "See All",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onSeeAll)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(columns) { columnItems ->
                Column(
                    modifier = Modifier.width(304.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    columnItems.forEach { novel ->
                        NovelResultCard(
                            item = novel,
                            http = http,
                            onClick = { onNovelClick(novel) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NovelGridCard(
    item: NovelSearchItem,
    http: CrawlerHttpClient,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalReaderPalette.current
    val interaction = remember { MutableInteractionSource() }

    Column(
        modifier = modifier
            .pressScale(interaction, pressedScale = 0.97f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
    ) {
        RemoteCoverImage(
            url = item.coverUrl,
            http = http,
            contentDescription = item.title,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .clip(RoundedCornerShape(14.dp))
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (!item.rating.isNullOrBlank() || !item.latestChapter.isNullOrBlank()) {
            Spacer(Modifier.height(3.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!item.rating.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.StarOutline,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = item.rating,
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary,
                            maxLines = 1
                        )
                    }
                }
                if (!item.latestChapter.isNullOrBlank()) {
                    Text(
                        text = item.latestChapter,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun NovelResultCard(
    item: NovelSearchItem,
    http: CrawlerHttpClient,
    onClick: () -> Unit
) {
    val palette = LocalReaderPalette.current
    val interaction = remember { MutableInteractionSource() }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.divider),
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interaction, pressedScale = 0.985f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RemoteCoverImage(
                url = item.coverUrl,
                http = http,
                contentDescription = item.title,
                modifier = Modifier
                    .width(62.dp)
                    .aspectRatio(0.7f)
                    .clip(RoundedCornerShape(10.dp))
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!item.author.isNullOrBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = item.author,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!item.rating.isNullOrBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.StarOutline,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = item.rating,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary,
                                maxLines = 1
                            )
                        }
                    }
                    if (!item.latestChapter.isNullOrBlank()) {
                        Text(
                            text = item.latestChapter,
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LinkAndSourceDialog(
    isAddingSource: Boolean,
    errorText: String?,
    onDismiss: () -> Unit,
    onOpenNovelUrl: (String) -> Unit,
    onAddSource: (String) -> Unit
) {
    val palette = LocalReaderPalette.current
    var mode by remember { mutableIntStateOf(0) } // 0 = Open Novel URL, 1 = Add Source
    var urlText by remember { mutableStateOf("") }
    val trimmed = urlText.trim()
    val isValid = trimmed.length > 4 && (trimmed.contains('.') || trimmed.startsWith("http", ignoreCase = true))

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textSecondary,
        title = { Text("Link or Add Source") },
        text = {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Novel URL", "Add Source").forEachIndexed { idx, label ->
                        val selected = mode == idx
                        Surface(
                            onClick = { if (!isAddingSource) mode = idx },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) palette.accent else palette.surfaceElevated,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) palette.surface else palette.textSecondary
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = if (mode == 0) {
                        "Paste any novel table-of-contents URL to fetch its chapters and download."
                    } else {
                        "Paste any web novel site link (e.g. freewebnovel.com or scribblehub.com). Cloudflare checks are handled in-app automatically."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = urlText,
                    onValueChange = { urlText = it },
                    placeholder = {
                        Text(if (mode == 0) "https://allnovelfull.net/..." else "https://freewebnovel.com")
                    },
                    singleLine = true,
                    enabled = !isAddingSource,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (isAddingSource) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            color = palette.accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Checking if site is crawlable…",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textMuted
                        )
                    }
                }
                if (!errorText.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.danger
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val normalized = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
                        trimmed
                    } else {
                        "https://$trimmed"
                    }
                    if (mode == 0) onOpenNovelUrl(normalized) else onAddSource(normalized)
                },
                enabled = isValid && !isAddingSource,
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
            ) {
                Text(if (mode == 0) "Fetch" else "Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isAddingSource) {
                Text("Cancel", color = palette.textSecondary)
            }
        }
    )
}
