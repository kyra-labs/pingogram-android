package dev.kyralabs.pingogram.core.testing

import dev.kyralabs.pingogram.core.domain.usecase.CheckMainMiniApp
import dev.kyralabs.pingogram.core.domain.usecase.MiniAppCheck

/** [CheckMainMiniApp] answering [answer], Mini Apps off at first as by default; records the bots asked about. */
class FakeCheckMainMiniApp(
    var answer: MiniAppCheck = MiniAppCheck.MiniAppsOff,
) : CheckMainMiniApp {
    val asked = mutableListOf<Long>()

    override suspend fun check(botUserId: Long): MiniAppCheck {
        asked += botUserId
        return answer
    }
}
