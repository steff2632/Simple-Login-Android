package io.simplelogin.core.data

import androidx.paging.ExperimentalPagingApi
import androidx.paging.LoadType
import androidx.paging.PagingState
import androidx.paging.RemoteMediator
import androidx.room.withTransaction
import io.simplelogin.core.database.AliasFilterMembershipEntity
import io.simplelogin.core.database.AliasFilterSeenEntity
import io.simplelogin.core.database.AliasWithMailboxes
import io.simplelogin.core.database.SimpleLoginDatabase
import io.simplelogin.core.database.StatsEntity
import io.simplelogin.core.database.SyncMetaEntity
import io.simplelogin.core.database.cacheAlias
import io.simplelogin.core.database.replaceAllIfChanged
import io.simplelogin.core.database.toEntity
import io.simplelogin.core.database.upsertIfChanged
import io.simplelogin.core.model.Result
import io.simplelogin.core.model.api.Alias
import io.simplelogin.core.model.api.ApiError
import io.simplelogin.core.model.api.ApiKey
import io.simplelogin.core.model.api.Mailboxes
import io.simplelogin.core.model.api.Stats
import io.simplelogin.core.model.ui.AliasFilterMode
import io.simplelogin.core.network.datasource.AliasesRemoteDatasource
import io.simplelogin.core.network.datasource.MailboxesRemoteDatasource
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

class PagingApiException(val apiError: ApiError) : Exception()

@OptIn(ExperimentalPagingApi::class)
class AliasRemoteMediator(
    private val apiKey: ApiKey,
    private val filterMode: AliasFilterMode,
    private val database: SimpleLoginDatabase,
    private val aliasesDatasource: AliasesRemoteDatasource,
    private val mailboxesDatasource: MailboxesRemoteDatasource,
    private val connectivityObserver: NetworkStatus
) : RemoteMediator<Int, AliasWithMailboxes>() {
    private val aliasDao = database.aliasDao()
    private val mailboxDao = database.mailboxDao()
    private val syncMetaDao = database.syncMetaDao()

    override suspend fun initialize(): InitializeAction = when {
        connectivityObserver.isOnline() -> InitializeAction.LAUNCH_INITIAL_REFRESH
        aliasDao.countMembership(filterMode.name) > 0 -> InitializeAction.SKIP_INITIAL_REFRESH
        else -> InitializeAction.LAUNCH_INITIAL_REFRESH
    }

    @Suppress("ReturnCount")
    override suspend fun load(
        loadType: LoadType,
        state: PagingState<Int, AliasWithMailboxes>
    ): MediatorResult {
        if (!connectivityObserver.isOnline()) {
            return MediatorResult.Error(PagingApiException(ApiError.NoConnection))
        }

        val meta = syncMetaDao.get(filterMode.name)
        val page = pageFor(loadType, meta)
            ?: return MediatorResult.Success(endOfPaginationReached = true)

        val (aliasesResult, statsResult, mailboxResult) = fetchPage(loadType, page)
        val aliases = when (aliasesResult) {
            is Result.Success -> aliasesResult.value.aliases
            is Result.Failure -> return MediatorResult.Error(PagingApiException(aliasesResult.error))
        }

        if (statsResult is Result.Failure) {
            return MediatorResult.Error(PagingApiException(statsResult.error))
        }
        if (mailboxResult is Result.Failure) {
            return MediatorResult.Error(PagingApiException(mailboxResult.error))
        }

        savePage(
            loadType = loadType,
            page = page,
            meta = meta,
            aliases = aliases,
            stats = (statsResult as? Result.Success)?.value,
            mailboxes = (mailboxResult as? Result.Success)?.value
        )
        return MediatorResult.Success(endOfPaginationReached = aliases.isEmpty())
    }

    private fun pageFor(loadType: LoadType, meta: SyncMetaEntity?): Int? = when (loadType) {
        LoadType.REFRESH -> 0
        LoadType.PREPEND -> null
        LoadType.APPEND -> meta?.next_page
    }

    private suspend fun fetchPage(loadType: LoadType, page: Int) = coroutineScope {
        val aliasesDeferred = async {
            aliasesDatasource.fetchAliases(
                apiKey = apiKey,
                filterMode = filterMode,
                pageId = page
            )
        }
        val statsDeferred = if (loadType == LoadType.REFRESH && filterMode == AliasFilterMode.ALL) {
            async { aliasesDatasource.fetchStats(apiKey) }
        } else {
            null
        }
        val mailboxesDeferred =
            if (loadType == LoadType.REFRESH && filterMode == AliasFilterMode.ALL) {
                async { mailboxesDatasource.getMailboxes(apiKey) }
            } else {
                null
            }
        Triple(aliasesDeferred.await(), statsDeferred?.await(), mailboxesDeferred?.await())
    }

    private suspend fun savePage(
        loadType: LoadType,
        page: Int,
        meta: SyncMetaEntity?,
        aliases: List<Alias>,
        stats: Stats?,
        mailboxes: Mailboxes?
    ) {
        val generation = if (loadType == LoadType.REFRESH) {
            maxOf(System.currentTimeMillis(), (meta?.generation ?: 0L) + 1L)
        } else {
            meta?.generation ?: 0L
        }
        val nextPage = if (aliases.isEmpty()) null else page + 1
        database.withTransaction {
            aliases.forEach { alias -> database.cacheAlias(alias) }
            aliasDao.insertMemberships(
                aliases.map { alias ->
                    AliasFilterMembershipEntity(alias_id = alias.id.value, filter_mode = filterMode.name)
                }
            )
            aliasDao.markSeen(
                aliases.map { alias ->
                    AliasFilterSeenEntity(
                        alias_id = alias.id.value,
                        filter_mode = filterMode.name,
                        generation = generation
                    )
                }
            )
            if (mailboxes != null) {
                mailboxDao.replaceAllIfChanged(mailboxes.value.map { it.toEntity() })
            }
            if (stats != null) {
                database.statsDao().upsertIfChanged(
                    StatsEntity(
                        aliasCount = stats.aliasCount,
                        blockCount = stats.blockCount,
                        forwardCount = stats.forwardCount,
                        replyCount = stats.replyCount,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
            if (aliases.isEmpty()) {
                aliasDao.pruneUnseenMembership(filterMode.name, generation)
                aliasDao.pruneStaleSeen(filterMode.name, generation)
                if (filterMode == AliasFilterMode.ALL) {
                    aliasDao.pruneNotInAll()
                }
            }
            syncMetaDao.upsert(
                SyncMetaEntity(
                    filter_mode = filterMode.name,
                    next_page = nextPage,
                    generation = generation,
                    last_refreshed_at = if (loadType == LoadType.REFRESH) {
                        System.currentTimeMillis()
                    } else {
                        meta?.last_refreshed_at ?: 0L
                    }
                )
            )
        }
    }
}
