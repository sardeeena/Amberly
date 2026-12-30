package com.example.data

import com.example.data.remote.PlatformSettingsDto

/**
 * Legitimate static application metadata (non-fake catalog defaults, payment rail specs,
 * milestone thresholds, and production-accurate FAQs).
 * Contains NO mock user profiles, fake balances, or sample transactions.
 */
object AppCatalogDefaults {
    val guestProfile = UserProfile(
        name = "Amberly Guest",
        initials = "AG",
        email = "",
        membershipLevel = "Signed out",
        memberSince = "",
        nextLevelName = "Silver",
        completedTasks = 0,
        completedSurveys = 0,
        streakDays = 0,
    )

    val defaultPlatformSettings = PlatformSettingsDto(
        id = 1,
        pointsPerUsd = BrandConfig.POINTS_PER_DOLLAR,
        minWithdrawalCents = 500L,
        maxWithdrawalCents = 50_000L,
        bankFeeThresholdCents = 2500L,
        bankUnderThresholdFeeCents = 50L,
        enabledCurrencies = listOf("USD", "EUR", "GBP", "AED"),
        maintenanceMode = false,
        realPaymentsEnabled = false,
    )

    val milestones = listOf(
        RewardMilestone(
            id = "m_500",
            title = "Warm Welcome",
            subtitle = "First reward unlocked",
            targetPoints = 500,
            bonusPoints = 50,
        ),
        RewardMilestone(
            id = "m_1500",
            title = "Amber Regular",
            subtitle = "Bonus survey invitations",
            targetPoints = 1500,
            bonusPoints = 150,
        ),
        RewardMilestone(
            id = "m_3000",
            title = "Gold Earner",
            subtitle = "Priority payout review",
            targetPoints = 3000,
            bonusPoints = 350,
        ),
        RewardMilestone(
            id = "m_5000",
            title = "Studio Insider",
            subtitle = "Top-tier reward access",
            targetPoints = 5000,
            bonusPoints = 600,
        ),
    )

    val paymentMethods = listOf(
        PaymentMethod(
            id = "pm_paypal",
            name = "PayPal",
            description = "Transfer to your linked PayPal email (pending provider activation)",
            processingTime = "Within 24 hours once active",
            feeLabel = "Free",
            flatFeeCents = 0L,
            minWithdrawalCents = 500L,
            maxWithdrawalCents = 50_000L,
            iconKey = "paypal",
        ),
        PaymentMethod(
            id = "pm_bank",
            name = "Bank transfer",
            description = "Direct deposit to checking account (pending provider activation)",
            processingTime = "1–3 business days once active",
            feeLabel = "$0.50 under $25",
            flatFeeCents = 0L,
            underThresholdCents = 2500L,
            underThresholdFeeCents = 50L,
            minWithdrawalCents = 1000L,
            maxWithdrawalCents = 50_000L,
            iconKey = "bank",
        ),
        PaymentMethod(
            id = "pm_gift",
            name = "Gift cards",
            description = "Digital voucher redemption (pending provider activation)",
            processingTime = "Instant delivery once active",
            feeLabel = "Free",
            flatFeeCents = 0L,
            minWithdrawalCents = 500L,
            maxWithdrawalCents = 25_000L,
            iconKey = "gift",
        ),
        PaymentMethod(
            id = "pm_virtual",
            name = "Prepaid virtual card",
            description = "Single-use or reloadable online card (pending provider activation)",
            processingTime = "1–2 hours once active",
            feeLabel = "$0.75 fee",
            flatFeeCents = 75L,
            minWithdrawalCents = 1500L,
            maxWithdrawalCents = 50_000L,
            iconKey = "card",
        ),
    )

    val faqItems = listOf(
        FaqItem(
            id = "f1",
            topic = "Payments",
            question = "Are real-money withdrawals active right now?",
            answer = "External payment provider transfers remain locked off until payout provider approval and security verification are complete. Withdrawal requests are safely tracked in the Supabase ledger and reviewed by staff without sending real funds.",
        ),
        FaqItem(
            id = "f2",
            topic = "Payments",
            question = "How are points and cash separated?",
            answer = "Points and cash are stored in separate integer ledger balances. Gift cards deduct points only. Cash redemptions explicitly convert points to USD cents using the server platform rate.",
        ),
        FaqItem(
            id = "f3",
            topic = "Tasks & Surveys",
            question = "Do my survey answers save if I exit?",
            answer = "Yes. Draft answers are saved on your device so you can return later. When you submit a completed survey while signed in, answers are sent atomically to Amberly's backend for verification.",
        ),
        FaqItem(
            id = "f4",
            topic = "Tasks & Surveys",
            question = "What happens if a task or withdrawal is tapped twice?",
            answer = "Every task completion, reward redemption, and withdrawal request uses database transactions, row locking, and unique idempotency keys so balances are never credited or debited twice.",
        ),
        FaqItem(
            id = "f5",
            topic = "Account",
            question = "How do I update my profile or request account deletion?",
            answer = "Open Profile → Settings to edit your display name or submit an account deletion request. Financial ledger records remain append-only for compliance.",
        ),
        FaqItem(
            id = "f6",
            topic = "Account",
            question = "How do I change display currency?",
            answer = "Open Profile → Settings → Display currency to format balances in USD, EUR, GBP, or AED.",
        ),
    )
}
