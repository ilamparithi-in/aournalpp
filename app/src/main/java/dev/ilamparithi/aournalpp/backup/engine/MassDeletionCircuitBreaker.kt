package dev.ilamparithi.aournalpp.backup.engine

import dev.ilamparithi.aournalpp.backup.model.ServiceConfig

/**
 * Result of evaluating mass-deletion thresholds.
 */
data class CircuitBreakerEvaluation(
    val isTripped: Boolean,
    val candidateDeletionCount: Int,
    val totalRepositoryCount: Int,
    val deletionPercentage: Double,
    val reason: String? = null
)

/**
 * Mass-Deletion Safeguards Evaluator (Circuit Breaker) per Section 6.3.
 * Protects against accidental mass data loss by halting deletion passes
 * exceeding configurable count or percentage thresholds.
 */
class MassDeletionCircuitBreaker {

    fun evaluate(
        serviceConfig: ServiceConfig,
        candidateDeletionCount: Int,
        totalRepositoryCount: Int
    ): CircuitBreakerEvaluation {
        if (candidateDeletionCount <= 0) {
            return CircuitBreakerEvaluation(
                isTripped = false,
                candidateDeletionCount = 0,
                totalRepositoryCount = totalRepositoryCount,
                deletionPercentage = 0.0
            )
        }

        val percentage = if (totalRepositoryCount > 0) {
            (candidateDeletionCount.toDouble() / totalRepositoryCount.toDouble()) * 100.0
        } else {
            100.0
        }

        val countExceeded = candidateDeletionCount > serviceConfig.maxDeletionCount
        val percentageExceeded = percentage > serviceConfig.maxDeletionPercentage.toDouble()

        val isTripped = countExceeded && (totalRepositoryCount < 10 || percentageExceeded)

        val reason = if (isTripped) {
            "Candidate deletions ($candidateDeletionCount files, ${String.format(java.util.Locale.US, "%.1f", percentage)}%) exceed safe limits (max: ${serviceConfig.maxDeletionCount} files or ${serviceConfig.maxDeletionPercentage}%)."
        } else null

        return CircuitBreakerEvaluation(
            isTripped = isTripped,
            candidateDeletionCount = candidateDeletionCount,
            totalRepositoryCount = totalRepositoryCount,
            deletionPercentage = percentage,
            reason = reason
        )
    }
}

