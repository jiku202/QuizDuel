# QuizDuel — Android Test Report

**Repository:** `C:\Users\Matthew\AndroidStudioProjects\QuizDuel` (`feature/native-android-app`)  
**Test Date:** 2026-12-01  

---

## 1. Environment & Build Verification

- **System Default `java -version`:** OpenJDK `25.0.5.1` (Temurin-25.0.5.1+2)
- **`JAVA_HOME` Used by Gradle:** `C:\Users\Matthew\.jdks\jbr-21.0.11` (`OpenJDK 21.0.11`, JetBrains Runtime)
- **Gradle Version:** `8.11.1` (`gradlew.bat --version` confirmed Launcher JVM `21.0.11` and Daemon JVM `C:\Users\Matthew\.jdks\jbr-21.0.11`)
- **Gradle Build Command:** `.\gradlew.bat assembleDebug`
- **Build Result:** **PASS** (`BUILD SUCCESSFUL in 28s`; 0 errors, 0 deprecated Material icon warnings after AutoMirrored icon updates)
- **Emulator Used:** `Medium_Phone_API_37.0` (`emulator-5554`, Android boot completed)
- **Backend Server:** Spring Boot `quizduel-backend-0.1.0.jar` running on JDK 21 (`C:\Users\Matthew\.jdks\jbr-21.0.11\bin\java.exe`), port `5000`, H2 file database (`jdbc:h2:file:./data/quizduel`)
- **Android Base URL:** `http://10.0.2.2:5000/api/`

---

## 2. Changes Applied & Verified

1. **`NavGraph.kt`** (`QuizDuel-Android/app/src/main/java/com/quizduel/android/core/navigation/NavGraph.kt`): Added `authViewModel.logout()` inside `Settings` `onLogout` callback so signing out clears in-memory `AuthViewModel` state in addition to `TokenManager` (prevents `LoginScreen` from immediately redirecting back to the dashboard).
2. **`SettingsScreen.kt`** (`QuizDuel-Android/app/src/main/java/com/quizduel/android/presentation/common/SettingsScreen.kt`): Replaced deprecated `Icons.Default.Logout` with `Icons.AutoMirrored.Filled.Logout`.
3. **`QuestionBankScreen.kt`** (`QuizDuel-Android/app/src/main/java/com/quizduel/android/presentation/teacher/QuestionBankScreen.kt`): Replaced deprecated `Icons.Default.HelpOutline` with `Icons.AutoMirrored.Filled.HelpOutline`.
4. **`TeacherDashboardScreen.kt`** (`QuizDuel-Android/app/src/main/java/com/quizduel/android/presentation/teacher/TeacherDashboardScreen.kt`): Replaced deprecated `Icons.Default.TrendingUp` with `Icons.AutoMirrored.Filled.TrendingUp`.

---

## 3. Functional & Regression Test Results

