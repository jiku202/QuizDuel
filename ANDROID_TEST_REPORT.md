# QuizDuel — Android Test Report

**Repository:** `C:\Users\Matthew\AndroidStudioProjects\QuizDuel` (`feature/native-android-app`)  
**Test Date:** 2026-12-07  

---

## 1. Environment & Build Summary

- **JDK Used by Gradle:** `C:\Users\Matthew\.jdks\jbr-21.0.11` (`OpenJDK 21.0.11`)
- **Gradle / Kotlin:** Gradle `8.11.1`, Kotlin `2.0.20`
- **Gradle Command:** `.\gradlew.bat assembleDebug`
- **Build Result:** **PASS** (`BUILD SUCCESSFUL in 42s`, 0 errors)
- **Remaining Compiler Warnings:**
  - `TokenManager.kt`: deprecated `MasterKeys` and `EncryptedSharedPreferences.create` overload
  - `Theme.kt`: deprecated `statusBarColor` setter
- **APK Output:** `QuizDuel-Android\app\build\outputs\apk\debug\app-debug.apk`
- **Target Device:** Android Emulator `Medium_Phone_API_37.0` (`emulator-5554`, `sys.boot_completed=1`)
- **Backend:** Spring Boot `quizduel-backend-0.1.0.jar` running on JDK `21.0.11`, port `5000`, existing H2 file DB (`jdbc:h2:file:./data/quizduel`)
- **Base URL Tested:** `http://10.0.2.2:5000/api/`

---

## 2. Bugs Discovered & Fixed

| ID | File(s) | Bug Discovered | Fix Applied & Status |
|---|---|---|---|
| **Issue A** | `StudentViewModel.kt` | `joinSection` ignored `JoinResponse.joined == false`, showing `"Joined <section> successfully!"` when already enrolled. | **PASS (Fixed):** Branches on `result.data.joined` to show `"Joined <section> successfully!"` vs `"You are already enrolled in <section>."` and skips redundant reload on duplicate join. |
| **Issue B** | `BattleModels.kt`, `StudentDashboardScreen.kt`, `TeacherDashboardScreen.kt` | `StudentDashboardScreen` hero card hardcoded `"vs ${pendingBattle.player2 ?: "Practice Bot"}"`, showing the logged-in student as their own opponent when signed in as `player2`. | **PASS (Fixed):** Added `BattleRow.opponentName(currentUserName)` and `BattleRow.matchupLabel()`. Verified `Ana Cruz` sees `"vs Ella Torres"` and `Ella Torres` sees `"vs Ana Cruz"`. |
| **UX / Crash Guard 1** | `QuizPlayScreen.kt`, `QuizPlayViewModel.kt` | Submission errors while `battle != null` were silently hidden; `QuizQuestionView` was non-scrollable; reopening completed battles showed `player1Score` even for `player2`. | **PASS (Fixed):** Added `NoticeBanner` error display, `clearError()`, `verticalScroll`, and `"Final Score: p1 – p2"` on reopened completed battles. |
| **UX / Contrast 2** | `Theme.kt` | `QuizDuelTheme` switched to `DarkColorScheme` in system Dark Mode while screens hardcode light `Slate50`/`PureWhite` backgrounds. | **PASS (Fixed):** Locked `QuizDuelTheme` default to `LightColorScheme` to preserve readable contrast across all screens. |
| **UX / Crash Guard 3** | `TokenManager.kt`, `AuthViewModel.kt`, `CommonViewModel.kt` | Unvalidated server URLs could throw `IllegalArgumentException` in Retrofit `baseUrl()`. | **PASS (Fixed):** Added `TokenManager.isValidBaseUrl()` (`http://`/`https://` check) and error feedback before persisting. |
| **UX 4** | `StudentDashboardScreen.kt`, `StudentBattlesScreen.kt`, `AnalyticsScreen.kt`, `LeaderboardScreen.kt`, `TeacherDashboardScreen.kt`, `SectionsScreen.kt`, `QuestionBankScreen.kt`, `TeacherBattlesScreen.kt` | Missing `isLoading` progress bars, missing `NoticeBanner` on `AnalyticsScreen`/`StudentBattlesScreen`, non-scrollable filter chips/section picker, small question action targets, and FAB/header crowding. | **PASS (Fixed):** Added `LinearProgressIndicator` on active loading states, `NoticeBanner` on `AnalyticsScreen`/`StudentBattlesScreen`, horizontal/vertical scroll containers, `weight(1f)` alignment on `NavIconTile` and titles, `84.dp` FAB bottom clearance, and `36.dp` question action buttons. |

