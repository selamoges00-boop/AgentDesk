# QuickPanel-debug.apk — static inspection notes

## Artifact
- Input: `QuickPanel-debug.apk`
- Size: approximately 22.66 MB (reported by initial file listing)
- SHA-256: `7d1b00bfa20db1dd2a5f23266309b316a80c993bb62585684cc903a6a157cb9e`
- APK contains seven DEX files (`classes.dex` through `classes7.dex`, with `classes4.dex` also present).
- Native libraries include AndroidX graphics path and DataStore shared counter variants for ARM/ARM64/x86/x86_64.

## Technology indicators
- Kotlin / Jetpack Compose UI
- Ktor and OkHttp networking libraries
- Firebase libraries
- Room and DataStore-related symbols

## App-specific code symbols observed
- `MainActivity`, `AccountsScreenKt`, `DepositOverlayKt`, `WithdrawOverlayKt`, `LicenseScreenKt`
- `ApiClient`, `SessionManager`, `CredentialsManager`, `AccountManager`
- `ApprovalManager`, `LicenseGuard`, `FloatingService`
- Data models include `Account`, `AgentCredentials`, `PlayerInfo`, `WithdrawRequestInfo`, `DepositState`, `WithdrawState`, and `LicenseStatus`.

## Feature indicators found in code symbols and strings
- Login and token refresh
- Agent account management and account selection
- Dashboard
- Player lookup / player information
- Deposit workflow
- Withdrawal workflow, including withdrawal freeze-related code
- License / approval status checks
- Floating overlay service

## Remote-service indicator
The APK contains URL strings for a service hosted at `admin-api.agt-digi.com`, including account login/refresh and player/wallet-related routes. This report intentionally does not provide a recipe for invoking the service. The APK alone does not establish that the user is authorized to access it, and it does not include the server-side implementation or database.

## Limitations
This is a static inventory based on archive contents and DEX string/class-symbol inspection. It is not a complete decompilation, runtime test, security audit, or recovery of the original source project. Obfuscated/compiled bytecode does not become the original source merely by extracting it. Backend code, database contents, signing keys, and private service credentials cannot be recovered from this APK unless separately embedded (and embedded secrets should be treated as compromised).

## Ownership note
Possession of an APK does not by itself transfer copyright, trademarks, backend/API access rights, or permission to copy proprietary implementation. AgentDesk is a new, independent starter intended to be extended with original code and services the developer is authorized to use.
