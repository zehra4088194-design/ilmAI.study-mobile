# ilmAI.study-mobile · Android 0.5.1

Android Studio project for **ilmai.study**. Package **study.ilmai.mobile**. Java 17, Android 8 and later (API 26+), compile and target API 36. This is a development build. It uses the Study account, data policies and shared token wallet. Native AdMob is off. Native Play purchases remain unavailable unless the authenticated server catalog is explicitly enabled and matches the real Play product and regional price.

## Same live website inside Android

The primary Android launcher now opens the actual responsive Study site through a Trusted Web Activity (TWA). No separate implementation can drift from the current web experience: Smart Syllabus, full tests, chapter/adaptive tests, Library file quizzes, question readiness, all roles, plans and admin-configured credits use the real web routes and the same server. Site-owned store banners and the website's ad setting are unchanged. The browser handles Google sign-in, camera/microphone, file downloads and web permissions directly; there is no embedded WebView or credential injection. Browser cookies and the native workspace session are intentionally separate; sign in again if needed for native-only tools.

Use the launcher long-press **Native tools** shortcut, or Android Back after closing Study and choose **Native & offline tools**. Existing native OpenGL/Canvas lessons, local PDF reading, manual paper drafts, files and native screens remain in the same package. Native local drafts are not silently copied into the web account. Native Projects lists all nine space experiments as individual cards, tracked spacecraft and the full 133-mission catalogue separately, then solar system and Plants. AI Tutor, Library and Scan Notes launcher shortcuts open the corresponding real site routes.

**Developer/sideload test:** the debug build opens https://ilmai.study. Until the site associates the APK certificate, the browser may show its address bar (Custom Tab fallback). A phone still needs a compatible browser and an internet connection for online features.

**Signed Google Play preparation:** do not point a Play build at the ordinary website checkout. Create HTTPS for https://app.ilmai.study (or https://play.ilmai.study), route that domain to the same Coolify web service, and set these existing web deployment settings:
- `PLAY_CONSUMPTION_ONLY_HOSTS=app.ilmai.study` (match the chosen host)
- `ANDROID_PACKAGE_NAME=study.ilmai.mobile` (keep the existing package and Play listing)
- `ANDROID_SHA256_CERT_FINGERPRINTS=<public Play App Signing SHA-256 fingerprint>` (comma-separated if also testing a different authorized APK certificate)

Deploy and confirm the exact chosen host serves the association at `/.well-known/assetlinks.json`. The browser will only remove its address bar when that association verifies. Verify the chosen host's authentication redirect allowlist, camera, downloads, payment restrictions, and signed device flow. This is not a new database or paid integration. The signed Windows builder now requires the dedicated origin and public certificate fingerprint and refuses to build if Digital Asset Links or the existing consumption-only API guard are absent. A Play-distributed app must open the dedicated host instead of the checkout-enabled main domain. Keep web digital checkout blocked on the Play host. Native membership uses the fixed study.ilmai.mobile://billing/membership link without any credential or account data; the native user signs in separately, and selects a plan explicitly. The unsigned CI release bundle leaves the online host unconfigured unless `-PstudyPlayOrigin` is supplied.

See the website's `docs/PLAY_STORE_PUBLISHING.md` and `docs/ORACLE_COOLIFY_DEPLOYMENT.md`. Sign with the existing upload key locally; never commit or message its private key or passwords.

## Start on Windows

From a clean existing Git checkout, open CMD inside the folder and run:

```cmd
git switch main
git pull --ff-only origin main
BUILD-SIGNED-AAB.cmd
```

For a fresh checkout, use `git clone https://github.com/zehra4088194-design/ilmAI.study-mobile.git`, change into that folder, then run the same builder. It writes a verified bundle under `SIGNED-AAB` after tests and lint pass. The version code must exceed every previously uploaded Play build. The existing package and upload key remain unchanged.

**One RevenueCat project, two Android applications:** In the chosen shared RevenueCat project keep separate Google Play app entries for `study.ilmai.mobile` and `online.ilmai.app`. Each has its own public Google Play SDK key (`goog_...`); sharing a project and authenticated Supabase UUID does **not** mean sharing the same SDK key. Study always uses the `study_play` offering, while Online uses `online_play`. The existing Study public key is used by default, preserving the current build command. If the Study app entry in the selected project has a different public SDK key, set it locally in CMD before running the same signed builder:

```cmd
set "STUDY_RC_PUBLIC_KEY=goog_REPLACE_WITH_STUDY_ANDROID_PUBLIC_KEY"
BUILD-SIGNED-AAB.cmd
```

