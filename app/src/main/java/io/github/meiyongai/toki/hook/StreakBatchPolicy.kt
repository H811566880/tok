package io.github.meiyongai.toki.hook

import java.time.LocalDate

/** Pure gate for an explicitly initiated inbox-only streak batch. No host APIs or sending are performed here. */
object StreakBatchPolicy {
    data class Request(
        val inboxMessageList: Boolean,
        val accountId: String?,
        val configuredStickerId: String?,
        val candidates: List<Contact>
    )

    data class Contact(val id: String, val hasExistingStreak: Boolean)
    // Publicly constructible for compatibility; execute must therefore revalidate every plan.
    data class Plan(val accountId: String, val stickerId: String, val recipientIds: List<String>, val date: LocalDate)

    fun plan(request: Request, date: LocalDate): Plan? {
        if (!request.inboxMessageList) return null
        val account = request.accountId?.trim()?.takeIf(String::isNotEmpty) ?: return null
        val sticker = request.configuredStickerId?.trim()?.takeIf(String::isNotEmpty) ?: return null
        val recipients = request.candidates.asSequence()
            .filter { it.hasExistingStreak }
            .map { it.id.trim() }
            .filter(String::isNotEmpty)
            .distinct()
            .toList()
        if (recipients.isEmpty()) return null
        return Plan(account, sticker, recipients, date)
    }

    /** Claim first, then perform effects externally; any interruption is deliberately non-retryable that day. */
    fun execute(plan: Plan, ledger: StreakDailyLedger, send: (String, String) -> Boolean): Result {
        val account = plan.accountId.trim()
        val sticker = plan.stickerId.trim()
        val recipients = plan.recipientIds.asSequence().map(String::trim).filter(String::isNotEmpty).distinct().toList()
        // Reject malformed externally-constructed plans before they can consume a claim.
        if (account.isEmpty() || sticker.isEmpty() || recipients.isEmpty()) return Result.InvalidPlan
        if (!ledger.claim(account, plan.date)) return Result.AlreadyClaimed
        var succeeded = 0
        var failed = 0
        for (recipient in recipients) {
            try {
                if (send(recipient, sticker)) succeeded++ else failed++
            } catch (_: Exception) {
                failed++
            }
        }
        return Result.Completed(succeeded, failed)
    }

    sealed class Result {
        object InvalidPlan : Result()
        object AlreadyClaimed : Result()
        data class Completed(val succeeded: Int, val failed: Int) : Result()
    }
}
