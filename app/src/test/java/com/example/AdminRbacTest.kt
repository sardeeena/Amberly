package com.example

import com.example.data.remote.SupabaseConfig
import com.example.domain.AccessContext
import com.example.domain.AdminModule
import com.example.domain.AdminPermission
import com.example.domain.AuthSessionState
import com.example.domain.StaffRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminRbacTest {

    private fun regularUser() = AccessContext(
        userId = "u-1",
        email = "member@example.com",
        fullName = "Member",
        isStaff = false,
        roles = emptySet(),
        permissions = emptySet(),
    )

    private fun financeManager() = AccessContext(
        userId = "f-1",
        email = "finance@example.com",
        fullName = "Finance Lead",
        isStaff = true,
        roles = setOf(StaffRole.FINANCE_MANAGER),
        permissions = setOf(
            AdminPermission.OVERVIEW_VIEW,
            AdminPermission.USERS_VIEW,
            AdminPermission.WALLET_VIEW,
            AdminPermission.WITHDRAWALS_REVIEW,
            AdminPermission.ANALYTICS_VIEW,
            AdminPermission.AUDIT_VIEW,
        ),
    )

    private fun superAdmin() = AccessContext(
        userId = "s-1",
        email = "owner@example.com",
        fullName = "Owner",
        isStaff = true,
        roles = setOf(StaffRole.SUPER_ADMIN),
        permissions = emptySet(), // SUPER_ADMIN inherits all permissions
    )

    @Test
    fun `regular user cannot access admin dashboard or see any modules`() {
        val access = regularUser()
        assertFalse(access.canAccessAdmin)
        assertTrue(access.visibleModules().isEmpty())
        assertFalse(AuthSessionState.Authenticated(access).canAccessAdmin)
    }

    @Test
    fun `finance manager sees only permitted modules and cannot manage staff or settings`() {
        val access = financeManager()
        assertTrue(access.canAccessAdmin)
        val visible = access.visibleModules()
        assertTrue(AdminModule.WALLET in visible)
        assertTrue(AdminModule.OVERVIEW in visible)
        assertTrue(AdminModule.AUDIT in visible)
        assertFalse(AdminModule.STAFF in visible)
        assertFalse(AdminModule.SETTINGS in visible)
        assertFalse(AdminModule.CAMPAIGNS in visible)
    }

    @Test
    fun `super admin can access all 13 admin modules`() {
        val access = superAdmin()
        assertTrue(access.canAccessAdmin)
        assertEquals(13, access.visibleModules().size)
        assertTrue(access.hasPermission(AdminPermission.STAFF_MANAGE))
        assertTrue(access.hasPermission(AdminPermission.SETTINGS_MANAGE))
    }

    @Test
    fun `user with permissions but isStaff false cannot enter admin console`() {
        val spoofed = regularUser().copy(permissions = setOf(AdminPermission.STAFF_MANAGE))
        assertFalse(spoofed.canAccessAdmin)
        assertTrue(spoofed.visibleModules().isEmpty())
    }

    @Test
    fun `supabase URL validator rejects http and placeholder URLs`() {
        assertFalse(SupabaseConfig.isValidSupabaseUrl(""))
        assertFalse(SupabaseConfig.isValidSupabaseUrl("http://insecure.supabase.co"))
        assertFalse(SupabaseConfig.isValidSupabaseUrl("https://placeholder.supabase.co"))
        assertTrue(SupabaseConfig.isValidSupabaseUrl("https://abcdefgh.supabase.co"))
    }
}
