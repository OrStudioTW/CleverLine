# CleverLine Research: Outgoing Read Receipt Interception (已讀不回)

## 1. Executive Summary & Design Scope

The outgoing read receipt blocker provides client-side privacy controls allowing users to read incoming messages in designated 1-on-1 direct chats, group chats, or legacy rooms without transmitting the "Read" (`sendChatChecked`) receipt to LINE servers or remote conversation participants.

Key engineering contracts delivered:
1. **Precise Transport Hooking**: Intercepts exclusively the outgoing read receipt method on `LegacyTalkServiceClientImpl` (`W0` in LINE 26.17.0; `q1` in LINE 26.7.0). This avoids blanket RPC interception or global database tampering.
2. **Safe Coroutine Boundary & Return Type**: The target method has a `void` return type (`V`). Returning `null` in the hook completes cleanly at the bytecode level. Upstream RxJava `Completable` and Kotlin `suspend` callers (such as `MarkAsReadUseCase` and `mainChatReadPointUpdater`) resume normally with `kotlin.Unit` without hanging or exceptions.
3. **Local Unread State Cleanliness**: The local SQLite database updates its read watermark (`ChatDao.f1`) before the transport method is invoked, allowing the user's local interface to clear the red unread badge while remote peers receive no receipt.
4. **Retry Suppression**: Because the transport hook completes normally without throwing an exception, LINE's read manager records the operation as succeeded in its cache and clears pending retry keys in `SharedPreferences`, preventing background synchronization workers from sending receipts later.
5. **Verified Version Profiles**: A `VersionProfile` map validates the running version before installation. Known and verified variants (LINE 26.17.0 and LINE 26.7.0) map to their exact bytecode targets. Unsupported or unverified versions fail closed, reporting `isAvailable() == false`.
6. **Strict Runtime Validation**: Prior to hook installation, reflection verifies that the target method exists, is `public`, is non-`static`, and returns `void.class`.
7. **Privacy-Preserving Diagnostics**: Failure logging outputs only exception class names and never includes error message strings, preventing accidental leakage of chat identifiers or personal data.

---

## 2. Analysis of PrivateLEIN Reference (v10.3.5)

In `work/reference/privatelein-10.3.5/reference.apk` (`io.github.hiro.LEINs`), read receipt suppression was distributed across:
- `io.github.hiro.LEINs.hooks.PreventMarkAsRead`
- `io.github.hiro.LEINs.hooks.PreventMarkAsRead_Setting`
- `io.github.hiro.LEINs.hooks.ReadReceiptBlockState`

### PrivateLEIN Hook Mechanics & Inferred Trade-offs
1. **Application / Activity Level (`MARK_AS_READ_HOOK`)**:
   PrivateLEIN hooked the `run()` method of an obfuscated `Runnable` class detected at runtime via structural field counting (in LINE 15.x this was e.g. `o82.e$d.run()`).
   When blocked:
   ```java
   methodHookParam.setResult((Object) null);
   ```
   - *Inferred Trade-off*: By suppressing the entire runnable, both the local database update (`ChatDao.f1`) and the outgoing RPC were prevented. Inferred consequence: the local conversation retained its red unread badge in the chat list, causing LINE's view model to re-evaluate unread state upon subsequent UI events.
2. **Thrift Transport Level (`REQUEST_HOOK` / `RESPONSE_HOOK`)**:
   PrivateLEIN hooked Thrift client methods on `org.apache.thrift.l` / `org.apache.thrift.o`. When it detected `param.args[0].equals("sendChatChecked")`, it rewrote the argument:
   ```java
   methodHookParam.args[0] = "noop";
   ```
   - *Inferred Trade-off*: The client sent an unmapped RPC named `noop` to the server, inducing an application-level Thrift exception response.
3. **Chat MID Extraction**:
   PrivateLEIN used a recursive reflective traversal (`ReadReceiptBlockState.a`) scanning fields and getters up to depth 4 for the regex pattern `^[ucr][0-9a-fA-F]{20,}$`.
   - *Inferred Trade-off*: Reflective graph traversal introduces runtime overhead compared to reading direct method arguments.

---

## 3. Original Call Hierarchy (LINE 26.17.0 & LINE 26.7.0)

Static analysis of `work/samples/line-26.17.0/base.apk` and `work/samples/line-26.7.0/base.apk` demonstrates a preserved architectural flow:

```
[UI / Presentation Layer]
  - ChatHistoryActivity / ChatHistoryFragment opens chat room
  - ChatTabViewModel (Mark all as read from chat list)
  - Lockscreen / notification listener
       │
       ▼
[UseCase / Domain Layer]
  - MarkAsReadUseCase (Lw91/a; in 26.17; Ls71/a; in 26.7)
  - mainChatReadPointUpdater (Lp62/n; in 26.17; Lo42/n; in 26.7)
       │
       ▼ (bridges RxJava Completable via coroutine bridge)
[Read Manager / Repository]
  - LINE 26.17: Lpi3/e;
  - LINE 26.7:  Lcu2/e;
       │
       ▼
[Core Read Execution: d(long messageId, String chatId, boolean clearNotification)]
  - 1. Clears notification badge (ChatDao.h0)
  - 2. Updates local SQLite watermark & resets unread count (ChatDao.f1)
  - 3. Retrieves request sequence number
  - 4. Calls TalkServiceClient method:
         • LINE 26.17.0: W0(int seq, String chatId, String lastMessageId)
         • LINE 26.7.0:  q1(int seq, String chatId, String lastMessageId)
  - 5. On normal return: marks internal cache as SUCCEEDED and clears SharedPreferences retry key
  - 6. In catch block: marks internal cache as FAILED and writes SharedPreferences retry key
       │
       ▼
[Thrift Service Client: LegacyTalkServiceClientImpl]
  - LINE 26.17.0: W0(...) instantiates LegacyTalkServiceClientImpl$e
  - LINE 26.7.0:  q1(...) instantiates LegacyTalkServiceClientImpl$e
       │
       ▼
[Network Transport Layer]
  - Invokes Thrift transport send with literal string "sendChatChecked"
```

