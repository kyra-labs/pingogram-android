package dev.kyralabs.pingogram.feature.profile.chatinfo

import dev.kyralabs.pingogram.core.domain.model.AdministratorRights
import dev.kyralabs.pingogram.core.domain.model.GroupInfo
import dev.kyralabs.pingogram.core.domain.model.GroupKind
import dev.kyralabs.pingogram.core.domain.model.MemberPermissions
import dev.kyralabs.pingogram.core.domain.model.MemberRole
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** [canAddMembers]: who may add people to a group or channel, which shows "Add members" and the person-add button. */
class CanAddMembersTest {
    private val inviting = MemberPermissions(canInviteUsers = true)

    private fun info(
        role: MemberRole,
        kind: GroupKind = GroupKind.Supergroup,
        permissions: MemberPermissions = MemberPermissions.None,
    ) = GroupInfo(
        kind = kind,
        usernames = persistentListOf(),
        memberCount = 3,
        isVerified = false,
        isScam = false,
        isFake = false,
        myRole = role,
        defaultPermissions = permissions,
        details = null,
    )

    @Test
    fun `administrators need the right to invite, in groups and channels alike`() {
        val inviter = MemberRole.Administrator(true, AdministratorRights(canInviteUsers = true))
        val other = MemberRole.Administrator(true, AdministratorRights(canDeleteMessages = true))

        assertEquals(true, info(MemberRole.Owner(isMember = true), GroupKind.Channel).canAddMembers())
        assertEquals(true, info(inviter, GroupKind.Channel).canAddMembers())
        assertEquals(false, info(other, permissions = inviting).canAddMembers())
    }

    @Test
    fun `members add people where the group's permissions, or their own while restricted, let them`() {
        assertEquals(true, info(MemberRole.Member, permissions = inviting).canAddMembers())
        assertEquals(true, info(MemberRole.Member, GroupKind.BasicGroup, inviting).canAddMembers())
        assertEquals(false, info(MemberRole.Member).canAddMembers())
        assertEquals(true, info(MemberRole.Restricted(true, 0, inviting)).canAddMembers())
        assertEquals(
            false,
            info(MemberRole.Restricted(true, 0, MemberPermissions.None), permissions = inviting).canAddMembers(),
        )
    }

    @Test
    fun `a channel's subscribers, and those who left or were removed, add no one`() {
        assertEquals(false, info(MemberRole.Member, GroupKind.Channel, inviting).canAddMembers())
        assertEquals(false, info(MemberRole.Left, permissions = inviting).canAddMembers())
        assertEquals(false, info(MemberRole.Banned(0), permissions = inviting).canAddMembers())
    }
}
