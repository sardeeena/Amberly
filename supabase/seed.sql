-- Amberly Seed Data (Safe Local/Development Seed)
-- No hardcoded passwords, API keys, or admin user assignments.
-- Grant your first super_admin manually via Supabase SQL Editor after creating your Auth account:
--   insert into public.user_roles (user_id, role_code) values ('<YOUR_AUTH_UUID>', 'super_admin');

insert into public.roles (code, display_name, description, is_staff) values
    ('super_admin', 'Super Admin', 'Full platform access including staff permissions and settings', true),
    ('admin', 'Admin', 'Operations management across users, content, rewards, and support', true),
    ('finance_manager', 'Finance Manager', 'Wallet ledger, withdrawal reviews, and financial analytics', true),
    ('support_manager', 'Support Manager', 'Support tickets, disputes, and fraud report triage', true),
    ('content_manager', 'Content Manager', 'Tasks, offers, surveys, rewards catalog, and campaigns', true)
on conflict (code) do nothing;

insert into public.permissions (code, description) values
    ('OVERVIEW_VIEW', 'View executive platform overview'),
    ('USERS_VIEW', 'View user profiles and history'),
    ('USERS_MANAGE', 'Suspend, restrict, or restore accounts'),
    ('TASKS_VIEW', 'View tasks and submissions'),
    ('TASKS_MANAGE', 'Create, edit, publish, pause, and review tasks'),
    ('SURVEYS_VIEW', 'View surveys and submitted responses'),
    ('SURVEYS_MANAGE', 'Manage surveys, questions, and response approvals'),
    ('REWARDS_VIEW', 'View rewards catalog and redemptions'),
    ('REWARDS_MANAGE', 'Manage rewards catalog and inventory'),
    ('WALLET_VIEW', 'Inspect user wallets, ledgers, and withdrawals'),
    ('WITHDRAWALS_REVIEW', 'Approve/reject simulated withdrawals and ledger adjustments'),
    ('CAMPAIGNS_MANAGE', 'Create and broadcast notifications and campaigns'),
    ('SUPPORT_VIEW', 'View support tickets and disputes'),
    ('SUPPORT_MANAGE', 'Reply to tickets and update ticket statuses'),
    ('FRAUD_VIEW', 'View fraud and suspicious activity reports'),
    ('FRAUD_MANAGE', 'Investigate and resolve fraud reports'),
    ('ANALYTICS_VIEW', 'View growth, engagement, and financial analytics'),
    ('STAFF_MANAGE', 'Grant or revoke staff roles and permissions'),
    ('SETTINGS_MANAGE', 'Update reward rules, limits, and platform settings'),
    ('AUDIT_VIEW', 'Inspect immutable administrative audit logs')
on conflict (code) do nothing;

-- Role-to-permission assignments
insert into public.role_permissions (role_code, permission_code)
select 'super_admin', code from public.permissions
on conflict do nothing;

insert into public.role_permissions (role_code, permission_code) values
    ('admin', 'OVERVIEW_VIEW'), ('admin', 'USERS_VIEW'), ('admin', 'USERS_MANAGE'),
    ('admin', 'TASKS_VIEW'), ('admin', 'TASKS_MANAGE'),
    ('admin', 'SURVEYS_VIEW'), ('admin', 'SURVEYS_MANAGE'),
    ('admin', 'REWARDS_VIEW'), ('admin', 'REWARDS_MANAGE'),
    ('admin', 'WALLET_VIEW'), ('admin', 'CAMPAIGNS_MANAGE'),
    ('admin', 'SUPPORT_VIEW'), ('admin', 'SUPPORT_MANAGE'),
    ('admin', 'FRAUD_VIEW'), ('admin', 'ANALYTICS_VIEW'), ('admin', 'AUDIT_VIEW'),
    ('finance_manager', 'OVERVIEW_VIEW'), ('finance_manager', 'USERS_VIEW'),
    ('finance_manager', 'WALLET_VIEW'), ('finance_manager', 'WITHDRAWALS_REVIEW'),
    ('finance_manager', 'REWARDS_VIEW'), ('finance_manager', 'ANALYTICS_VIEW'), ('finance_manager', 'AUDIT_VIEW'),
    ('support_manager', 'OVERVIEW_VIEW'), ('support_manager', 'USERS_VIEW'),
    ('support_manager', 'SUPPORT_VIEW'), ('support_manager', 'SUPPORT_MANAGE'),
    ('support_manager', 'FRAUD_VIEW'), ('support_manager', 'FRAUD_MANAGE'),
    ('content_manager', 'OVERVIEW_VIEW'),
    ('content_manager', 'TASKS_VIEW'), ('content_manager', 'TASKS_MANAGE'),
    ('content_manager', 'SURVEYS_VIEW'), ('content_manager', 'SURVEYS_MANAGE'),
    ('content_manager', 'REWARDS_VIEW'), ('content_manager', 'REWARDS_MANAGE'),
    ('content_manager', 'CAMPAIGNS_MANAGE'), ('content_manager', 'ANALYTICS_VIEW')
on conflict do nothing;

insert into public.platform_settings (id) values (1) on conflict (id) do nothing;