---

## 4. CleverLine Hook Architecture

### Target Specifications Across Verified Versions

| LINE Version | Package / Class | Method | Signature | Modifiers | RPC Literal |
|---|---|---|---|---|---|
| **26.17.0** (261700167) | `jp.naver.line.android.thrift.client.impl.LegacyTalkServiceClientImpl` | `W0` | `[I, Ljava/lang/String;, Ljava/lang/String;] -> V` | `public final` | `"sendChatChecked"` |
| **26.7.0** (260700162) | `jp.naver.line.android.thrift.client.impl.LegacyTalkServiceClientImpl` | `q1` | `[I, Ljava/lang/String;, Ljava/lang/String;] -> V` | `public final` | `"sendChatChecked"` |

### Parameter Mapping
For both versions, method arguments map identically:
- `param.args[0]` (`int`): Client request sequence number.
- `param.args[1]` (`String`): Exact conversation MID (`u...` direct, `c...` group, `r...` legacy room).
- `param.args[2]` (`String`): Last message ID marked as read.

### Hook Interception
When `settings.blocksReadReceipt(chatId)` evaluates to `true`:
```java
param.setResult(null);
```

### Version Resolution & Spoof Resilience
- `resolveProfile` matches the incoming `versionName` against registered `PROFILES`.
- Because certain runtime environments or testing frameworks may modify or spoof `versionCode` (e.g. reporting unexpected long values), profile lookup does not strictly reject mismatched codes if the `versionName` matches. Instead, strict structural reflection checks are enforced:
  1. `Modifier.isPublic(modifiers)`
  2. `!Modifier.isStatic(modifiers)`
  3. `method.getReturnType() == void.class`
- If any check fails or if the version name is unregistered, installation aborts and `isAvailable()` remains `false`.

---

## 5. Local Unread State & Later Receipt Risks

### Local Unread State
- In both LINE 26.17.0 and 26.7.0, the local database update (`ChatDao.f1`) executes before the transport method call.
- Consequently, intercepting the transport method allows the local SQLite database to advance its read pointer and clear the unread badge for the local user.
- The user observes a normal, read conversation interface. Meanwhile, no network packet is dispatched to LINE servers, and remote participants see no read receipt.

### Later Receipt Risks
Suppressing the transport method prevents outgoing receipts during normal reading. Read status may still be revealed under the following circumstances:
1. **Explicit User Reply**: Sending a message transmits a new message with a higher sequence number, indicating to peers that prior messages were seen.
2. **Multi-Device Synchronization**: Opening the conversation on an unhooked secondary client (such as LINE Desktop, iPad, or Wear OS) causes that client to send its native read receipt.
3. **Disabling Protection**: Disabling the toggle for a chat and subsequently viewing new messages triggers the receipt for the latest message.
4. **Data Reset**: Clearing app data or performing a complete re-sync from server operations resets local state to server-side pointers.

---

## 6. Automated Verification Evidence

DEX contracts are validated by `scripts/VerifyReadReceiptDex.java`:
```bash
java -cp "work/tools/jadx-1.5.6/lib/jadx-1.5.6-all.jar;scripts" scripts.VerifyReadReceiptDex      "work/samples/line-26.17.0/base.apk"      "work/samples/line-26.7.0/base.apk"      "work/reference/privatelein-10.3.5/reference.apk"
```

### Verified Assertions (45 / 45 Passed)

Integration also checks that at least one sample was verified and rejects missing or unrecognized APKs. Evidence: `work/analysis/read-receipts/verified-dual-final.txt`.
- **LINE 26.17.0**:
  - `TalkServiceClient` declares `W0(int, String, String) -> void`.
  - `LegacyTalkServiceClientImpl` implements `TalkServiceClient`.
  - Exactly one method matches `(int, String, String) -> void`, confirmed public, non-static, returning void.
  - `TalkServiceClientImpl` inherits `W0` without overriding.
  - `W0` instantiates `LegacyTalkServiceClientImpl$e`.
  - `LegacyTalkServiceClientImpl$e` references `"sendChatChecked"` and calls Thrift transport.
  - Read manager `pi3.e.d` updates local DB before invoking `W0`.
- **LINE 26.7.0**:
  - `TalkServiceClient` declares `q1(int, String, String) -> void`.
  - `LegacyTalkServiceClientImpl` implements `TalkServiceClient`.
  - Exactly one method matches `(int, String, String) -> void`, confirmed public, non-static, returning void.
  - `TalkServiceClientImpl` inherits `q1` without overriding.
  - `q1` instantiates `LegacyTalkServiceClientImpl$e`.
  - `LegacyTalkServiceClientImpl$e` references `"sendChatChecked"` and calls Thrift transport.
  - Read manager `cu2.e.d` calls `TalkServiceClient.q1`.
- **Reference APK**:
  - Verifies presence of PrivateLEIN reference hooks (`PreventMarkAsRead`, `PreventMarkAsRead_Setting`, `ReadReceiptBlockState`).