| Test Case | Result | Observed Output / Evidence |
|---|---|---|
| **Backend Connection & Unauthenticated Guard** | **PASS** | `GET http://localhost:5000/api/badges` returned HTTP `401 Unauthorized`; app connected cleanly via `http://10.0.2.2:5000/api/`. |
| **Teacher Demo Login** (`teacher@school.edu.ph`) | **PASS** | Tapped `Teacher Demo` (prefilled credentials), tapped `Sign In` -> authenticated and navigated to `Teacher Portal` (`STUDENTS: 8`, `SECTIONS: 1`). |
| **Login Error State** (invalid credentials) | **PASS** | Submitted `wrong@school.edu.ph` with invalid password -> displayed error banner `"Incorrect email or password"`. |
| **Teacher Settings Navigation** | **PASS** | Tapped `Settings` icon in Teacher Dashboard toolbar -> opened `Settings & Profile` showing `TEACHER`, `Mrs. Santos`, `Class Battle Settings`, `Backend Server Connection`, `Sign Out`. |
| **Teacher Section Creation & Validation** | **PASS** | `Create` button remained disabled while Section Name was blank; entered name and created `Grade 3 - Final` -> banner `"Section 'Grade 3 - Final' created! Join code: TQJ53T"`; Teacher Dashboard `SECTIONS` count updated to `2`. |
| **Auth Session Persistence** | **PASS** | Executed `adb shell am force-stop com.quizduel.android` and relaunched `MainActivity` -> resumed directly into `Teacher Portal` without re-login. |
| **Teacher Sign Out -> Student Demo Login** | **PASS** | Tapped `Sign Out` -> returned cleanly to `Sign In`; tapped `Student Demo` (`ana@school.edu.ph`) -> `Sign In` opened Student Dashboard (`Ana Cruz`, `POINTS: 480`, `CLASSES: 1`). |
| **Student Empty Join Code Validation** | **PASS** | Opened `Join a Class` dialog with blank input -> `Join` button was disabled (`enabled=false`). |
| **Student Invalid Join Code** (`XXXXX`) | **PASS** | Submitted `XXXXX` -> error banner `"No section found for that join code"`; `CLASSES` remained `1`. |
| **Student Valid Join Code** (`TQJ53T`) | **PASS** | Submitted `TQJ53T` -> success banner `"Joined Grade 3 - Final successfully!"`; `CLASSES` updated to `2`; `Grade 3 - Final` (`CODE: TQJ53T`) appeared under `My Enrolled Classes`. |
| **Student Duplicate Join Code** (`TQJ53T`) | **PASS** | Re-submitted `TQJ53T` -> handled gracefully without error or duplicate card (`CLASSES` remained `2`). *(Note: UI still displayed `"Joined Grade 3 - Final successfully!"` rather than distinguishing `joined=false`.)* |
| **Teacher Section Roster Verification** | **PASS** | Signed back in as Teacher -> opened `Sections & Classes` -> `Grade 3 - Final` showed `1 Students`; `View Roster / Students` showed `Ana Cruz` (`ana@school.edu.ph`). |
| **Teacher Question Bank Screen** | **PASS** | Opened `Questions` -> rendered `Grade 3 - Mabini`, topics `EDSA Revolution (2)`, `Filipino Heroes (4)`, `National Symbols (3)`, and question list with Edit/Delete controls. |
| **Teacher Battles Generation** | **PASS** | Opened `Battles` -> `Generate Today's Battles` for `Grade 3 - Mabini` -> banner `"Created 4 battle(s)! Topic: Filipino Heroes"` and `Today's Battles (4)`. |
| **Teacher Analytics Screen** | **PASS** | Opened `Analytics` -> displayed `AVG SCORE`, `BATTLES TODAY`, `ACTIVE`, and `Topic Mastery`. |
| **Leaderboard & Badges (Teacher + Student)** | **PASS** | Opened `Ranks` (Teacher) and `Leaderboard` (Student) -> displayed Rank Tiers (`Newcomer`, `Rookie Scholar`, `Bayani Badge`, `History Buff` with `Earned` states) and ranked students (`Ana Cruz 480 pts`, `Miguel Reyes 420 pts`). |
| **Student Battles & Quiz Gameplay** | **PASS** | Opened `Play Battle Now` for `Filipino Heroes` -> answered 4 questions -> displayed `Battle Complete!`, `Score: 3 / 4`, and `Question Review`; returning to Dashboard updated battle badge to `In Progress`. |
| **Student Settings & Apply URL** | **PASS** | Opened Student Settings -> verified `Class Points: 480`, tapped `Apply URL` on `http://10.0.2.2:5000/api/` -> banner `"Server URL updated"`; signed out cleanly. |
| **User Registration Flow** | **NOT TESTED** | Implemented in `RegisterScreen.kt` / `AuthViewModel.kt`, not executed in this test pass. |
| **Question/Topic/Section Edit & Delete Mutations** | **NOT TESTED** | UI dialogs and ViewModel calls are present; only read/create/roster flows were exercised live. |

---

## 4. Known Issues & Remaining Items

1. **Duplicate Join Message UX:** `StudentViewModel.joinSection` displays `"Joined <section> successfully!"` even when `JoinResponse.joined` is `false` (duplicate join).
2. **Hero Card Opponent Label:** On `StudentDashboardScreen`, when the logged-in student is `player2`, the featured `TODAY'S BATTLE` card displays `vs <player2>` instead of `vs <player1>`.
3. **Registration & Edit/Delete CRUD Live Passes:** `RegisterScreen` and edit/delete flows for Sections, Topics, and Questions remain to be executed end-to-end on the emulator.
