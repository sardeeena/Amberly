package com.example.domain

/**
 * Granular staff roles enforced by PostgreSQL RBAC and RLS policies.
 * Regular users hold NO staff roles.
 */
enum class StaffRole(val code: String, val displayName: String, val description: String) {
    SUPER_ADMIN(
        code = "super_admin",
        displayName = "Super Admin",
        description = "Full platform access including staff permissions and platform settings",
    ),
    ADMIN(
        code = "admin",
        displayName = "Admin",
        description = "Operations management across users, content, rewards, and support",
    ),
    FINANCE_MANAGER(
        code = "finance_manager",
        displayName = "Finance Manager",
        description = "Wallet ledger, simulated withdrawal reviews, and financial analytics",
    ),
    SUPPORT_MANAGER(
        code = "support_manager",
        displayName = "Support Manager",
        description = "Support tickets, disputes, and fraud report triage",
    ),
    CONTENT_MANAGER(
        code = "content_manager",
        displayName = "Content Manager",
        description = "Tasks, offers, surveys, rewards catalog, and campaigns",
    );

    companion object {
        fun fromCode(code: String): StaffRole? = entries.firstOrNull { it.code == code.lowercase() }
    }
}

/**
 * Granular permissions returned by the Supabase `get_my_access_context()` RPC.
 * UI checks mirror backend enforcement; the backend always has final authority.
 */
enum class AdminPermission(val code: String) {
    OVERVIEW_VIEW("OVERVIEW_VIEW"),
    USERS_VIEW("USERS_VIEW"),
    USERS_MANAGE("USERS_MANAGE"),
    TASKS_VIEW("TASKS_VIEW"),
    TASKS_MANAGE("TASKS_MANAGE"),
    SURVEYS_VIEW("SURVEYS_VIEW"),
    SURVEYS_MANAGE("SURVEYS_MANAGE"),
    REWARDS_VIEW("REWARDS_VIEW"),
    REWARDS_MANAGE("REWARDS_MANAGE"),
    WALLET_VIEW("WALLET_VIEW"),
    WITHDRAWALS_REVIEW("WITHDRAWALS_REVIEW"),
    CAMPAIGNS_MANAGE("CAMPAIGNS_MANAGE"),
    SUPPORT_VIEW("SUPPORT_VIEW"),
    SUPPORT_MANAGE("SUPPORT_MANAGE"),
    FRAUD_VIEW("FRAUD_VIEW"),
    FRAUD_MANAGE("FRAUD_MANAGE"),
    ANALYTICS_VIEW("ANALYTICS_VIEW"),
    STAFF_MANAGE("STAFF_MANAGE"),
    SETTINGS_MANAGE("SETTINGS_MANAGE"),
    AUDIT_VIEW("AUDIT_VIEW");

    companion object {
        fun fromCode(code: String): AdminPermission? =
            entries.firstOrNull { it.code == code.uppercase() }
    }
}

/**
 * All 13 modules in the Amberly Admin Dashboard, paired with their required permission.
 */
enum class AdminModule(
    val id: String,
    val title: String,
    val shortTitle: String,
    val requiredPermission: AdminPermission,
) {
    OVERVIEW("overview", "Overview", "Overview", AdminPermission.OVERVIEW_VIEW),
    USERS("users", "Users", "Users", AdminPermission.USERS_VIEW),
    TASKS("tasks", "Tasks & Offers", "Tasks", AdminPermission.TASKS_VIEW),
    SURVEYS("surveys", "Surveys", "Surveys", AdminPermission.SURVEYS_VIEW),
    REWARDS("rewards", "Rewards Catalog", "Rewards", AdminPermission.REWARDS_VIEW),
    WALLET("wallet", "Wallet & Withdrawals", "Wallet", AdminPermission.WALLET_VIEW),
    CAMPAIGNS("campaigns", "Notifications & Campaigns", "Campaigns", AdminPermission.CAMPAIGNS_MANAGE),
    SUPPORT("support", "Support Tickets", "Support", AdminPermission.SUPPORT_VIEW),
    FRAUD("fraud", "Fraud & Reports", "Fraud", AdminPermission.FRAUD_VIEW),
    ANALYTICS("analytics", "Analytics", "Analytics", AdminPermission.ANALYTICS_VIEW),
    STAFF("staff", "Staff & Permissions", "Staff", AdminPermission.STAFF_MANAGE),
    SETTINGS("settings", "Platform Settings", "Settings", AdminPermission.SETTINGS_MANAGE),
    AUDIT("audit", "Audit Logs", "Audit", AdminPermission.AUDIT_VIEW),
}

data class AccessContext(
    val userId: String,
    val email: String,
    val fullName: String,
    val isStaff: Boolean,
    val roles: Set<StaffRole>,
    val permissions: Set<AdminPermission>,
) {
    val canAccessAdmin: Boolean
        get() = isStaff && (roles.contains(StaffRole.SUPER_ADMIN) || permissions.isNotEmpty())

    fun hasPermission(permission: AdminPermission): Boolean =
        roles.contains(StaffRole.SUPER_ADMIN) || permissions.contains(permission)

    fun visibleModules(): List<AdminModule> =
        if (!canAccessAdmin) emptyList()
        else AdminModule.entries.filter { hasPermission(it.requiredPermission) }

    val primaryRoleLabel: String
        get() = roles.minByOrNull { it.ordinal }?.displayName ?: "Member"
}

sealed interface AuthSessionState {
    data object UnconfiguredOffline : AuthSessionState
    data object Loading : AuthSessionState
    data object SignedOut : AuthSessionState
    data class Authenticated(val access: AccessContext) : AuthSessionState
    data class PasswordRecovery(val email: String) : AuthSessionState
    data class Error(val message: String, val isNetworkError: Boolean = false) : AuthSessionState

    val canAccessAdmin: Boolean
        get() = (this as? Authenticated)?.access?.canAccessAdmin == true

    val currentAccess: AccessContext?
        get() = (this as? Authenticated)?.access
}
