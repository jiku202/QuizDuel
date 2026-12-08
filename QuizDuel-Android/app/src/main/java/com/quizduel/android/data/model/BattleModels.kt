package com.quizduel.android.data.model

data class GenerateRequest(
    val sectionId: Long,
    val battleTime: String? = null,
    val weekendBattles: Boolean? = null
)

data class GenerateResult(
    val created: Int,
    val alreadyExisted: Boolean,
    val date: String,
    val topic: String? = null
)

data class AnswerItem(
    val questionId: Long,
    val selected: String?,
    val timeTaken: Double = 0.0
)

data class SubmitAnswersRequest(
    val answers: List<AnswerItem>
)

data class BattleRow(
    val id: Long,
    val sectionId: Long,
    val date: String,
    val topic: String? = null,
    val status: String,
    val statusLabel: String? = null,
    val result: String? = null,
    val player1Score: Int = 0,
    val player2Score: Int = 0,
    val player1: String? = null,
    val player2: String? = null,
    val winner: String? = null,
    val battleTime: String? = null,
    val round: Int = 0,
    val setId: Long? = null,
    val setName: String? = null,
    val seriesId: Long? = null,
    val seriesStatus: String? = null,
    val repeatDays: List<String>? = null
) {
    val isPending: Boolean get() = "pending".equals(status, ignoreCase = true)
    val isInProgress: Boolean get() = "in_progress".equals(status, ignoreCase = true)
    val isCompleted: Boolean get() = "completed".equals(status, ignoreCase = true)
    val isPaused: Boolean get() = "paused".equals(seriesStatus, ignoreCase = true)
    val isFinalized: Boolean get() = "finalized".equals(seriesStatus, ignoreCase = true)

    fun opponentName(currentUserName: String?): String {
        val me = currentUserName?.trim()
        val p1 = player1?.trim()?.takeIf { it.isNotBlank() }
        val p2 = player2?.trim()?.takeIf { it.isNotBlank() }
        val p1IsMe = !me.isNullOrBlank() && p1 != null && p1.equals(me, ignoreCase = true)
        val p2IsMe = !me.isNullOrBlank() && p2 != null && p2.equals(me, ignoreCase = true)
        return when {
            p2IsMe && !p1IsMe -> p1 ?: "Opponent"
            p1IsMe && !p2IsMe -> p2 ?: "Practice Bot"
            p2 != null && !p2IsMe -> p2
            p1 != null && !p1IsMe -> p1
            else -> "Practice Bot"
        }
    }

    fun matchupLabel(): String {
        val p1 = player1?.trim()?.takeIf { it.isNotBlank() } ?: "Player 1"
        val p2 = player2?.trim()?.takeIf { it.isNotBlank() } ?: "Practice Bot"
        return "$p1 vs $p2"
    }
}

data class BattleQuestion(
    val id: Long,
    val text: String,
    val choices: Map<String, String>,
    val correctAnswer: String? = null
)

data class BattleDetail(
    val id: Long,
    val sectionId: Long,
    val date: String,
    val topic: String? = null,
    val status: String,
    val statusLabel: String? = null,
    val result: String? = null,
    val player1Score: Int = 0,
    val player2Score: Int = 0,
    val player1: String? = null,
    val player2: String? = null,
    val winner: String? = null,
    val name: String? = null,
    val seriesStatus: String? = null,
    val paused: Boolean = false,
    val questions: List<BattleQuestion> = emptyList()
) {
    val isPending: Boolean get() = "pending".equals(status, ignoreCase = true)
    val isInProgress: Boolean get() = "in_progress".equals(status, ignoreCase = true)
    val isCompleted: Boolean get() = "completed".equals(status, ignoreCase = true)

    fun opponentName(currentUserName: String?): String {
        val me = currentUserName?.trim()
        val p1 = player1?.trim()?.takeIf { it.isNotBlank() }
        val p2 = player2?.trim()?.takeIf { it.isNotBlank() }
        val p1IsMe = !me.isNullOrBlank() && p1 != null && p1.equals(me, ignoreCase = true)
        val p2IsMe = !me.isNullOrBlank() && p2 != null && p2.equals(me, ignoreCase = true)
        return when {
            p2IsMe && !p1IsMe -> p1 ?: "Opponent"
            p1IsMe && !p2IsMe -> p2 ?: "Practice Bot"
            p2 != null && !p2IsMe -> p2
            p1 != null && !p1IsMe -> p1
            else -> "Practice Bot"
        }
    }

    fun matchupLabel(): String {
        val p1 = player1?.trim()?.takeIf { it.isNotBlank() } ?: "Player 1"
        val p2 = player2?.trim()?.takeIf { it.isNotBlank() } ?: "Practice Bot"
        return "$p1 vs $p2"
    }
}

data class SubmitResponse(
    val score: Int,
    val total: Int,
    val battle: BattleRow
)

/** A repeating battle schedule, as returned by GET battles/me/upcoming. */
data class BattleSeries(
    val id: Long,
    val sectionId: Long,
    val sectionName: String? = null,
    val name: String? = null,
    val battleTime: String? = null,
    val topic: String? = null,
    val repeatDays: List<String> = emptyList(),
    val status: String = "active",
    val nextDate: String? = null,
    val lastRunDate: String? = null
) {
    val isActive: Boolean get() = "active".equals(status, ignoreCase = true)
    val isPaused: Boolean get() = "paused".equals(status, ignoreCase = true)
    val isFinalized: Boolean get() = "finalized".equals(status, ignoreCase = true)
}
