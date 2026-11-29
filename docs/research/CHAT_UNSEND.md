0.3.1沿用本文的回收歸屬與同步profile；成功阻擋後另保存本機識別雜湊供[回收標記](RECALL_MARKER.md)使用，不改LINE訊息表。

# LINE Inbound Message Recall (Anti-Unsend) Research & Implementation

## 1. Executive Summary & Objective

In instant messaging platforms such as LINE, participants can recall (unsend, 收回) previously sent messages. When this occurs, the LINE server broadcasts a sync operation of type `NOTIFIED_DESTROY_MESSAGE` to all participants. Upon receiving this operation, client devices delete the message from the local database (`chat_history`) and remove it from the active chat UI.

The goal of **Task B (Anti-Unsend / UnsendBlocker)** is to allow the local user to retain received messages after another participant unsends them, controlled per-conversation via `ChatPrivacySettings.preventsUnsend(chatId)`.

Key architectural principles:
1. **Universal Preservation of User's Own Recall Across Devices**: If the current user chooses to unsend their own message—whether on this Android phone, desktop PC, tablet, or web client, and whether in a 1-on-1 direct chat, group chat (`c...`), or multi-person room (`r...`)—that action must proceed normally. The anti-unsend feature only protects against recalls sent by other participants.
2. **Preserve Sync Pipeline & Revision Cursor**:
   - `Operation.a` (`long`) is the global sync revision cursor. It is persisted to the local database upon operation completion.
   - `Operation.d` (`int`) is the request sequence number (`reqSeq`) used for client-initiated sync sequence acknowledgement.
   - Intercepting at the receive handler and returning `Success(shouldNotifyListener = false)` allows the outer pipeline to update the revision cursor `Operation.a` and proceed with all subsequent batch operations without interruption, while suppressing local message destruction and UI listener notification.
3. **Per-Conversation Scope & Early Exit**: Recall suppression applies strictly to chats selected by the user. If unsend protection is disabled for a chat (or master module disabled), recalls are processed normally. Early exit gates skip database queries when the target chat is not selected.
4. **Strict Fail-Open Ownership Gate**: Suppression is only applied when the message exists in the local `chat_history`, has a valid `from_mid`, matches the operation chat MID if both are valid, and belongs to another participant. Any missing rows, corrupted data, or unknown ownership fail open to standard recall.
5. **Zero Content/ID Exfiltration**: No chat database dumps or snapshots are taken, and no message text, message IDs, or error message strings are logged.
6. **Exact Bytecode Verification & Fail-Closed Guard**: Hook targets are verified against actual DEX bytecode from official LINE APK samples (LINE 26.17.0 and LINE 26.7.0). Unsupported versions fail closed cleanly, returning `isAvailable() == false`.

---

## 2. Reference Implementation Analysis (PrivateLEIN 10.3.5)

In PrivateLEIN 10.3.5, three hook classes dealt with unsend handling:
1. `io.github.hiro.LEINs.hooks.PreventUnsendMessage`:
   - Outgoing tracker: Hooked Thrift client request method (`Constants.REQUEST_HOOK`) for `"unsendMessage"`. It parsed the message ID from the Thrift request parameters using regex (`messageId:(\\d+)`) and added it to a set `PreventUnsendMessage.a` of user-initiated unsends.
   - Inbound sync interceptor: Hooked the receive operation handler method (e.g. `uq8.z0.b` on 26.16.0). When `NOTIFIED_DESTROY_MESSAGE` was received, if the message ID was NOT in the user's set `a`, it returned a synthetic success instance (`tq8.a$a$c` with `Boolean.FALSE`).
   - Limitations of reference approach: The local Thrift hook only tracked recalls initiated on the same phone. Recalls initiated by the user from secondary devices (PC, iPad) or in group chats were misidentified as peer recalls and blocked. Furthermore, regex parsing of Thrift argument strings was fragile.
2. `io.github.hiro.LEINs.hooks.unsend`:
   - Maintained a secondary copy of unsent messages marked with `parameter = 'LEINsUnsend'` and provided context menu restoration.
3. `io.github.hiro.LEINs.hooks.UnsentRec`:
   - Injected visual badges, labels, and timestamps indicating that a message had been unsent by the sender.

