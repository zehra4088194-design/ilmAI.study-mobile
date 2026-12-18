# ilmAI.study-mobile · Android 0.3.3

Android Studio project for **ilmai.study**. Package **study.ilmai.mobile**. Java 17 with Kotlin for the LiveKit client, Android 8 and later (API 26+), compile and target API 36. This is a development build. It uses the Study account, data policies and shared token wallet. It ships with purchases and ads off.

## Start on Windows

1. Extract the whole distribution to a writable E: path, for example E:\ilmAI.study-mobile. Open the folder containing settings.gradle in Android Studio. Install Android SDK Platform 36 and Build Tools. The batch script detects an installed JDK 17 or 21. If it cannot find one, it downloads and verifies Temurin JDK 17 under .local-build on E:.
2. Double-click build-study.bat to run checks and create app\build\outputs\apk\debug\app-debug.apk. The packaged ZIP contains the Gradle wrapper and both lesson bundles. The first run may download Gradle, Temurin JDK 17 and Maven dependencies to E:.
3. Gradle caches, downloaded JDK, Android user files and temporary build files stay under .local-build beside the project. Set ANDROID_HOME to an SDK installed on E:, or install Platform 36 at E:\Android\Sdk. The helper also detects E:\Wondershare\Android-studio when it contains platforms\android-36\android.jar. Android Studio has separate IDE and SDK cache settings.
4. The Gradle project is at the repository root. Both 3D lessons are packaged from the local lessons directory by the prepareStudyLessons task. Android Studio and the Windows launcher use the same source. A separate checkout of the website is unnecessary for an Android build.
5. For a future authorized local release, build-signed.bat prompts for a new version code, existing upload keystore path, alias and masked passwords. It builds a release APK and AAB and checks the bundle signature. Confirm the correct upload certificate in Play Console first. Keep key material outside this folder. The script never uploads files or enables live billing or ads.

## Try without an account

Choose **Explore offline** from sign-in. Open Space Exploration or Plants, practise quick maths, read a local PDF, or write your own paper. Save the student copy and teacher key separately before leaving the editor. Manual papers contain only the questions typed on this device. The two interactive lessons render bundled project code in a restricted local WebView. No website session, JavaScript bridge or remote data is exposed to that renderer. The other screens use native Android views.

## Connected features

- Email login, registration, recovery and Google PKCE use the configured Supabase project. Google needs the exact callback study.ilmai.mobile://auth/callback on the redirect allowlist. Confirm email templates and provider configuration in staging. Profiles, credentials and actions can affect real accounts. Use a dedicated test identity.
- Home refreshes the shared balance every second while visible. Requests never overlap. The wallet service can show unavailable if the backend is absent or the wallet is uninitialized. Device time and network latency can delay updates.
- Explore includes smart syllabus tests, saved attempts, adaptive MCQ practice, revision, flashcards, tutor, planner, library downloads, scan, Ask a Teacher, student applications, Age Counter, verified Opportunities, assignments, family links, teacher classrooms and institutional views. Teacher test generation checks role, plan, active syllabus and verified rewards. Changes made in the PDF editor affect exports. Class assignment uses the original approved server test.
- Career Counselor, the avatar customizer and live classrooms have native screens. School administration and the admin panel remain web-based.
- Chat history, personal bookmarks, planner tasks and offline reading are scoped to the account on this device. The tutor route supports independent school and college students with a completed profile. Teacher and university tools have their own routes. Institutional administration, live Quran sessions, live competition entry and some video playback open external pages. Notifications are an in-app inbox.

## Backend and rollout