Alternatively append `-RevenueCatPublicKey "goog_..."` to the usual signed builder command, including the existing Play certificate, keystore and DPAPI arguments. The value is not printed by the builder. Never enter the Online app key, Test Store key or confidential RevenueCat service/API key here. The override is embedded in the release only (the key is a client-public SDK key); no build/signing credentials or Play upload key are changed. Confirm both app entries belong to the same RevenueCat project in the console, and separately verify matching app IDs/products/webhooks and the live server catalog. No purchase or credit grant is enabled merely by changing the key. Keep project restore behavior and verified server identity requirements; test on a Play license tester without a real charge.

1. Extract the whole distribution to a writable E: path, for example E:\ilmAI.study-mobile. Open the folder containing settings.gradle in Android Studio. Install Android SDK Platform 36 and Build Tools. The batch script detects an installed JDK 17 or 21. If it cannot find one, it downloads and verifies Temurin JDK 17 under .local-build on E:.
2. Double-click build-study.bat to run checks and create app\build\outputs\apk\debug\app-debug.apk. The packaged ZIP contains the Gradle wrapper and both lesson bundles. The first run may download Gradle, Temurin JDK 17 and Maven dependencies to E:.
3. Gradle caches, downloaded JDK, Android user files and temporary build files stay under .local-build beside the project. Set ANDROID_HOME to an SDK installed on E:, or install Platform 36 at E:\Android\Sdk. Android Studio has separate IDE and SDK cache settings.
4. Both 3D lessons use native OpenGL. The app bundles the offline JSON catalog and experiment data. Regenerate them with `node scripts/export-labs.cjs ../ilmAI` after installing the web project dependencies.
5. For a future authorized Play release, build-signed.bat prompts for the dedicated verified Play host, public certificate fingerprint, new version code, existing upload keystore path, alias and masked passwords. It builds a release APK and AAB and checks the bundle signature and its SHA-256 against the public Upload key certificate in Play Console. The separate public App signing key certificate is used for Digital Asset Links. Confirm both certificates first. Keep key material outside this folder. The script never uploads files or enables live billing or ads.

## Try without an account

Open **Native tools** then choose **Explore offline** from sign-in. Open Space Exploration or Plants, race in Redline Rush, practise quick maths, read a local PDF, or write your own paper. Save the student copy and teacher key separately before leaving the editor. Manual papers contain only the questions typed on this device. The two lessons use native OpenGL and Redline Rush uses Android Canvas. All three work without a website session.

## Connected features

- Email login, registration, recovery and Google PKCE use the configured Supabase project. Google needs the exact callback study.ilmai.mobile://auth/callback on the redirect allowlist. Confirm email templates and provider configuration in staging. Profiles, credentials and actions can affect real accounts. Use a dedicated test identity.
- Home refreshes the shared balance every second while visible. Requests never overlap. The wallet service can show unavailable if the backend is absent or the wallet is uninitialized. Device time and network latency can delay updates.
- Explore includes smart syllabus tests, saved attempts, adaptive MCQ practice, revision, flashcards, tutor, planner, library downloads, scan, Ask a Teacher, student applications, Age Counter, verified Opportunities, assignments, family links, teacher classrooms and institutional views. Teacher test generation checks role, plan, active syllabus and verified rewards. Changes made in the PDF editor affect exports. Class assignment uses the original approved server test.
- Career guidance, profile management, linked accounts, two-step verification, LiveKit Quran rooms, and selected admin workflows use native Android screens. Google sign-in, third-party video, mail and external HTTPS resources use their system handlers.
- Chat history, personal bookmarks, planner tasks and offline reading are scoped to the account on this device. The tutor route supports independent school and college students with a completed profile. Teacher and university tools have their own routes. Classroom administration, Quran rooms and competitions have in-app screens. Some videos open in an external player. Notifications are an in-app inbox.

## Backend and rollout