---

## 3. Inbound Recall Pipeline & Synchronization Semantics

Tracing the inbound sync stream in both official APK baselines revealed an identical, highly structured Kotlin coroutine pipeline:

```
Server Sync Stream (Operations batch)
       │
       ▼
Pipeline Processor (ks8.t1.c on 26.17 / ug8.i1.b on 26.7)
  ├── 1. Validates revision: op.a > revisionStore.b() (checks against current revision)
  ├── 2. Dispatches to operation runner: ks8.t1.b on 26.17 / ug8.i1.a on 26.7
  │        │
  │        ▼
  │      Receive Operation Handler (ls8.z0.b on 26.17 / vg8.z0.b on 26.7)
  │        ├── Args: (param0, Operation, Continuation)
  │        └── Returns: ks8.a.AbstractC4321a.c(boolean shouldNotifyListener)
  │                     [ug8.a.AbstractC4321a.c on 26.7]
  │              │
  │              ├── Normal LINE Execution:
  │              │     Queries talk processor (mm8.e0 on 26.17 / xa8.k0 on 26.7)
  │              │     Deletes local record / updates status in chat_history
  │              │     Returns Success(true)
  │              │
  │              └── CleverLine Intercepted Execution:
  │                    Early gate: check isEnabled() & isUnsendBlocked(opChatId)
  │                    Queries chat_history for chat_id & from_mid
  │                    Resolves currentMid from talk processor (ca0.d0 on 26.17 / g30.f0 on 26.7)
  │                    Evaluates UnsendPolicy.incomingChat(opChatId, dbChatId, fromMid, currentMid)
  │                    If null: return (normal recall proceeds, e.g. user's own recall or unknown ownership)
  │                    If valid target chat & settings.preventsUnsend:
  │                        param.setResult(Success(shouldNotifyListener = false))
  │
  ├── 3. Evaluates Handler Result:
  │        ├── If shouldNotifyListener == true:
  │        │     Enqueues op into UI listener queue (c0.f224358c.add(op) on 26.17 / y.c.add(op) on 26.7)
  │        │     Notifies chat UI observers (wd8.d$a on 26.17 / y18.d$a on 26.7) to mark unsend
  │        └── If shouldNotifyListener == false (CleverLine):
  │              Bypasses UI listener queue entirely (message stays visible in chat UI)
  │
  ├── 4. Acknowledges reqSeq: ks8.r.f(op.d) on 26.17 / ug8.n.g(op.d) on 26.7
  │
  └── 5. Advances Revision Cursor:
           revisionStore.c(db, op.a, false) persists new global revision cursor
           Pipeline cleanly processes subsequent operations in batch
```

### Revision Cursor (`Operation.a`) vs Request Sequence (`Operation.d`):
Detailed decompilation of `ks8.t1` (LINE 26.17.0) and `ug8.i1` (LINE 26.7.0) proves the exact operational roles of `Operation.a` and `Operation.d`:

#### A. Outer Pipeline Execution (`ks8.t1.c` on 26.17.0 / `ug8.i1.b` on 26.7.0)
```java
// LINE 26.17.0 ks8.t1.c
public final Object c(t0 t0Var, ee eeVar, uu8.c cVar) {
    ...
    hs8.a aVar = this.f224657b; // revision store
    if (i69 == 0) {
        nu8.r.b(obj);
        // Validates that operation revision is strictly greater than local revision cursor
        if (eeVar.f241643a <= aVar.b()) {
            m0Var.a(eeVar.f241643a, m0.a.INVALID_OPERATION);
            return nu8.i0.f270910a;
        }
        w1Var.f224709a = t0Var;
        w1Var.f224710b = eeVar;
        w1Var.f224713e = 1;
        // Dispatches to runner method b(...)
        if (b(t0Var, eeVar, w1Var) == obj2) {
            return obj2;
        }
    } ...
    long j69 = eeVar.f241643a; // Operation.a (long revision cursor)
    try {
        jr8.b bVar = t0Var.f224655b;
        if (bVar != null) {
            bVar.a();
        }
        // Persists the new global revision cursor to SQLite database
        aVar.c(this.f224658c, j69, false);
    } catch (Throwable unused) {
        m0Var.a(j69, m0.a.SAVE_REVISION_ERROR);
    }
    return nu8.i0.f270910a;
}
```

