package com.quizduel.android.presentation.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.quizduel.android.core.network.NetworkResult
import com.quizduel.android.core.security.TokenManager
import com.quizduel.android.data.model.*
import com.quizduel.android.data.repository.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CommonUiState(
    val isLoading: Boolean = false,
    val leaderboard: List<LeaderboardEntry> = emptyList(),
    val badges: List<BadgeDto> = emptyList(),
    val sections: List<SectionDto> = emptyList(),
    val selectedSectionId: String? = null,
    val user: UserDto? = null,
    val totalPoints: Int = 0,
    val baseUrl: String = "",
    val errorMessage: String? = null,
    val successMessage: String? = null
)

class CommonViewModel(
    private val authRepository: AuthRepository,
    private val sectionRepository: SectionRepository,
    private val insightRepository: InsightRepository,
    private val tokenManager: TokenManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        CommonUiState(
            user = authRepository.getSavedUser(),
            baseUrl = tokenManager.getBaseUrl()
        )
    )
    val uiState: StateFlow<CommonUiState> = _uiState.asStateFlow()

    init {
        loadLeaderboardAndBadges()
    }

    fun loadLeaderboardAndBadges(sectionId: String? = null) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)

            val userRes = authRepository.getMe()
            val currentUser = userRes.getOrNull() ?: authRepository.getSavedUser()

            val secRes = sectionRepository.getSections()
            val secList = secRes.getOrNull() ?: emptyList()

            val effectiveSectionId = if (currentUser?.isStudent == true && sectionId.isNullOrBlank()) {
                secList.firstOrNull()?.id?.toString()
            } else {
                sectionId
            }

            // Students must pass a sectionId to /api/leaderboard; skip call if student has no joined sections yet
            val leadRes = if (currentUser?.isStudent == true && effectiveSectionId.isNullOrBlank()) {
                NetworkResult.Success(emptyList())
            } else {
                insightRepository.getLeaderboard(sectionId = effectiveSectionId)
            }
            val badgeRes = insightRepository.getBadges()

            val errorMsg = when {
                secRes is NetworkResult.Error -> secRes.message
                leadRes is NetworkResult.Error -> leadRes.message
                badgeRes is NetworkResult.Error -> badgeRes.message
                else -> null
            }

            val leaderboardRows = leadRes.getOrNull() ?: emptyList()
            val studentPoints = if (currentUser?.isStudent == true) {
                leaderboardRows.firstOrNull { it.studentId == currentUser.id }?.points ?: (currentUser.totalPoints)
            } else {
                currentUser?.totalPoints ?: 0
            }

            _uiState.value = _uiState.value.copy(
                isLoading = false,
                sections = secList,
                selectedSectionId = effectiveSectionId,
                leaderboard = leaderboardRows,
                badges = badgeRes.getOrNull() ?: emptyList(),
                user = currentUser,
                totalPoints = studentPoints,
                errorMessage = errorMsg
            )
        }
    }

    fun updateSectionSettings(sectionId: Long, battleTime: String, weekend: Boolean) {
        viewModelScope.launch {
            val req = UpdateSectionRequest(battleTime = battleTime, weekendBattles = weekend)
            when (val res = sectionRepository.updateSection(sectionId, req)) {
                is NetworkResult.Success -> {
                    _uiState.value = _uiState.value.copy(successMessage = "Battle settings saved!")
                    loadLeaderboardAndBadges(_uiState.value.selectedSectionId)
                }
                is NetworkResult.Error -> {
                    _uiState.value = _uiState.value.copy(errorMessage = res.message)
                }
                is NetworkResult.Loading -> Unit
            }
        }
    }

    fun updateBaseUrl(newUrl: String) {
        if (tokenManager.setBaseUrl(newUrl)) {
            _uiState.value = _uiState.value.copy(
                baseUrl = tokenManager.getBaseUrl(),
                errorMessage = null,
                successMessage = "Server URL updated"
            )
        } else {
            _uiState.value = _uiState.value.copy(
                successMessage = null,
                errorMessage = "Invalid URL. Use http:// or https:// (e.g. http://10.0.2.2:5000/api/)."
            )
        }
    }

    fun logout() {
        authRepository.logout()
    }

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(errorMessage = null, successMessage = null)
    }

    class Factory(
        private val authRepository: AuthRepository,
        private val sectionRepository: SectionRepository,
        private val insightRepository: InsightRepository,
        private val tokenManager: TokenManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CommonViewModel(authRepository, sectionRepository, insightRepository, tokenManager) as T
        }
    }
}
