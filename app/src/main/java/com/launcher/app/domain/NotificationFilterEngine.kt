package com.launcher.app.domain

data class FilterableNotification(
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val timestamp: Long,
    val isOngoing: Boolean
)

data class NotificationFilterRule(
    val id: Long = 0L,
    val packageName: String? = null,
    val keyword: String? = null,
    val autoDismiss: Boolean = false,
    val isEnabled: Boolean = true
)

enum class NotificationBucket {
    INBOX,
    MUTED
}

data class FilterDecision(
    val bucket: NotificationBucket,
    val matchedRule: NotificationFilterRule? = null,
    val shouldAutoDismiss: Boolean = false
)

object NotificationFilterEngine {

    fun evaluate(
        notification: FilterableNotification,
        rules: List<NotificationFilterRule>
    ): FilterDecision {
        val matchedRule = rules.firstOrNull { rule -> matches(notification, rule) }
        if (matchedRule != null) {
            return FilterDecision(
                bucket = NotificationBucket.MUTED,
                matchedRule = matchedRule,
                // Ongoing system notifications cannot be force-canceled by Android; route to MUTED cleanly
                shouldAutoDismiss = matchedRule.autoDismiss && !notification.isOngoing
            )
        }
        return FilterDecision(
            bucket = NotificationBucket.INBOX,
            matchedRule = null,
            shouldAutoDismiss = false
        )
    }

    fun matches(
        notification: FilterableNotification,
        rule: NotificationFilterRule
    ): Boolean {
        if (!rule.isEnabled) return false
        val rulePkg = rule.packageName?.trim()?.takeIf { it.isNotEmpty() }
        val ruleKw = rule.keyword?.trim()?.takeIf { it.isNotEmpty() }

        // A rule with neither package nor keyword is invalid and never matches
        if (rulePkg == null && ruleKw == null) return false

        val pkgMatches = rulePkg == null || notification.packageName.equals(rulePkg, ignoreCase = true)
        if (!pkgMatches) return false

        if (ruleKw == null) return true

        return notification.title.contains(ruleKw, ignoreCase = true) ||
            notification.text.contains(ruleKw, ignoreCase = true)
    }

    fun partition(
        notifications: List<FilterableNotification>,
        rules: List<NotificationFilterRule>
    ): Pair<List<FilterableNotification>, List<FilterableNotification>> {
        val inbox = mutableListOf<FilterableNotification>()
        val muted = mutableListOf<FilterableNotification>()
        for (item in notifications) {
            val decision = evaluate(item, rules)
            if (decision.bucket == NotificationBucket.INBOX) {
                inbox.add(item)
            } else {
                muted.add(item)
            }
        }
        return inbox to muted
    }
}