#### B. Operation Dispatch & Acknowledgement (`ks8.t1.b` on 26.17.0 / `ug8.i1.a` on 26.7.0)
```java
// LINE 26.17.0 ks8.t1.b
// Executes operation handler d(...), returning bVar (Success result)
...
bVar = (b) objE;
i42 = eeVar.f241646d; // Operation.d (int reqSeq)
...
// Acknowledges request sequence number via ks8.r.f(reqSeq)
if (a(aVar, i42, v1Var) != obj) {
    bVar2 = bVar;
}
...
// Only if shouldNotifyListener is true does it enqueue into the UI notification queue:
if ((bVar2 instanceof b.C4327b) && ((b.C4327b) bVar2).f224668a) {
    eeVar.getClass();
    c0Var = this.f224656a;
    c0Var.f224358c.add(eeVar); // Enqueued for in-chat UI observers
    ...
}
return nu8.i0.f270910a; // Returns Unit to caller c(...)
```

- **`Operation.a` (`long`)**: The monotonically increasing global revision cursor of the sync stream. When an operation handler succeeds (including when returning `Success(false)`), the outer pipeline advances this cursor via `hs8.a.c(db, op.a, false)` (on 26.17) / `sg8.a.c(db, op.a, false)` (on 26.7).
- **`Operation.d` (`int`)**: The request sequence number (`reqSeq`). Used for request-sequence acknowledgement to the server or local client bookkeeping via `ks8.r.f(d)` (26.17) / `ug8.n.g(d)` (26.7).
- **Subsequent Operations**: Because `Success(false)` is a native success subtype (`AbstractC4321a.c`), the coroutine pipeline completes normally without throwing or cancelling, ensuring all subsequent operations in the network batch execute cleanly.

---

## 4. Current User Ownership Resolution Across Devices & Groups

To universally preserve the user's ability to unsend their own messages without relying on fragile local RPC interceptors:
1. **Talk Processor MID Provider**:
   - In LINE 26.17.0: Handler `ls8.z0` holds field `c` of type `mm8.e0`. `mm8.e0` holds field `B` of interface type `ca0.d0`. Interface `ca0.d0` declares `getMid() -> String`. Implementation `ca0.f0.getMid()` accesses the authenticated user credential repository.
   - In LINE 26.7.0: Handler `vg8.z0` holds field `c` of type `xa8.k0`. `xa8.k0` holds field `D` of interface type `g30.f0`. Interface `g30.f0` declares `getMid() -> String`. Implementation `g30.h0.getMid()` accesses the authenticated user credential repository.
   - Calling `getMid()` on this provider directly returns the authenticated user's MID (`u[0-9a-f]{32}`).
2. **Database Sender MID (`from_mid`)**:
   - When a message is originally received or sent, `chat_history` records the author in the `from_mid` column.
   - For messages authored by the current user (sent from this phone, PC, tablet, or web client): `from_mid == currentMid`.
   - For messages authored by others: `from_mid != currentMid`.
