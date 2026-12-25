# Focus and rewards

## A first session

1. Open **Focus**. Pick **Work** for 25, 50 or 90 minutes or choose **Custom** for 1–480 minutes. **Break** offers 5 or 15 minutes and a custom length. **Stopwatch** counts up until you press Finish.
2. For intentional app work, enable monitoring after reviewing its disclosure. Select **Link a work app** and pick the app for this session. Enter a concrete objective such as “Submit my internship application”. Choosing the app here expresses intent only for this session. It leaves your normal usage category unchanged.
3. Open **Distraction blocklist** to choose other apps that should return Home while the work timer or stopwatch runs. Pausing suspends focus blocking. Independent daily and scheduled limits stay in effect. Apps on the distraction list cannot be selected as work apps. Essential and protected apps are excluded.
4. Tap **Start focus**, then **Open** to enter your work app. The timer waits for that package to come to the foreground. Switching apps or locking the phone stops accrual. Returning resumes it. Manual pause lasts until you tap Resume. A recreational bonus session cannot earn credit.
5. When the target is reached, return to Focus from the notification or the tab. Write what you completed and choose **Confirm outcome**. Review the result, measured duration and interruptions under Focus history. If you stopped early or could not finish, choose End without reward.
6. Tap the balance at the top to open **ProBoo Rewards**. Choose an app whose normal daily quota is exhausted. Confirm spending five minutes, then open the app. The next eligible blocked opening gets one five-minute session. Leaving early ends that pass. The normal quota stays exhausted.

Unlinked timers measure time by the clock. They keep running during screen lock, never earn reward credit and can run without accessibility. You can launch focus from a task to carry its ID and title into your session. Completing focus leaves the task's completion decision to you.

Enable notifications for completion alerts. Exact alarm access improves delivery while ProBoo is in the background. If unavailable, Android may batch or delay the alarm. Vibration follows Android's notification channel settings. The optional soft noise uses a short locally generated audio loop. It stops when the screen loses foreground, a session pauses, or audio focus is lost.

## Accounting

By default a confirmed, app-linked work session pays five minutes for each whole 25-minute block, up to 30 earned minutes per local calendar day. For example, 25, 50 and 100 minutes pay 5, 10 and 20 minutes before the cap. **Reward settings** changes the block length, award per block and daily cap. The session records its starting rate. The daily cap in effect on confirmation applies to the total earned that day, including minutes already spent. The confirmation day determines the credit date. Balances and pending tickets expire at local midnight. The wallet's expired total counts unspent credit. A purchased ticket is already in the spent total, even if unused.

Passes apply only where rewards are enabled and strict mode is off. They cannot bypass a focus block, cooldown, restricted schedule, essential app protection or a disabled monitoring service. Purchases are final. Changing a rule after purchase may leave a ticket unusable.

## Maintenance and boundaries

- `FocusRepository` serializes session transitions and reads Android's monotonic elapsed time. The UI clock only updates the display. The receiver, delayed jobs and foreground transitions all reconcile the same persisted state.
- The focus session and credit are saved in one Room transaction. A unique session ID in the ledger prevents a second credit. Each purchase checks available minutes and creates a debit and one ticket in a second transaction. The limit service consumes the ticket in the same transaction that creates the bonus visit.
- Linked sessions checkpoint approximately once a minute during uninterrupted use. After unexpected process death, the unverified tail since the checkpoint is discarded. A new foreground event is needed to resume. Unlinked running timers pause after a reboot when their monotonic anchor is invalid. Force-stopping the app can suppress alerts until reopening.
- This is a self-report tool. Window transitions provide package identity, never proof that work occurred. A delayed or missing OEM event can affect recorded time, particularly with multiple visible windows. Manually changing the clock or zone can change day boundaries. This local wallet is intended for personal use.
- `FocusMathTest` uses deterministic elapsed timestamps. `WalletRoomTest` exercises concurrent confirmation, pass purchase and consumption plus expiry with an in-memory Android database. See TEST_REPORT.md for execution status.

