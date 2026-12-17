# ilmAI.study-mobile

# 0.2 configuration update (not a complete app)

The Study-only RevenueCat public key and AdMob app/banner/rewarded IDs are now stored in app/build.gradle. Account > Monetization setup displays integration readiness. SDK dependencies, live SDK calls, purchase and reward fulfillment are NOT implemented in this archive. No ads or purchases run. RevenueCat connector confirmed Play app appefece4e96f, package study.ilmai.mobile, credentials configured; all five products are Test Store only. Current offering default; entitlements pro, elite, ilm_ai_pro. No production catalog or wallet mapping verified. No server, database, GitHub or Online changes. This archive is a configuration update to the native alpha, not a completed website port.

# ilmAI Study — Native Android source (development alpha)

**Not a production release or a full website port.** This is an independently buildable project layout using native Android Java views; no WebView, Expo, or React Native runtime is needed. The source is based on inspected `zehra4088194-design/ilmAI` main files and read-only metadata of the `ilm AI` Supabase project. Colors and navigation are an approximation of the Study site, not a pixel-identical reproduction. The package ID `study.ilmai.mobile`, launcher icon and version `0.2.0-alpha` are provisional. Confirm them before registering a Play Store app.

## 1. Open and build in Android Studio (Windows)

1. Extract this ZIP into a folder such as `E:\ilmAI-Study-Android`.
2. Install Android Studio with Android SDK Platform 36 and SDK Build Tools. Use Android Studio's embedded JDK 17 or newer compatible JDK. In Settings > Build, Execution, Deployment > Build Tools > Gradle select the embedded JDK.
3. Open the extracted `ilmAI-Study-Android` directory (not `app` and not `backend`). It contains `settings.gradle`.
4. If Android Studio asks for a Gradle distribution, use Gradle 8.13. The wrapper binary is not bundled because the authoring environment had no Gradle installation or network access. To generate it, open PowerShell in this directory with JDK 17+ available on PATH (or set JAVA_HOME to Android Studio's bundled `jbr` directory), then run:

   ```powershell
   powershell.exe -ExecutionPolicy Bypass -File .\bootstrap-gradle.ps1
   ```

   The bootstrap downloads Gradle from its official distribution URL, checks the official SHA-256 value, then generates the wrapper. It requires working internet access. Reopen/sync the Android project after generation.
5. Select an Android emulator (API 26+) or a USB-connected Android phone with developer options enabled. Click Run. Alternatively run `.\gradlew.bat assembleDebug` in PowerShell after wrapper generation. Expected output path: `app/build/outputs/apk/debug/app-debug.apk`.
6. Only after successful tests, use Build > Generate Signed Bundle / APK to produce a release AAB. Keep the signing keystore private. Do not publish this alpha as a finished app.

## 2. Backend and login

- `app/build.gradle` already contains the verified project URL and matching public Supabase publishable key. These are client credentials, not service-role credentials. Do not add server secrets, RevenueCat secret keys or database passwords to the app.
- Email/password login calls the existing Supabase Auth project, then retrieves the authenticated user's profile. Use a dedicated test account, preferably a completed independent student account. There are no database migrations or seed users in this package.
- Google login uses browser-based PKCE. Before testing it, add exactly `study.ilmai.mobile://auth/callback` to the existing Supabase Authentication > URL Configuration > Redirect URLs allowlist, if not already present. Keep the existing web callbacks. The Google provider must remain configured in the same project. For a production release use a verified HTTPS Android App Link rather than the provisional custom scheme, and test interrupted and repeated sign-in. This package has not altered OAuth settings.
- Sign-up and password recovery currently launch the existing website in the external browser. They are not native screens yet. No browser session is embedded or copied into the app.
- Android session storage uses AES-GCM with Android Keystore. The native app sends user access tokens to the two mobile endpoints over HTTPS. It never has a service role key. Read queries use the normal authenticated Data API policies. No existing user is migrated, deleted or granted credits by the package.

## 3. Draft server adapter — required for AI Tutor and wallet

Do not copy these files over the live server directly. The adapter requires review, TypeScript checking and staging tests. The existing website is NOT changed by this ZIP and neither endpoint is deployed by this delivery.

In Git Bash in your existing `ilmAI` clone:

```bash
git switch main
git pull --ff-only
git switch -c review/native-study-android
python /e/ilmAI-Study-Android/backend/apply-backend.py .
git status --short
git diff -- src/lib/supabase/server.ts
npm ci
npm run typecheck
npm run test:gateway
```

Adjust `/e/ilmAI-Study-Android` to the actual extracted path. Review every new file under `src/app/api/mobile/` and `src/lib/supabase/mobile-context.ts`. The installer checks an exact auth-helper anchor, refuses to overwrite new files, and does not commit or deploy anything. The modified `createClient()` only uses the native context when an explicit mobile route has validated a bearer token; otherwise it follows the existing cookie-based path unchanged. The AI endpoint delegates to the current metered AI handler instead of creating a new billing system. The wallet endpoint reads `getCreditBalances` only and intentionally does not call `ensureWallet` (no implicit signup grant). An uninitialized wallet is reported as unavailable.

Before deploying, review the request-local context design, existing middleware, rate limits, role/onboarding checks, stream completion and idempotency/charging behavior. Test in a non-production environment with a separate account. Make sure invalid, expired and foreign tokens return 401; simultaneous requests never cross accounts; ordinary browser auth and existing web AI requests still work; a successful request deducts from the shared wallet exactly once and the response is not cached. The mobile wallet display refreshes on opening the home screen, manually, and every 15 seconds while foregrounded on Home. It is **not** instant realtime sync. No new wallet is created by the balance display. A metered AI request can of course use the test account's existing allowance.

After staging validation, commit only the reviewed server changes to a branch, open a PR, and merge/redeploy the Study service using your normal Coolify workflow. No `ilmai.online` change is required by this draft. The backend is deliberately not pushed or deployed by this package. Do not run database migrations to make this app work.

## 4. Scope and known gaps

| Component | Status in source |
|---|---|
| Native Android shell / navigation, light and dark theme | Written, not device-tested |
| Email login, Google PKCE, session persistence | Written, live end-to-end testing required |
| Existing user profile and subscription tier display | Read-only source, schema checked |
| Subject / chapter / active topic browsing | Read-only source, schema and active-row policies checked |
| Library | Native list, first 100 matching resources, opens HTTPS viewer externally; no full search, pagination, native PDF or offline downloads |
| Notes, flashcards, progress | Read-only listings; no note editing or flashcard review |
| Shared wallet | Draft adapter; foreground polling, not realtime |
| AI Tutor | Draft metered adapter; native conversation, plain text only; not deployed, streaming rendering and persisted chat history not ported |
| Question banks / structured topic-subtopic system / full tests | Not implemented. No legacy questions exposed or enabled |
| Lectures, adaptive practice, MCQ engine, scan and solve, planner, projects, past papers, study buddies, notifications, offline content | Not implemented as native modules |
| Teacher/parent/institution/university workflows and kids dashboard | Not ported; website remains the source of truth |
| Profile editing, account deletion, native registration and password recovery | Not ported (registration/recovery are browser actions) |
| RevenueCat, Play Billing, AdMob | Not implemented or enabled; no web checkout, popups or ad requests. Product mappings, purchase restoration, server verification and audience/consent rules require a separate reviewed integration |
| APK / AAB | Not generated here; requires Android Studio build |

## 5. Verification performed and remaining tests

Performed: GitHub package, dashboard, curriculum, library, authentication, metered chat and wallet source inspection; Supabase project URL / publishable-key match; read-only live schema and SELECT-policy metadata inspection; Java source syntax parsing (JDK compiler parser), XML parse, TypeScript transpilation diagnostics, and backend installer fixture. These are **not** Android compilation, TypeScript integration typechecking, or live API tests. The live profile SELECT policy appears broadly permissive; it was not changed or security-audited in this task. The app selects only the current authenticated profile. Review the server's existing grants and policies separately.

Not run: Gradle compile, emulator, real-device UI, Google sign-in, integration typecheck against the entire Next.js repository, metered AI call, wallet isolation, Play Billing or release signing. The source is a partial development delivery, not verified production software.

Recommended acceptance tests: existing test account email sign-in; Google OAuth cancel/retry; app process restart; sign out only current device; class/board filtering; inactive subject/chapter/topic not shown; missing wallet row does not create one; wallet changes in Study/Online reflected after refresh; role restrictions; offline/error and loading states; accessibility font sizes and keyboard insets; no unauthorized requests or charges; test with both a FREE and paid test account. Then port the missing native modules and run an actual full regression suite before Play Store publication.

## Source references

- https://github.com/zehra4088194-design/ilmAI/blob/main/package.json
- https://github.com/zehra4088194-design/ilmAI/blob/main/src/lib/supabase/server.ts
- https://github.com/zehra4088194-design/ilmAI/blob/main/src/app/api/ai/chat/route.ts
- https://github.com/zehra4088194-design/ilmAI/blob/main/src/lib/wallet/balance.ts
- https://github.com/zehra4088194-design/ilmAI/blob/main/src/lib/wallet/metering-context.ts
- https://github.com/zehra4088194-design/ilmAI/blob/main/src/app/(dashboard)/study/page.tsx
- https://github.com/zehra4088194-design/ilmAI/blob/main/src/app/(dashboard)/library/page.tsx
- https://developer.android.com/build/releases/agp-8-11-0-release-notes
- https://supabase.com/docs/guides/auth/server-side/advanced-guide
