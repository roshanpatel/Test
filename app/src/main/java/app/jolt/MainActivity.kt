package app.jolt

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val refresher = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 1000)
        }
    }

    private lateinit var prefs: Prefs
    private lateinit var clock: Clock

    private lateinit var status: TextView
    private lateinit var accessibilityRow: SetupRow
    private lateinit var batteryRow: SetupRow
    private lateinit var watchedSummary: TextView
    private lateinit var chooseApps: Button
    private lateinit var lockedNote: TextView
    private lateinit var lockText: TextView
    private lateinit var progress: TextView
    private lateinit var kindness: TextView
    private lateinit var milestoneBar: ProgressBar
    private lateinit var milestoneText: TextView
    private lateinit var breathingSwitch: Switch
    private lateinit var todayPlan: TextView
    private lateinit var homeButton: Button
    private lateinit var outButton: Button
    private lateinit var checkInButton: Button
    private lateinit var windowsList: LinearLayout
    private lateinit var addWindowButton: Button
    private var windowsShownFor: Pair<List<TimeWindow>, Boolean>? = null
    private lateinit var reasonInput: EditText
    private lateinit var saveReason: Button
    private lateinit var clips: Clips
    private lateinit var clipsSummary: TextView
    private lateinit var clipsList: LinearLayout
    private lateinit var addClips: Button
    private var clipsShownFor: List<String>? = null
    private var clipsLockedShown: Boolean? = null
    private lateinit var lockButton: Button
    private val steppers = mutableListOf<Stepper>()
    private val strictSwitches = mutableListOf<StrictSwitch>()
    private lateinit var clipSoundSwitch: Switch
    private lateinit var filterStatus: TextView
    private lateinit var linksStatus: TextView
    private lateinit var linksButton: Button
    private lateinit var filterButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        clock = AndroidClock(this)
        clips = Clips(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
        }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(32))
        }

        column.addView(label("Jolt", 34f, bold = true))
        column.addView(label("Break the scroll.", 16f, Palette.MUTED))

        status = label("", 17f, bold = true).apply {
            background = rounded(Palette.CARD)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        column.addView(status, block(top = 20))

        column.addView(section("Your progress"))
        kindness = label("", 15f, Palette.ACCENT).apply {
            background = rounded(Palette.CARD)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        column.addView(kindness, block(top = 8))
        progress = label("", 15f)
        milestoneBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progressTintList = ColorStateList.valueOf(Palette.ACCENT)
            progressBackgroundTintList = ColorStateList.valueOf(Palette.NEUTRAL)
        }
        milestoneText = label("", 13f, Palette.MUTED)
        column.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(Palette.CARD)
                setPadding(dp(16), dp(14), dp(16), dp(14))
                addView(progress)
                addView(milestoneBar, block(top = 12))
                addView(milestoneText, block(top = 2))
            },
            block(top = 8),
        )

        column.addView(section("Setup"))
        accessibilityRow = SetupRow(
            title = "1. Accessibility service (required)",
            detail = "Lets Jolt see which app is open, show the time check, and block apps.",
            action = "Open settings",
        ) { Setup.openAccessibilitySettings(this) }
        column.addView(accessibilityRow.view, block(top = 8))
        column.addView(
            label(
                "Toggle greyed out? Android restricts this for apps installed outside the Play Store. " +
                    "Open App info, tap the ⋮ menu, choose \"Allow restricted settings\", then try again.",
                13f,
                Palette.MUTED,
            ),
            block(top = 8),
        )
        column.addView(
            pillButton("Open App info", Palette.NEUTRAL) { Setup.openAppInfo(this) },
            block(top = 8),
        )
        batteryRow = SetupRow(
            title = "2. Ignore battery optimisation (recommended)",
            detail = "Stops the phone from closing Jolt in the background.",
            action = "Allow",
        ) { Setup.requestBatteryExemption(this) }
        column.addView(batteryRow.view, block(top = 12))

        column.addView(section("Watched apps"))
        watchedSummary = label("", 15f, Palette.MUTED)
        column.addView(watchedSummary, block(top = 8))
        chooseApps = pillButton("Choose apps", Palette.NEUTRAL) {
            startActivity(Intent(this, AppPickerActivity::class.java))
        }
        column.addView(chooseApps, block(top = 8))
        strictSwitches += StrictSwitch(
            "Watch every web browser automatically, plus any new social or video app",
            { prefs.autoWatch },
            {
                prefs.autoWatch = it
                if (it) AutoWatch.sync(this, prefs)
            },
        )
        column.addView(strictSwitches.last().view, block(top = 8))

        column.addView(section("Morning check-in"))
        column.addView(
            label(
                "Each morning Jolt asks: working from home today? Yes keeps watched apps off all day. " +
                    "No means the blocked hours below apply. No answer counts as a home day.",
                14f,
                Palette.MUTED,
            ),
            block(top = 8),
        )
        strictSwitches += StrictSwitch(
            "Morning check-in and blocked hours",
            { prefs.schedule.on },
            {
                prefs.schedule = prefs.schedule.copy(on = it)
                CheckIn.scheduleNext(this)
            },
        )
        column.addView(strictSwitches.last().view, block(top = 8))
        todayPlan = label("", 15f, bold = true).apply {
            background = rounded(Palette.CARD)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        column.addView(todayPlan, block(top = 8))
        homeButton = pillButton("🏠 Working from home today", Palette.NEUTRAL) { answerToday(DayPlan.HOME) }
        outButton = pillButton("🚶 I'm out today", Palette.NEUTRAL) { answerToday(DayPlan.OUT) }
        column.addView(homeButton, block(top = 8))
        column.addView(outButton, block(top = 8))
        checkInButton = pillButton("", Palette.NEUTRAL) { pickCheckInTime() }
        column.addView(checkInButton, block(top = 16))
        column.addView(label("Blocked hours on days you're out", 15f, bold = true), block(top = 16))
        windowsList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(windowsList, block(top = 4))
        addWindowButton = pillButton("Add blocked hours", Palette.NEUTRAL) { pickWindow() }
        column.addView(addWindowButton, block(top = 8))

        column.addView(section("Timings"))
        steppers += Stepper("Browse time before the check", 1, 1, 60, Stricter.LOWER, { prefs.sessionMinutes }, { prefs.sessionMinutes = it })
        steppers += Stepper("Block length after PANIC", 5, 5, 240, Stricter.HIGHER, { prefs.blockMinutes }, { prefs.blockMinutes = it })
        steppers += Stepper("Wait before Continue unlocks", 10, 10, 300, Stricter.HIGHER, { prefs.pauseSeconds }, { prefs.pauseSeconds = it }, unit = "s")
        steppers.forEach { column.addView(it.view, block(top = 8)) }
        strictSwitches += StrictSwitch(
            "Daily limit: once it's used up, watched apps are blocked until midnight, with no Continue",
            { prefs.dailyLimitOn },
            { prefs.dailyLimitOn = it },
        )
        column.addView(strictSwitches.last().view, block(top = 16))
        val dailyStepper = Stepper("Daily limit", 10, 10, 240, Stricter.LOWER, { prefs.dailyLimitMinutes }, { prefs.dailyLimitMinutes = it })
        steppers += dailyStepper
        column.addView(dailyStepper.view, block(top = 8))

        column.addView(section("Time check"))
        breathingSwitch = Switch(this).apply {
            text = "Breathing exercise during the countdown"
            textSize = 15f
            setTextColor(Palette.TEXT)
            isChecked = prefs.breathing
            setOnCheckedChangeListener { button, checked ->
                if (checked == prefs.breathing) return@setOnCheckedChangeListener
                val lock = prefs.settledLock(clock)
                if (!checked && (isBlocked() || !lock.isOpen(clock))) {
                    button.isChecked = true // turning it off loosens the rules
                } else {
                    prefs.breathing = checked
                }
            }
        }
        column.addView(breathingSwitch, block(top = 8))
        column.addView(
            label(
                "Your reason. It's shown on every time check, and from the $TYPE_REASON_ON_CONTINUE" +
                    "rd Continue in a row you'll need to type it to keep going.",
                14f,
                Palette.MUTED,
            ),
            block(top = 16),
        )
        reasonInput = EditText(this).apply {
            hint = "e.g. I want to be present with my family"
            setText(prefs.reason)
            setTextColor(Palette.TEXT)
            setHintTextColor(Palette.MUTED)
            background = rounded(Palette.CARD, 12)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        column.addView(reasonInput, block(top = 8))
        saveReason = pillButton("Save reason", Palette.NEUTRAL) {
            prefs.reason = reasonInput.text.toString()
            reasonInput.setText(prefs.reason)
            reasonInput.clearFocus()
            Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
        }
        column.addView(saveReason, block(top = 8))

        column.addView(section("Inspiration after PANIC"))
        clipsSummary = label("", 14f, Palette.MUTED)
        column.addView(clipsSummary, block(top = 8))
        clipsList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(clipsList, block(top = 4))
        addClips = pillButton("Add GIFs, photos or videos", Palette.NEUTRAL) { pickClips() }
        column.addView(addClips, block(top = 8))
        clipSoundSwitch = Switch(this).apply {
            text = "Play sound on my videos (quietly; never on silent or vibrate)"
            textSize = 15f
            setTextColor(Palette.TEXT)
            isChecked = prefs.clipSound
            setOnCheckedChangeListener { _, checked -> prefs.clipSound = checked }
        }
        column.addView(clipSoundSwitch, block(top = 8))
        column.addView(
            label(
                "Tip: record a 10-second video of yourself on a good day, talking to the you who's " +
                    "about to keep scrolling. It plays on the time check, before you choose.",
                13f,
                Palette.MUTED,
            ),
            block(top = 8),
        )

        column.addView(section("Web filter (porn and gambling)"))
        column.addView(
            label(
                "Android's Private DNS setting can block adult sites in every browser and app on the phone. " +
                    "Jolt can't switch it on for you, but it walks you through it and, once settings are locked, " +
                    "stops it being turned off. For gambling, also look at free self-exclusion tools such as " +
                    "GamStop (UK), Gamban or BetBlocker.",
                14f,
                Palette.MUTED,
            ),
            block(top = 8),
        )
        filterStatus = label("", 15f, bold = true)
        column.addView(filterStatus, block(top = 8))
        filterButton = pillButton("Set up the filter", Palette.NEUTRAL) { setUpFilter() }
        column.addView(filterButton, block(top = 8))

        lockedNote = label("", 14f, Palette.PANIC)
        column.addView(lockedNote, block(top = 16))

        column.addView(section("Opening links"))
        column.addView(
            label(
                "Make Jolt your link opener, and links from emails and messages open in Jolt's own " +
                    "viewer, even during a block. No address bar, no search, ${LINK_VIEW_MS / MINUTE_MS} minutes per link. " +
                    "Feeds, search and betting sites stay closed. Chrome and other browsers stay blocked as usual.",
                14f,
                Palette.MUTED,
            ),
            block(top = 8),
        )
        linksStatus = label("", 15f, bold = true)
        column.addView(linksStatus, block(top = 8))
        linksButton = pillButton("Make Jolt the link opener", Palette.NEUTRAL) { requestLinkOpener() }
        column.addView(linksButton, block(top = 8))
        column.addView(
            label(
                "Using Gmail? Turn off Settings → General settings → \"Open web links in Gmail\", " +
                    "or its links will try to open in Chrome.",
                13f,
                Palette.MUTED,
            ),
            block(top = 8),
        )

        column.addView(section("Updates"))
        column.addView(label("You're on ${packageManager.getPackageInfo(packageName, 0).versionName}.", 14f, Palette.MUTED), block(top = 8))
        column.addView(pillButton("Check for updates", Palette.NEUTRAL) { checkForUpdates() }, block(top = 8))

        column.addView(section("Lock settings"))
        lockText = label("", 15f, Palette.MUTED)
        column.addView(lockText, block(top = 8))
        lockButton = pillButton("", Palette.ACCENT) { onLockButton() }.apply { setTextColor(Palette.BACKGROUND) }
        column.addView(lockButton, block(top = 8))

        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            setBackgroundColor(Palette.BACKGROUND)
            addView(column)
        })
    }

    private fun isLinkOpener(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roles = getSystemService(RoleManager::class.java)
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_BROWSER)) return roles.isRoleHeld(RoleManager.ROLE_BROWSER)
        }
        val view = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
        return packageManager.resolveActivity(view, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == packageName
    }

    private fun requestLinkOpener() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roles = getSystemService(RoleManager::class.java)
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_BROWSER)) {
                startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_BROWSER), REQUEST_BROWSER)
                return
            }
        }
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Set Jolt as the browser app in Settings → Apps → Default apps.", Toast.LENGTH_LONG).show()
        }
    }

    private fun checkForUpdates() {
        Toast.makeText(this, "Checking…", Toast.LENGTH_SHORT).show()
        Thread {
            val latest = Updater.latest()
            val installed = Updater.installedNumber(this)
            runOnUiThread {
                when {
                    latest == null -> Toast.makeText(this, "Couldn't reach GitHub. Try again later.", Toast.LENGTH_LONG).show()
                    latest.number <= installed -> Toast.makeText(this, "You're up to date.", Toast.LENGTH_SHORT).show()
                    else -> AlertDialog.Builder(this)
                        .setTitle("Build ${latest.number} is available")
                        .setMessage("Download and install it now?")
                        .setPositiveButton("Install") { _, _ -> installUpdate(latest) }
                        .setNegativeButton("Later", null)
                        .show()
                }
            }
        }.start()
    }

    private fun installUpdate(release: Updater.Release) {
        if (!packageManager.canRequestPackageInstalls()) {
            AlertDialog.Builder(this)
                .setTitle("One-time permission")
                .setMessage("Android needs you to allow Jolt to install its own updates. Switch on \"Allow from this source\", then come back and tap Install again.")
                .setPositiveButton("Open setting") { _, _ ->
                    startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
                }
                .setNegativeButton("Cancel", null)
                .show()
            return
        }
        Toast.makeText(this, "Downloading build ${release.number}…", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                Updater.install(this, release)
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, "Download failed. Try again later.", Toast.LENGTH_LONG).show() }
            }
        }.start()
    }

    private fun setUpFilter() {
        AlertDialog.Builder(this)
            .setTitle("Set up the web filter")
            .setMessage(
                "1. Tap \"Copy and open settings\". The filter's address (${WebFilter.HOSTNAME}) is copied for you.\n\n" +
                    "2. Find Private DNS. It's usually under Network & internet (on Samsung: Connections → " +
                    "More connection settings).\n\n" +
                    "3. Choose \"Private DNS provider hostname\", paste the address, and tap Save.\n\n" +
                    "Then come back here: Jolt will show the filter as on.",
            )
            .setPositiveButton("Copy and open settings") { _, _ ->
                WebFilter.copyHostname(this)
                WebFilter.openSettings(this)
            }
            .setNegativeButton("Not now", null)
            .show()
    }

    private fun answerToday(plan: DayPlan) {
        if (CheckIn.answer(this, plan)) refresh()
    }

    /** Asks for the check-in time, then the time "I'm out" must be answered by. */
    private fun pickCheckInTime() {
        val schedule = prefs.schedule
        TimePickerDialog(this, { _, hour, minute ->
            TimePickerDialog(this, { _, byHour, byMinute ->
                prefs.schedule = prefs.schedule.copy(checkInMin = hour * 60 + minute, answerByMin = byHour * 60 + byMinute)
                CheckIn.scheduleNext(this)
                refresh()
            }, schedule.answerByMin / 60, schedule.answerByMin % 60, true).apply { setTitle("Answer \"I'm out\" by…") }.show()
        }, schedule.checkInMin / 60, schedule.checkInMin % 60, true).apply { setTitle("Morning check-in time") }.show()
    }

    /** Asks for a start time, then an end time, and adds the window. */
    private fun pickWindow() {
        TimePickerDialog(this, { _, startHour, startMinute ->
            TimePickerDialog(this, { _, endHour, endMinute ->
                val window = TimeWindow(startHour * 60 + startMinute, endHour * 60 + endMinute)
                if (window.startMin != window.endMin) {
                    prefs.schedule = prefs.schedule.copy(windows = prefs.schedule.windows + window)
                    refresh()
                }
            }, startHour, startMinute, true).apply { setTitle("Blocked until…") }.show()
        }, 22, 0, true).apply { setTitle("Blocked from…") }.show()
    }

    private fun updateSchedule(blocked: Boolean, locked: Boolean) {
        val schedule = prefs.schedule
        val minute = clock.localMinute()
        val answer = schedule.answerAt(minute)
        todayPlan.text = when {
            !schedule.on -> "Check-in is off."
            answer == DayPlan.HOME -> "🏠 Today: working from home. Watched apps are off until tomorrow's check-in."
            answer == DayPlan.OUT -> "🚶 Today: out. Watched apps are blocked during the hours below."
            schedule.canAnswerOut(minute) ->
                "❓ Not answered yet. Until you do, today counts as a home day. Answer by ${hhmm(schedule.answerByMin)}."
            else -> "🏠 Not answered by ${hhmm(schedule.answerByMin)}, so today is a home day: watched apps are off."
        }
        homeButton.visibility = if (schedule.on && answer != DayPlan.HOME) View.VISIBLE else View.GONE
        outButton.visibility = if (schedule.on && schedule.canAnswerOut(minute)) View.VISIBLE else View.GONE

        // Changing the check-in time or removing hours loosens the rules: not while locked.
        val canLoosen = !blocked && !locked
        checkInButton.text = "Check-in: ${hhmm(schedule.checkInMin)}, answer by ${hhmm(schedule.answerByMin)}"
        checkInButton.isEnabled = canLoosen
        checkInButton.alpha = if (canLoosen) 1f else 0.4f
        addWindowButton.isEnabled = !blocked
        addWindowButton.alpha = if (blocked) 0.4f else 1f

        val shown = schedule.windows to canLoosen
        if (shown == windowsShownFor) return
        windowsShownFor = shown
        windowsList.removeAllViews()
        if (schedule.windows.isEmpty()) windowsList.addView(label("None", 14f, Palette.MUTED), block(top = 4))
        schedule.windows.forEach { window ->
            windowsList.addView(
                LinearLayout(this).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    background = rounded(Palette.CARD)
                    setPadding(dp(16), dp(4), dp(8), dp(4))
                    addView(label(window.label, 15f), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                    if (canLoosen) {
                        addView(pillButton("Remove", Palette.NEUTRAL) {
                            prefs.schedule = prefs.schedule.copy(windows = prefs.schedule.windows - window)
                            refresh()
                        })
                    }
                },
                block(top = 6),
            )
        }
    }

    override fun onResume() {
        super.onResume()
        CheckIn.scheduleNext(this)
        AutoWatch.sync(this, prefs).forEach {
            Toast.makeText(this, "Now watching ${AutoWatch.label(this, it)}", Toast.LENGTH_SHORT).show()
        }
        handler.post(refresher)
    }

    override fun onPause() {
        handler.removeCallbacks(refresher)
        super.onPause()
    }

    private fun refresh() {
        val serviceOn = Setup.accessibilityEnabled(this)
        val batteryOk = Setup.batteryUnrestricted(this)
        val watched = prefs.watched
        val blockLeft = prefs.blockRemainingMs(clock)
        val blocked = blockLeft > 0
        val lock = prefs.settledLock(clock)
        val locked = !lock.isOpen(clock)

        when {
            blocked -> status("BLOCKED: ${formatDuration(blockLeft)} left", Palette.PANIC)
            !serviceOn -> status("Not running yet. Turn on the accessibility service below.", Palette.ACCENT)
            watched.isEmpty() -> status("Running. Choose which apps to watch.", Palette.ACCENT)
            else -> status(
                "Watching ${watched.size} ${if (watched.size == 1) "app" else "apps"}. " +
                    "After ${prefs.sessionMinutes} min you'll get a time check.",
                Palette.GOOD,
            )
        }

        val stats = prefs.loadStats()
        val day = clock.localDay()
        val today = stats.day(day)
        val streak = stats.streakInfo(day)
        val next = nextPanicMilestone(stats.totalPanics)

        kindness.text = if (stats.slippedYesterday(day)) "💛 ${slipKindness(day)}" else ""
        kindness.visibility = if (kindness.text.isEmpty()) View.GONE else View.VISIBLE

        progress.text = buildString {
            append("Today: ${formatHoursMinutes(today.watchedMs)} in watched apps · ")
            append("${today.panics} PANIC${if (today.panics == 1) "" else "s"}")
            append("\n🔥 Streak: ${streak.days} good ${if (streak.days == 1) "day" else "days"}")
            if (streak.freezesUsed > 0) append(" (❄️ ${streak.freezesUsed} forgiven)")
            append(if (streak.freezeReady) "\n❄️ Streak freeze ready: your next slip is forgiven." else "\n❄️ Streak freeze recharging.")
            append("\n🏆 All time: ${stats.totalPanics} PANIC${if (stats.totalPanics == 1) "" else "s"}")
            append("\n⏳ Time back: ${formatHoursMinutes(stats.totalBlockedMs)}")
            timeBackInRealTerms(stats.totalBlockedMs)?.let { append(", $it") }
            append("\n\nA good day is one where you pressed PANIC, or never chose Continue. One slip a week is forgiven.")
        }
        milestoneBar.progress = (milestoneProgress(stats.totalPanics) * 1000).toInt()
        milestoneText.text = if (next != null) {
            "${next - stats.totalPanics} more PANIC${if (next - stats.totalPanics == 1) "" else "s"} to $next 🏆"
        } else {
            "Every milestone reached. Legend."
        }

        if (breathingSwitch.isChecked != prefs.breathing) breathingSwitch.isChecked = prefs.breathing
        updateSchedule(blocked = blocked, locked = locked)
        if (clipSoundSwitch.isChecked != prefs.clipSound) clipSoundSwitch.isChecked = prefs.clipSound
        strictSwitches.forEach { it.update() }

        val filterHost = WebFilter.activeHostname(this)
        if (filterHost != null && WebFilter.isBroken(this)) {
            filterStatus.text = "⚠ Private DNS is set but not working, so there's no internet. " +
                "Jolt won't lock the setting while this lasts: try another network, or set Private DNS to Automatic."
            filterStatus.setTextColor(Palette.ACCENT)
        } else if (filterHost != null) {
            filterStatus.text = "✓ Private DNS is on: $filterHost"
            filterStatus.setTextColor(Palette.GOOD)
        } else {
            filterStatus.text = "✗ Not set up"
            filterStatus.setTextColor(Palette.MUTED)
        }
        filterButton.visibility = if (filterHost == null) View.VISIBLE else View.GONE

        val opener = isLinkOpener()
        linksStatus.text = if (opener) "✓ Jolt opens your links" else "✗ Links open in your browser (blocked during blocks)"
        linksStatus.setTextColor(if (opener) Palette.GOOD else Palette.MUTED)
        linksButton.visibility = if (opener) View.GONE else View.VISIBLE
        val canEditReason = !blocked && !locked
        reasonInput.isEnabled = canEditReason
        saveReason.isEnabled = canEditReason
        saveReason.alpha = if (canEditReason) 1f else 0.4f

        updateClips(blocked = blocked, locked = locked)

        accessibilityRow.update(serviceOn)
        batteryRow.update(batteryOk)

        watchedSummary.text = if (watched.isEmpty()) "No apps yet." else watched.map(::appName).sorted().joinToString(", ")
        chooseApps.isEnabled = !blocked
        chooseApps.alpha = if (blocked) 0.4f else 1f
        steppers.forEach { it.update(blocked = blocked, locked = locked) }
        lockedNote.text = when {
            blocked -> "Settings are locked until the block ends."
            locked -> "Settings are locked. You can still add apps or make timings stricter."
            else -> ""
        }
        lockedNote.visibility = if (blocked || locked) View.VISIBLE else View.GONE

        val unlockLeft = lock.unlockRemainingMs(clock)
        when {
            !locked -> {
                lockText.text = "Stop yourself loosening the rules in a weak moment. " +
                    "Unlocking later takes a 24-hour wait."
                lockButton.text = "Lock settings"
            }
            unlockLeft == null -> {
                lockText.text = "Locked. Uninstalling Jolt or switching it off is blocked too."
                lockButton.text = "Request unlock (24-hour wait)"
            }
            else -> {
                lockText.text = "Unlock requested. Settings open in ${formatDuration(unlockLeft)}."
                lockButton.text = "Cancel unlock request"
            }
        }
    }

    private fun onLockButton() {
        val lock = prefs.settledLock(clock)
        when {
            lock.isOpen(clock) -> AlertDialog.Builder(this)
                .setTitle("Lock settings?")
                .setMessage(
                    "You'll still be able to add apps and make timings stricter, but not loosen them. " +
                        "Uninstalling Jolt or switching it off will be blocked too.\n\n" +
                        "To unlock, you'll request it and wait 24 hours.",
                )
                .setPositiveButton("Lock") { _, _ ->
                    prefs.lock = lock.lock()
                    refresh()
                }
                .setNegativeButton("Not now", null)
                .show()
            lock.unlockAt == null -> prefs.lock = lock.requestUnlock(clock)
            else -> prefs.lock = lock.cancelUnlock()
        }
        refresh()
    }

    private fun isBlocked() = prefs.blockRemainingMs(clock) > 0

    private fun isLoosenAllowed() = !isBlocked() && prefs.settledLock(clock).isOpen(clock)

    /** An on/off setting where "on" is stricter: while locked or blocked it can only be switched on. */
    private inner class StrictSwitch(text: String, private val get: () -> Boolean, private val set: (Boolean) -> Unit) {
        val view = Switch(this@MainActivity).apply {
            this.text = text
            textSize = 15f
            setTextColor(Palette.TEXT)
            isChecked = get()
            setOnCheckedChangeListener { button, checked ->
                if (checked == get()) return@setOnCheckedChangeListener
                if (!checked && !isLoosenAllowed()) button.isChecked = true else set(checked)
            }
        }

        fun update() {
            if (view.isChecked != get()) view.isChecked = get()
        }
    }

    private fun pickClips() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*"))
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        try {
            startActivityForResult(intent, REQUEST_CLIPS)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "No file picker found on this phone.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_CLIPS || resultCode != RESULT_OK || data == null) return
        val uris = buildList {
            data.data?.let(::add)
            data.clipData?.let { clip -> for (i in 0 until clip.itemCount) add(clip.getItemAt(i).uri) }
        }.distinct()
        Thread {
            val added = uris.count(clips::add)
            runOnUiThread {
                val failed = uris.size - added
                val message = when {
                    failed == 0 -> "Added $added"
                    added == 0 -> "Couldn't add that. Clips must be images or videos under 50 MB."
                    else -> "Added $added. $failed couldn't be added (images or videos under 50 MB only)."
                }
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                refresh()
            }
        }.start()
    }

    /** Rebuilds the clip list only when it or the lock state changes. */
    private fun updateClips(blocked: Boolean, locked: Boolean) {
        val files = clips.list()
        // Adding inspiration is always allowed, even during a block. Only removing is restricted.
        val canRemove = !blocked && !locked
        val names = files.map { it.name }
        if (names == clipsShownFor && canRemove == clipsLockedShown) return
        clipsShownFor = names
        clipsLockedShown = canRemove

        clipsSummary.text = if (files.isEmpty()) {
            "Add your own clips to play after each PANIC: your kids, a place you love, a goal. " +
                "Until then, a built-in animation plays."
        } else {
            "One of your ${files.size} ${if (files.size == 1) "clip" else "clips"} plays after each PANIC, muted and looping."
        }
        clipsList.removeAllViews()
        files.forEachIndexed { i, file ->
            val kind = when (file.extension) {
                Clips.GIF -> "GIF"
                Clips.VIDEO -> "Video"
                else -> "Photo"
            }
            val row = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(Palette.CARD)
                setPadding(dp(16), dp(4), dp(8), dp(4))
                addView(label("${i + 1}. $kind", 15f), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                if (canRemove) {
                    addView(pillButton("Remove", Palette.NEUTRAL) {
                        clips.remove(file)
                        refresh()
                    })
                }
            }
            clipsList.addView(row, block(top = 6))
        }
    }

    private fun status(text: String, color: Int) {
        status.text = text
        status.setTextColor(color)
    }

    private fun appName(pkg: String): String = try {
        packageManager.getApplicationInfo(pkg, 0).loadLabel(packageManager).toString()
    } catch (e: Exception) {
        pkg
    }

    private fun section(title: String) = label(title, 20f, bold = true).apply {
        layoutParams = block(top = 28)
    }

    private fun block(top: Int) = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(top) }

    private inner class SetupRow(title: String, detail: String, action: String, onAction: () -> Unit) {
        private val check = label("", 20f, bold = true)
        private val button = pillButton(action, Palette.ACCENT, onAction).apply { setTextColor(Palette.BACKGROUND) }

        val view = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Palette.CARD)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(label(title, 16f, bold = true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                addView(check)
            })
            addView(label(detail, 14f, Palette.MUTED), block(top = 4))
            addView(button, block(top = 10))
        }

        fun update(done: Boolean) {
            check.text = if (done) "✓" else "✗"
            check.setTextColor(if (done) Palette.GOOD else Palette.PANIC)
            button.visibility = if (done) View.GONE else View.VISIBLE
        }
    }

    private inner class Stepper(
        title: String,
        private val step: Int,
        private val min: Int,
        private val max: Int,
        private val stricter: Stricter,
        private val get: () -> Int,
        private val set: (Int) -> Unit,
        private val unit: String = "min",
    ) {
        private val value = label("", 18f, bold = true).apply {
            gravity = Gravity.CENTER
            minWidth = dp(72)
        }
        private val minus = smallButton("−") { change(-step) }
        private val plus = smallButton("+") { change(step) }

        val view = LinearLayout(this@MainActivity).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(Palette.CARD)
            setPadding(dp(16), dp(8), dp(8), dp(8))
            addView(label(title, 15f), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(minus)
            addView(value)
            addView(plus)
        }

        private var locked = false

        fun update(blocked: Boolean, locked: Boolean) {
            this.locked = locked
            value.text = "${get()} $unit"
            enable(minus, !blocked && (!locked || stricter == Stricter.LOWER))
            enable(plus, !blocked && (!locked || stricter == Stricter.HIGHER))
        }

        private fun enable(button: Button, enabled: Boolean) {
            button.isEnabled = enabled
            button.alpha = if (enabled) 1f else 0.4f
        }

        private fun change(delta: Int) {
            val old = get()
            val new = (old + delta).coerceIn(min, max)
            if (locked && !isStricterOrSame(old, new, stricter)) return
            set(new)
            refresh()
        }

        private fun smallButton(text: String, onClick: () -> Unit) =
            pillButton(text, Palette.NEUTRAL, onClick).apply {
                minWidth = dp(48)
                minimumWidth = dp(48)
                setPadding(0, 0, 0, 0)
                textSize = 20f
            }
    }

    private companion object {
        const val REQUEST_CLIPS = 1
        const val REQUEST_NOTIFICATIONS = 2
        const val REQUEST_BROWSER = 3
    }
}