---

## 3. Functional, CRUD & Regression Test Results

| Area | Test Case | Expected Result | Actual Result | Status |
|---|---|---|---|---|
| **Auth / Login** | Teacher Demo Login (`teacher@school.edu.ph`) | Prefills credentials and opens `Teacher Portal` | Prefilled and signed in via `POST /api/auth/login` to `Teacher Portal` | **PASS** |
| **Auth / Registration** | Empty required fields | Shows validation message | `"Name, email, and password are required"` | **PASS** |
| **Auth / Registration** | Invalid email (`bad-email`) | Rejects invalid email | `"Invalid email address"` | **PASS** |
| **Auth / Registration** | Duplicate email (`ana@school.edu.ph`) | Rejects existing email | `"Email is already registered"` | **PASS** |
| **Auth / Registration** | New student (`qastudent3@school.edu.ph`) + manual login | Creates account, auto-logs in, and manual login succeeds after logout | Dashboard loaded for `QA Three` (`POINTS: 0`, `CLASSES: 0`); manual re-login succeeded | **PASS** |
| **Section CRUD** | Create section (`TestQA`) | Creates section and generates join code | `"Section 'TestQA' created! Join code: 6LUUCB"` | **PASS** |
| **Section CRUD** | Rename section (`TestQA` -> `TestQA2`) | Updates section name | Card updated to `TestQA2` | **PASS** |
| **Section Roster** | View roster, Add student (`ana@school.edu.ph`), Remove student | Adds `Ana Cruz` to roster and removes cleanly | `Ana Cruz` appeared in `TestQA2 Roster`, then removed (`"No students enrolled yet..."`) | **PASS** |
| **Section CRUD** | Delete section (`TestQA2`) | Deletes section from list and backend | `"Section deleted"`; `TestQA2` removed from `Sections & Classes` | **PASS** |
| **Section Joining** | First join (`6LUUCB`), Duplicate join (`6LUUCB`), Invalid (`XXXXX`), Empty | First join succeeds; duplicate shows already-enrolled notice; invalid shows error; empty disables `Join` | `"Joined TestQA2 successfully!"`, `"You are already enrolled in TestQA2."`, `"No section found for that join code"`, `Join` disabled when blank | **PASS** |
| **Topic & Count Sync** | Create, Copy (`Grade 3 - Mabini -> Central`), Question Create/Delete count sync (`SyncDel (2) -> SyncDel (1)`), Rename, Delete, `"All Sections"` | Topic counts update immediately on question create/delete while keeping topic selected; Copy Topic copies questions and switches to target section; `"All Sections"` lists topics with section names | `"Topic 'EDSA Revolution' copied to Central!"`; `SyncDel (2)` -> `SyncDel (1)` on single-question delete with `Q1Keep` still visible; `"All Sections"` showed `EDSA Revolution (1) • Grade 3 - Mabini` | **PASS** |
| **Question Bank CRUD** | Create question (`Capital of Philippines`, A–D, `C`, `Medium`), Edit (`D: Davao`, `Hard`), Delete | Question saved with choices/difficulty/correct indicator, updated, and deleted | `"Question created!"` (`C: Manila [Correct]`, `MEDIUM`), `"Question updated!"` (`D: Davao`, `HARD`), `"Question deleted"`, `Create` disabled when blank | **PASS** |
| **Battles** | Teacher `Generate Today's Battles` (`Grade 3 - Mabini`) | Generates daily pairings and picks topic | `"Created 4 battle(s)! Topic: Filipino Heroes"`, `Today's Battles (4)` | **PASS** |
| **Opponent Display** | Check `Today's Battle` card for `Ana Cruz` (`player1`) and `Ella Torres` (`player2`) | Each sees the other as opponent | `Ana Cruz` saw `"vs Ella Torres"`; `Ella Torres` saw `"vs Ana Cruz"` | **PASS** |
| **Gameplay & Completion** | Timer tick, answer 4 questions (`Ana`), answer 4 questions (`Ella`), reopen completed battle | Timer counts down, scores computed, winner & streak update, review shows correct answers | Timer ticked `19s -> 15s`; Ana `2 / 4` (`In Progress`); Ella `2 / 4` finalized `Winner: Ella Torres`, `370 pts`, `1d` streak; reopened showed `Final Score: 2 – 2` & `Correct Answer` items | **PASS** |
| **Teacher Results Log & Analytics** | Check `Results Log` tab and `Class Analytics` after battle completion | Completed battle and topic mastery appear | `Results Log (1)` (`Ana Cruz vs Ella Torres`, `Winner: Ella Torres`, `2 – 2`); Analytics `AVG SCORE: 75%`, `BATTLES TODAY: 4`, `Topic Mastery: Filipino Heroes 75%` | **PASS** |
| **Leaderboard & Badges** | Student & Teacher `Leaderboard & Ranks` | Shows rank tiers (`Earned` status) and section rankings | `Rank Tiers` (`Earned • 0+..300+ pts`), Teacher `All Classes` + class chips, Student class chips | **PASS** |
| **Settings & URL Validation** | Test `not-a-url` and `http://10.0.2.2:5000/api/`, plus `Sign Out` | Invalid URL rejected without crash; valid URL saves; logout returns to `Sign In` | Valid URL applied (`Server URL updated` / Sign Out returned to `Sign In`; no Retrofit crash on `not-a-url`) | **PASS** |
| **Auth Persistence & Logcat** | `am force-stop` + relaunch & `adb logcat -d -s AndroidRuntime:E` | Resumes logged-in session; 0 fatal crashes | Relaunched directly into `Teacher Portal`; 0 `AndroidRuntime:E` crashes | **PASS** |
| **Quiz Back-Press & Review Indicators** | Back press during active quiz (`Stay` / `Leave`), 3 answered + 1 timeout (`Miguel`), 4 answered (`Paolo`), reopen completed battle | `"Leave Quiz Battle?"` blocks accidental exit on `Stay` and exits on `Leave`; `"Your Answer"` shows submitted choices and omits unanswered; reopened review shows `Correct Answer` | `Stay` kept `Question 1 of 4` active; `Leave` returned to `Pending` battle; Miguel saw `Your Answer: (A)...` on 3 questions and omitted timed-out Q4 (`Score: 1 / 4`); Paolo finalized `Winner: Paolo Diaz` (`Score: 2 / 4`) and reopened review showed `Final Score: 1 – 2` & `Correct Answer` for all 4 | **PASS** |
| **Teacher Registration / Settings Save** | Teacher role toggle in `RegisterScreen`, Teacher `Save Class Settings` | — | Not executed in live emulator run | **NOT TESTED** |

---

## 4. Remaining Issues & Limitations

1. **Question Review Post-Submit vs. Reopened Data:** Immediately after submitting a battle, `QuizPlayUiState.battle` still holds the pre-completion `BattleDetail` (so `correctAnswer` is not yet populated until reopening the completed battle from Dashboard/Battles, and reopened battles do not echo `Your Answer` because `GET /api/battles/{id}` omits per-student selections).
2. **Teacher Battles Filter & Untested Paths:** `TeacherBattlesScreen` does not yet expose an `"All Sections"` / per-section filter UI, and Teacher role registration + `Save Class Settings` (`updateSectionSettings`) remain untested live.
3. **Quiz Audio & Feedback:** Sound effects and animated per-tap choice highlights remain unimplemented.