3. **Pure Policy Gate (`UnsendPolicy.incomingChat`)**:
   - `UnsendPolicy.incomingChat(operationChatId, storedChatId, senderMid, currentUserMid)` enforces:
     - `storedChatId` must be a valid supported chat MID (`[ucr][0-9a-f]{32}`).
     - Both `senderMid` and `currentUserMid` must be valid user MIDs (`u[0-9a-f]{32}`).
     - `!senderMid.equals(currentUserMid)` (user's own message recall is never intercepted, regardless of device).
     - If `operationChatId` is a valid MID, it must match `storedChatId`.
     - Returns `storedChatId` if all checks pass; otherwise returns `null` (fails open to normal recall).

---

## 5. Bytecode Contract Mapping

The exact classes, methods, and field descriptors verified across both official APK baselines:

| Contract Component | LINE 26.17.0 (`base.apk`) | LINE 26.7.0 (`base.apk`) |
|---|---|---|
| **APK Version Name** | `26.17.0` | `26.7.0` |
| **APK Version Code** | `261700167` | `260700162` |
| **Handler Class** | `ls8.z0` | `vg8.z0` |
| **Handler Base Class** | `ks8.a` | `ug8.a` |
| **Handler Hook Method** | `b(Lks8/t0;Llu8/ee;Lkotlin/coroutines/Continuation;)Ljava/lang/Object;` | `b(Lug8/q0;Lsi8/zd;Lkotlin/coroutines/Continuation;)Ljava/lang/Object;` |
| **Success Result Class** | `ks8.a$a$c` (extends `ks8.a$a`) | `ug8.a$a$c` (extends `ug8.a$a`) |
| **Success Constructor** | `<init>(Z)V` (`boolean shouldNotifyListener`) | `<init>(Z)V` (`boolean shouldNotifyListener`) |
| **Operation Entity** | `lu8.ee` | `si8.zd` |
| **OpType Enum** | `lu8.de` (`NOTIFIED_DESTROY_MESSAGE`) | `si8.yd` (`NOTIFIED_DESTROY_MESSAGE`) |
| **Operation `opType` Field** | `c` (`Llu8/de;`) | `c` (`Lsi8/yd;`) |
| **Operation `chatId` Field** | `g` (`Ljava/lang/String;` - param1) | `g` (`Ljava/lang/String;` - param1) |
| **Operation `serverId` Field** | `h` (`Ljava/lang/String;` - param2) | `h` (`Ljava/lang/String;` - param2) |
| **Operation `revision` Field** | `a` (`J` - long global revision cursor) | `a` (`J` - long global revision cursor) |
| **Operation `reqSeq` Field** | `d` (`I` - int request sequence number) | `d` (`I` - int request sequence number) |
| **Handler Talk Field** | `c` (`Lmm8/e0;`) | `c` (`Lxa8/k0;`) |
| **Talk Processor DB Field** | `c` (`Landroid/database/sqlite/SQLiteDatabase;`) | `c` (`Landroid/database/sqlite/SQLiteDatabase;`) |
| **Talk Processor MID Field** | `B` (`Lca0/d0;`) | `D` (`Lg30/f0;`) |
| **MID Provider Interface** | `ca0.d0` (`getMid() -> String`) | `g30.f0` (`getMid() -> String`) |
| **Pipeline Runner Class** | `ks8.t1` (`c` advances `op.a`, `b` ack `op.d`) | `ug8.i1` (`b` advances `op.a`, `a` ack `op.d`) |
| **UI Listener Observer** | `wd8.d$a` (`f(lu8.ee)V`) | `y18.d$a` (`f(si8.zd)V`) |

---

## 6. Verification & Automated Evidence

Verification is codified in `scripts/VerifyUnsendDex.java`, which directly inspects raw bytecode across:
- `work/samples/line-26.17.0/base.apk` (165,847,498 bytes)
- `work/samples/line-26.7.0/base.apk` (166,127,320 bytes, SHA256: `460760e7023c2caf944bd80425fc2f2654aabb6260e548fc2146e76b2c9acf13`)
- `work/reference/privatelein-10.3.5/reference.apk`

**Verification Execution Command**:
```powershell
& "C:\Program Files\Android\Android Studio\jbr\bin\javac.exe" -cp "F:/1.Github/PrivateProject/CleverOwl/work/tools/jadx-1.5.6/lib/jadx-1.5.6-all.jar" -d scripts scripts\VerifyUnsendDex.java
& "C:\Program Files\Android\Android Studio\jbr\bin\java.exe" -Xmx3g -cp "scripts;F:/1.Github/PrivateProject/CleverOwl/work/tools/jadx-1.5.6/lib/jadx-1.5.6-all.jar" VerifyUnsendDex
```

**Result**:
`PASS: 81 anti-unsend DEX assertions verified across 26.17.0, 26.7.0, and reference`

In addition, unit testing in `UnsendPolicyTest.java` validates:
- Inbound messages resolve to their stored conversation across direct, group, and room chats.
- Own messages remain recallable across direct, group, and room chats (regardless of originating device).
- Cross-chat retargeting and mismatch rejection.
- Rejection of missing, empty, or unsupported stored chat identifiers.
- Strict requirement for two valid user MIDs (`u...`).
- Safe handling of absent operation MIDs using stored server ID record without guessing.
