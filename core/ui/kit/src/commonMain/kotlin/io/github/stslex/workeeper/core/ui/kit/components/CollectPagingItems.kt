// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper.core.ui.kit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import io.github.stslex.workeeper.core.core.coroutine.scope.AppScopeLifetime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel

val LocalPagingLifetime = staticCompositionLocalOf<AppScopeLifetime?> { null }

private class PagingLifetime(owner: AppScopeLifetime) : RememberObserver {
    val scope = owner.childScope(Dispatchers.Main.immediate)
    override fun onRemembered() = Unit
    override fun onForgotten() = scope.cancel()
    override fun onAbandoned() = scope.cancel()
}

/** Keep page-event collection and deferred row transformations inside the owning Room generation. */
@Composable
fun <T : Any> PagingUiState<PagingData<T>>.collectAsItems(): LazyPagingItems<T> {
    val lifetime = LocalPagingLifetime.current
    val paging = lifetime?.let { remember(it, this) { PagingLifetime(it) } }
    return remember(this, paging) {
        val upstream = this()
        if (paging == null) upstream else upstream.cachedIn(paging.scope)
    }.collectAsLazyPagingItems()
}
