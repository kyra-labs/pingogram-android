package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable

/**
 * The chat list's state for the scroll A/B against `AheadPrefetchStrategy`: v2.5.0's [LazyListState] with a cache
 * window ([ChatListCacheWindow]). Items within half a screen beyond the viewport compose ahead while the list scrolls,
 * and those it scrolled past stay composed for a screen behind it. Saved like [rememberLazyListState].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun rememberChatListState(): LazyListState = rememberLazyListState(cacheWindow = ChatListCacheWindow)

/**
 * A [rememberChatListState] made outside composition, at [firstVisibleItemIndex] scrolled
 * [firstVisibleItemScrollOffset] past it: each chat folder's.
 */
@OptIn(ExperimentalFoundationApi::class)
internal fun chatListState(
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
): LazyListState = LazyListState(ChatListCacheWindow, firstVisibleItemIndex, firstVisibleItemScrollOffset)

/** Half a viewport ahead, one behind, as in v2.5.0. */
@OptIn(ExperimentalFoundationApi::class)
private val ChatListCacheWindow =
    LazyLayoutCacheWindow(aheadFraction = CACHE_AHEAD_FRACTION, behindFraction = CACHE_BEHIND_FRACTION)

private const val CACHE_AHEAD_FRACTION = 0.5f
private const val CACHE_BEHIND_FRACTION = 1f