The draft mobile API adapters live under **backend/** in this repository. Android builds only compile the app module. CI can test the adapters against a disposable checkout of the Study server. A push to this repository does not install anything on the Study website or in Supabase.

- The server integration helper is backend/apply-backend.py. It accepts a clean local Study server checkout and validates its auth helper and destination paths before copying files. For integration testing, run it only on a disposable staging copy and review the changes. Confirm token rejection, role separation, browser sign-in, course access and billing. The database scripts under backend/database/review are separate from automatic migrations. Never run rewards-fixture.sql or rewards-check.sql on live data.
- For an isolated test, match the app's Study and Supabase URLs and publishable key to staging. Service keys and upload secrets must stay out of the app.
- The optional reward service requires a review of study-paper-rewards.sql, the AdMob verification callback at /api/mobile/reward, STUDY_ADMOB_REWARDED_UNIT set to the numeric placement suffix, and STUDY_ADMOB_SSV_ENABLED=true on the server. Free automatic generation stays locked until two distinct accepted receipts are available. Never substitute client callbacks for verified receipts.
- Test builds can opt into sample AdMob units with -PstudyTestAds=true or RevenueCat sandbox with -PstudyTestStore=true and a public STUDY_RC_TEST_KEY starting with test_. Use dedicated test accounts. The free-plan checks and consent gate are enforced separately. Sample ads may not supply signed rewards. Purchases and restore do not locally grant a plan or tokens.
- A production release still requires Play products attached to the Study packages, verified server entitlement and wallet reconciliation, purchase, restore and cancellation tests, and an approved live advertising configuration. Release switches are disabled in source. A signed build alone will not turn them on.

## Checks before release

Run the Native Study Android workflow and inspect the APK, unit test results, lint report and emulator checks. On a physical test phone verify Google login, cancellation, session restart, role changes, disabled topics, class joins and grades, Urdu PDFs, offline reads, one AI debit, wallet changes from Online, deletion with a disposable user and account separation. Check SDK consent, ads, checkout and restore only in a controlled test configuration. Confirm app identity and signing certificate before distribution.

## 0.3.2 refinement

- The native interface uses the existing launcher branding, improved spacing, touch feedback, and a centred readable layout on wide displays. Explore has searchable role-aware modules. Teacher/parent/student shortcuts route to role-appropriate tools; the backend remains authoritative.
- The offline and signed-in manual-paper workspace can save one local draft per account (separate from the offline guest draft). An explicit Start new action replaces that draft after confirmation. Student PDF and answer-key export stay separate. Approved generated papers are still revalidated by the server before export.
- Practice answers are saved when navigating away. The home balance uses a dedicated non-overlapping read worker so slow wallet reads do not queue ahead of user actions.
- Interactive lessons now offer a native reading overview before opening the 3D renderer. If the Android WebView renderer exits or the main document does not load, the app returns to the native lesson instead of exiting. Hardware/graphics compatibility still needs real-device testing.
- Production purchases and ads remain off until actual Google Play products, server-side wallet/entitlement verification and real consent/reward testing are ready.

## 0.3.3 rollout

- Native Career Counselor edits the same career profile as Study web and displays recent plans. Generating a new plan requires confirmation, the metered career endpoint and a valid shared allowance.
- The avatar screen previews the ten current catalog layers. Confirmed purchases use Study coins, separate from AI tokens. Equipping requires the study_equip_avatar function in backend/database/review/study-avatar.sql. Only use the production migration after approval. Never run the disposable fixture or check against a live database.
- The live-class list, session-specific notification links and lobby use the signed-in user's class memberships. Room tokens, chat, hand raises, attendance and teacher controls require the Study mobile API in website PR #19 and a configured LiveKit service with a secure wss:// endpoint. Join is explicit. Camera and microphone default to off. Students cannot start video. Leaving the foreground disconnects the room. The browser fallback uses the concrete session ID and a separate web login.
- Check the updated camera and audio permission disclosures before publishing. Validate one teacher and two enrolled students on separate devices, including mic approval, revocation, background disconnect, reconnection and ending a class. Do not use real student data for QA. Android CI does not connect to production media rooms or spend credits.
- Live advertising and Google Play purchases remain disabled. The app does not turn them on based on a local flag or a client purchase event.