The Android client uses the Study server mobile routes. The copy under **backend/** is a fixture for testing the integration. The live server is built from the ilmAI web repository. The compatibility fixture is pinned to Study web commit `75988747a74f23d8a910fd47d65c1b1756b91cd7`, including the exact current-edition bank, supplemental-source filter and numerical classification. Confirm this commit or its compatible successor is deployed to the dedicated Play host before running connected tests.

- The server integration helper is backend/apply-backend.py. It checks that the mobile adapter files match the server checkout without modifying it. For integration testing, run it only on a disposable staging copy and review the changes. Confirm token rejection, role separation, browser sign-in, course access and billing. The database scripts under backend/database/review are separate from automatic migrations. Never run rewards-fixture.sql or rewards-check.sql on live data.
- For an isolated test, match the app's Study and Supabase URLs and publishable key to staging. Service keys and upload secrets must stay out of the app.
- The optional reward service requires a review of study-paper-rewards.sql, the AdMob verification callback at /api/mobile/reward, STUDY_ADMOB_REWARDED_UNIT set to the numeric placement suffix, and STUDY_ADMOB_SSV_ENABLED=true on the server. Free automatic generation stays locked until two distinct accepted receipts are available. Never substitute client callbacks for verified receipts.
- Test builds can opt into sample AdMob units with -PstudyTestAds=true or RevenueCat sandbox with -PstudyTestStore=true and a public STUDY_RC_TEST_KEY starting with test_. Use dedicated test accounts. The free-plan checks and consent gate are enforced separately. Sample ads may not supply signed rewards. Purchases and restore do not locally grant a plan or tokens.
- Production Google Play membership requires the authenticated server catalog and the dedicated study_play RevenueCat offering. Product/base-plan ID, package, base plan (no unapproved offers), and localized store price must match verified server mappings; no purchase is started on mismatch or absence. Set RevenueCat restoration behavior to keep original identified users before enabling. The SDK uses the exact signed-in Study UUID only after the server gate; successful purchases and restore refresh server membership without granting anything locally. A signed build alone will not enable payments. Verify purchase, renewal, restore, cancellation, refunds, duplicate notifications and account isolation on staging/Play license testers before enabling real billing.

## Checks before release

Run the Native Study Android workflow and inspect the APK, unit test results, lint report and emulator checks. The workflow also verifies a signed bundle with a throwaway CI key; do not distribute that CI-only key or bundle. On a physical test phone verify Google login, cancellation, session restart, role changes, disabled topics, class joins and grades, Urdu PDFs, offline reads, one AI debit, wallet changes from Online, deletion with a disposable user and account separation. Check SDK consent, ads, checkout and restore only in a controlled test configuration. Confirm app identity and signing certificate before distribution.

## 0.4.0 native activities

- The native interface uses the existing launcher branding, improved spacing, touch feedback, and a centred readable layout on wide displays. Explore has searchable role-aware modules. Teacher/parent/student shortcuts route to role-appropriate tools; the backend remains authoritative.
- The offline and signed-in manual-paper workspace can save one local draft per account (separate from the offline guest draft). An explicit Start new action replaces that draft after confirmation. Student PDF and answer-key export stay separate. Approved generated papers are still revalidated by the server before export.
- Practice answers are saved when navigating away. The home balance uses a dedicated non-overlapping read worker so slow wallet reads do not queue ahead of user actions.
- Race modes run on Android Canvas. Plant and space models run on OpenGL ES. Original web archives are retained as source references only.
- Production purchases fail closed until actual Google Play products, approved prices, authenticated server catalog, verified payment/webhook reconciliation and account isolation are ready. Native ads remain off.

## 0.4.1 space search

Home, Explore, Projects and Explore offline open individual experiments and spacecraft directly. Try “voygar 1”, “JWST”, “Space Fabric”, “Milky Way” or “Mars”. The offline atlas uses the web project's 30 November 2026 dataset. Five outbound missions have estimated positions using the project's Sun-centred waypoint interpolation and constant-speed extrapolation. No telemetry service is connected. Regenerate atlas.json with the same export command as the other lab assets.

### Mandatory student profile setup

Deploy Study web with `034_student_early_learning_class.sql` applied first (see web `docs/STUDENT_PROFILE_COMPLETION.md`). Native sign-in checks the same authenticated `/api/mobile/action/profile-completion` GET/POST contract; incomplete students select only missing class/gender. Existing valid details, parent/staff roles, account settings, and offline saved reading remain available. An unavailable web profile check never unlocks online study tools. New native release must follow the compatible backend deployment. The CI fixture is pinned to the exact reviewed web commit for this contract.

### Full textbook and Smart Syllabus practice

Practice & Tests and Teacher Test Paper Studio discover the current server-authorized banks. Full textbook practice is selected by default when the administrator allows the verified full bank; Smart Syllabus remains a separate selectable mode. Full lists only current-edition chapters for the learner's actual class/board (class/board selection is available in Profile Settings). Smart lists approved enabled chapters/topics. Full and Smart selections stay distinct in drafts, results, adaptive practice, guess papers, and teacher generation. The server checks the exact saved question snapshot again on resume/submit; changing the legacy switch or revoking source rows invalidates old Full attempts. Full teacher papers use the same native reward verification and web generator, not a separate bypass. Apply the compatible backend release before distributing the native app; no database migration is added by this feature.
