package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.map
import dev.kyralabs.pingogram.core.data.updates.updateRouter
import dev.kyralabs.pingogram.core.data.updates.updatesOf
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi

/** TDLib's boolean option [name], as [option] follows it. Unset, unreadable or not a boolean, it is false. */
internal fun TdlibClient.booleanOption(
    name: String,
    scope: CoroutineScope,
): Flow<Boolean> = option(name, scope).map { it.isTrue() }.distinctUntilChanged()

/** TDLib's integer option [name], as [option] follows it. Unset, unreadable or not an integer, it is null. */
internal fun TdlibClient.integerOption(
    name: String,
    scope: CoroutineScope,
): Flow<Long?> = option(name, scope).map { (it as? TdApi.OptionValueInteger)?.value }.distinctUntilChanged()

/**
 * TDLib's option [name]: read with `getOption` once per collection, then followed through `updateOption`, to which it
 * subscribes first (through the router of [scope]), so no change in between is missed; null when it cannot be read.
 */
private fun TdlibClient.option(
    name: String,
    scope: CoroutineScope,
): Flow<TdApi.OptionValue?> =
    channelFlow {
        launch(start = CoroutineStart.UNDISPATCHED) {
            updateRouter(scope).updatesOf<TdApi.UpdateOption>().collect { update ->
                if (update.name == name) send(update.value)
            }
        }
        send((request(TdApi.GetOption(name)) as? Outcome.Success)?.value)
    }

/** Sets TDLib's boolean option [name] to [value]. */
internal suspend fun TdlibClient.setBooleanOption(
    name: String,
    value: Boolean,
): Outcome<Unit> = request(TdApi.SetOption(name, TdApi.OptionValueBoolean(value))).map {}

private fun TdApi.OptionValue?.isTrue(): Boolean = (this as? TdApi.OptionValueBoolean)?.value == true
