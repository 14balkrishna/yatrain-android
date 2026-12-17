// TrainAlertSheet.kt — Yatrain Android (port of iOS TrainAlertSheet.swift)
// "Set Train Alert" bottom sheet (♡ on a result), the "Favourites & Alerts" screen
// and the ♡ button. Recurring, timetable-based alerts: every day / weekly / every
// 2 weeks / monthly, start & end dates, 15–60 min before the scheduled time at the
// boarding or destination station. The rule is spelled out before saving.

package com.yatrain.app.ui.screens.favourites

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.yatrain.app.ui.screens.search.to12Hour

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.yatrain.app.i18n.IosStrings
import com.yatrain.app.i18n.LocalStrings
import com.yatrain.app.i18n.StationNameL10n
import com.yatrain.app.i18n.tr
import com.yatrain.app.i18n.trf
import com.yatrain.app.services.favourites.AlertRecurrence
import com.yatrain.app.services.favourites.FavouriteTrain
import com.yatrain.app.services.favourites.TrainAlert
import com.yatrain.app.services.favourites.TrainFavouritesStore
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val Navy = Color(0xFF0E1F4B)
private val Heart = Color(0xFFE11D48)
private val Bg = Color(0xFFEFF3FB)
private val Muted = Color(0xFF6B7280)
private val Chip = Color(0xFFF3F4F6)
private val Blue = Color(0xFF1D4ED8)
private val Orange = Color(0xFFF97316)
private val Red = Color(0xFFDC2626)

// ── Shared formatting (same wording as iOS) ──────────────────────────────────────

internal object TrainAlertText {
    fun locale(lang: String): Locale = if (lang == "en") Locale("en", "IN") else Locale(lang, "IN")

    /** Monday-first iOS weekday numbers (2…7, 1) with short names in the app language. */
    fun weekdays(lang: String): List<Pair<Int, String>> =
        listOf(2, 3, 4, 5, 6, 7, 1).map { wd ->
            val dow = DayOfWeek.of(if (wd == 1) 7 else wd - 1)
            wd to dow.getDisplayName(TextStyle.SHORT, locale(lang))
        }

    fun date(d: LocalDate, lang: String): String =
        d.format(DateTimeFormatter.ofPattern("EEE d MMM yyyy", locale(lang)))

    fun dateTime(z: ZonedDateTime, lang: String): String =
        z.format(DateTimeFormatter.ofPattern("EEE d MMM HH:mm", locale(lang))).to12Hour()

    fun station(name: String, code: String, lang: String) = StationNameL10n.name(StationNameL10n.display(name), lang, code)

    fun recurrence(a: TrainAlert, lang: String): String {
        val days = weekdays(lang).filter { it.first in a.weekdays }.joinToString(", ") { it.second }
        return when (a.recurrence) {
            AlertRecurrence.DAILY -> IosStrings.t("fav.r.daily_s", lang)
            AlertRecurrence.WEEKLY -> IosStrings.f("fav.r.weekly_s", lang, days)
            AlertRecurrence.BIWEEKLY -> IosStrings.f("fav.r.biweekly_s", lang, days)
            AlertRecurrence.MONTHLY -> IosStrings.f("fav.r.monthly_s", lang, a.monthDays.sorted().joinToString(", "))
        }
    }

    fun range(a: TrainAlert, lang: String): String {
        val s = date(LocalDate.parse(a.startDate), lang)
        return a.endDate?.let { IosStrings.f("fav.range_to", lang, s, date(LocalDate.parse(it), lang)) }
            ?: IosStrings.f("fav.range_from", lang, s)
    }

    fun timing(a: TrainAlert, t: FavouriteTrain, lang: String): String =
        if (a.atDestination) IosStrings.f("fav.lead_arr", lang, a.leadMinutes, t.arrival, station(t.toName, t.toCode, lang))
        else IosStrings.f("fav.lead_dep", lang, a.leadMinutes, t.departure, station(t.fromName, t.fromCode, lang))

    fun next(a: TrainAlert, t: FavouriteTrain, lang: String): String {
        if (!a.enabled) return IosStrings.t("fav.paused", lang)
        return TrainFavouritesStore.nextFire(a, t)?.let { IosStrings.f("fav.next", lang, dateTime(it, lang)) }
            ?: IosStrings.t("fav.no_upcoming", lang)
    }
}

// ── Set Train Alert sheet ────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrainAlertSheet(train: FavouriteTrain, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val lang = LocalStrings.current.langCode
    val allAlerts by TrainFavouritesStore.alerts.collectAsState()
    val mine = allAlerts.filter { it.trainNumber == train.number }

    var draft by remember { mutableStateOf(TrainAlert(trainNumber = train.number)) }
    var editing by remember { mutableStateOf(false) }
    var isNew by remember { mutableStateOf(true) }
    var hasEnd by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    var notifDenied by remember { mutableStateOf(false) }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> notifDenied = !ok }

    fun startNew() {
        var a = TrainAlert(trainNumber = train.number)
        a = if (train.runningDays.size == 7 && train.runningDays.contains(false)) {
            a.copy(recurrence = AlertRecurrence.WEEKLY,
                weekdays = TrainAlertText.weekdays(lang).filterIndexed { i, _ -> train.runningDays[i] }.map { it.first }.toSet())
        } else a.copy(recurrence = AlertRecurrence.DAILY)
        isNew = true; hasEnd = false; draft = a; editing = true
    }
    fun needsDays(a: TrainAlert) = when (a.recurrence) {
        AlertRecurrence.DAILY -> false
        AlertRecurrence.WEEKLY, AlertRecurrence.BIWEEKLY -> a.weekdays.isEmpty()
        AlertRecurrence.MONTHLY -> a.monthDays.isEmpty()
    }
    fun save() {
        if (!editing || needsDays(draft)) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        TrainFavouritesStore.upsert(context, if (hasEnd) draft else draft.copy(endDate = null))
        editing = false
        com.yatrain.app.services.live.ExactAlarms.askIfNeeded(context)   // alerts must ring on time
    }

    LaunchedEffect(train.number) {
        TrainFavouritesStore.load(context)
        if (TrainFavouritesStore.alertsFor(train.number).isEmpty()) startNew()
        notifDenied = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            TrainFavouritesStore.alertsFor(train.number).isNotEmpty()
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Bg) {
        // Toolbar
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            val back = editing && mine.isNotEmpty()
            TextButton(onClick = { if (back) editing = false else onDismiss() }) { Text(tr(if (back) "fav.back" else "fav.close")) }
            Text(tr("fav.sheet_title"), Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold, color = Navy)
            if (editing) TextButton(onClick = { save() }, enabled = !needsDays(draft)) { Text(tr("fav.save"), fontWeight = FontWeight.Bold) }
            else Spacer(Modifier.width(72.dp))
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            TrainHeader(train, lang)
            if (notifDenied) PermissionBanner()
            if (editing) {
                AlertForm(train, lang, draft, { draft = it }, hasEnd, { on ->
                    hasEnd = on
                    draft = draft.copy(endDate = if (on) (draft.endDate ?: LocalDate.parse(draft.startDate).plusMonths(1).toString()) else null)
                }, isNew, canSave = !needsDays(draft), needsDays = needsDays(draft),
                    onSave = { save() },
                    onDelete = { TrainFavouritesStore.delete(context, draft.id); editing = false
                        if (TrainFavouritesStore.alertsFor(train.number).isEmpty()) onDismiss() },
                    showRemove = isNew && mine.isEmpty(), onRemove = { confirmRemove = true })
            } else {
                SectionTitle(tr("fav.your_alerts"))
                mine.forEach { a ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White)
                        .clickable { isNew = false; hasEnd = a.endDate != null; draft = a; editing = true }.padding(14.dp),
                        verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(TrainAlertText.recurrence(a, lang), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Navy)
                            Text(TrainAlertText.timing(a, train, lang), fontSize = 12.sp, color = Muted)
                            Text(TrainAlertText.next(a, train, lang), fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                                color = if (a.enabled) Blue else Color(0xFF9CA3AF))
                        }
                        Switch(checked = a.enabled, onCheckedChange = { TrainFavouritesStore.setEnabled(context, a.id, it) })
                    }
                }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).clickable { startNew() }
                    .padding(vertical = 12.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.AddCircle, null, tint = Blue, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr("fav.add_alert"), color = Blue, fontWeight = FontWeight.Bold)
                }
                RemoveButton { confirmRemove = true }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (confirmRemove) {
        AlertDialog(onDismissRequest = { confirmRemove = false },
            title = { Text(tr("fav.remove_q")) },
            confirmButton = { TextButton(onClick = { TrainFavouritesStore.removeFavourite(context, train.number); confirmRemove = false; onDismiss() }) {
                Text(tr("fav.remove"), color = Red) } },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(tr("fav.close")) } })
    }
}

@Composable
private fun TrainHeader(train: FavouriteTrain, lang: String) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).padding(14.dp),
        verticalAlignment = Alignment.Top) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Heart.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Favorite, null, tint = Heart, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(if (train.name.isBlank()) train.number else "${train.number} · ${train.name}",
                fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Navy, maxLines = 2)
            Text("${TrainAlertText.station(train.fromName, train.fromCode, lang)} → ${TrainAlertText.station(train.toName, train.toCode, lang)}",
                fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(listOf(train.departure, train.arrival).filter { it.isNotBlank() }.joinToString(" → ").to12Hour(),
                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Navy)
                if (train.runningDays.size == 7) {
                    Spacer(Modifier.width(6.dp))
                    TrainAlertText.weekdays(lang).forEachIndexed { i, d ->
                        val on = train.runningDays[i]
                        Box(Modifier.padding(end = 2.dp).size(14.dp).clip(RoundedCornerShape(3.dp))
                            .background(if (on) Navy else Color(0xFFE5E7EB)), contentAlignment = Alignment.Center) {
                            Text(d.second.take(1), fontSize = 8.sp, fontWeight = FontWeight.Bold,
                                color = if (on) Color.White else Color(0xFF9CA3AF))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionBanner() {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Orange.copy(alpha = 0.1f)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.NotificationsOff, null, tint = Orange)
        Spacer(Modifier.width(10.dp))
        Text(tr("fav.notif_off"), fontSize = 12.sp, modifier = Modifier.weight(1f))
        TextButton(onClick = {
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }) { Text(tr("fav.open_settings"), fontSize = 12.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun RemoveButton(onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.FavoriteBorder, null, tint = Red, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(tr("fav.remove"), color = Red, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SectionTitle(t: String) =
    Text(t, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Muted,
        letterSpacing = if (LocalStrings.current.langCode == "en") 1.sp else 0.sp)

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(title); content()
    }
}

@Composable
private fun ChoiceChip(title: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(10.dp)).background(if (on) Navy else Chip).clickable(onClick = onClick)
        .padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
        Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (on) Color.White else Navy, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AlertForm(
    train: FavouriteTrain, lang: String, a: TrainAlert, set: (TrainAlert) -> Unit,
    hasEnd: Boolean, setHasEnd: (Boolean) -> Unit, isNew: Boolean, canSave: Boolean, needsDays: Boolean,
    onSave: () -> Unit, onDelete: () -> Unit, showRemove: Boolean, onRemove: () -> Unit,
) {
    var pickStart by remember { mutableStateOf(false) }
    var pickEnd by remember { mutableStateOf(false) }

    Section(tr("fav.alert_for")) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StationChoice(tr("fav.boarding"), "${TrainAlertText.station(train.fromName, train.fromCode, lang)} · ${train.departure}",
                !a.atDestination, Modifier.weight(1f)) { set(a.copy(atDestination = false)) }
            if (train.arrival.isNotBlank())
                StationChoice(tr("fav.destination"), "${TrainAlertText.station(train.toName, train.toCode, lang)} · ${train.arrival}",
                    a.atDestination, Modifier.weight(1f)) { set(a.copy(atDestination = true)) }
        }
    }
    Section(tr("fav.how_early")) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Alerts saved before the options changed (e.g. 45 or 60 min) still show as selected.
            (TrainFavouritesStore.leadOptions + a.leadMinutes).distinct().sorted().forEach { m ->
                ChoiceChip(trf("fav.min_before", m), a.leadMinutes == m, Modifier.weight(1f)) { set(a.copy(leadMinutes = m)) }
            }
        }
    }
    Section(tr("fav.repeat")) {
        AlertRecurrence.values().toList().chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { r -> ChoiceChip(tr("fav.r.${r.key}"), a.recurrence == r, Modifier.weight(1f)) { set(a.copy(recurrence = r)) } }
            }
        }
        if (a.recurrence == AlertRecurrence.WEEKLY || a.recurrence == AlertRecurrence.BIWEEKLY) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                TrainAlertText.weekdays(lang).forEachIndexed { i, d ->
                    val on = d.first in a.weekdays
                    val runs = train.runningDays.size != 7 || train.runningDays[i]
                    Box(Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(10.dp))
                        .background(if (on) Navy else Color.White)
                        .border(1.dp, if (runs) Navy.copy(alpha = 0.25f) else Color(0xFFE5E7EB), RoundedCornerShape(10.dp))
                        .clickable { set(a.copy(weekdays = if (on) a.weekdays - d.first else a.weekdays + d.first)) },
                        contentAlignment = Alignment.Center) {
                        Text(d.second, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                            color = if (on) Color.White else if (runs) Navy else Color(0xFF9CA3AF))
                    }
                }
            }
        }
        if (a.recurrence == AlertRecurrence.MONTHLY) {
            (1..31).chunked(7).forEach { week ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    week.forEach { d ->
                        val on = d in a.monthDays
                        Box(Modifier.weight(1f).heightIn(min = 36.dp).clip(RoundedCornerShape(8.dp))
                            .background(if (on) Navy else Color.White).border(1.dp, Navy.copy(alpha = 0.2f), RoundedCornerShape(8.dp))
                            .clickable { set(a.copy(monthDays = if (on) a.monthDays - d else a.monthDays + d)) },
                            contentAlignment = Alignment.Center) {
                            Text("$d", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (on) Color.White else Navy)
                        }
                    }
                    repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
    Section(tr("fav.dates")) {
        Row(Modifier.fillMaxWidth().clickable { pickStart = true }, verticalAlignment = Alignment.CenterVertically) {
            Text(tr("fav.starts"), fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text(TrainAlertText.date(LocalDate.parse(a.startDate), lang), fontSize = 14.sp, color = Blue)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(tr("fav.ends"), fontSize = 14.sp, modifier = Modifier.weight(1f))
            Switch(checked = hasEnd, onCheckedChange = setHasEnd)
        }
        if (hasEnd && a.endDate != null) {
            Row(Modifier.fillMaxWidth().clickable { pickEnd = true }, verticalAlignment = Alignment.CenterVertically) {
                Text(tr("fav.end_date"), fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text(TrainAlertText.date(LocalDate.parse(a.endDate), lang), fontSize = 14.sp, color = Blue)
            }
        }
    }
    Summary(train, lang, a, needsDays)
    Button(onClick = onSave, enabled = canSave, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Navy)) {
        Text(tr(if (isNew) "fav.save_alert" else "fav.update_alert"), fontWeight = FontWeight.Bold)
    }
    if (!isNew) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onDelete).padding(8.dp), horizontalArrangement = Arrangement.Center) {
            Icon(Icons.Filled.Delete, null, tint = Red, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
            Text(tr("fav.delete_alert"), color = Red, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    } else if (showRemove) RemoveButton(onRemove)
    Text(tr("fav.timetable_note"), fontSize = 10.sp, color = Color(0xFF9CA3AF))

    if (pickStart || pickEnd) {
        val current = LocalDate.parse(if (pickStart) a.startDate else (a.endDate ?: a.startDate))
        val state = rememberDatePickerState(initialSelectedDateMillis = current.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(onDismissRequest = { pickStart = false; pickEnd = false },
            confirmButton = { TextButton(onClick = {
                state.selectedDateMillis?.let { ms ->
                    val d = Instant.ofEpochMilli(ms).atZone(java.time.ZoneOffset.UTC).toLocalDate()
                    if (pickStart) {
                        val end = a.endDate?.let { LocalDate.parse(it) }
                        set(a.copy(startDate = d.toString(), endDate = if (end != null && end.isBefore(d)) d.toString() else a.endDate))
                    } else set(a.copy(endDate = (if (d.isBefore(LocalDate.parse(a.startDate))) LocalDate.parse(a.startDate) else d).toString()))
                }
                pickStart = false; pickEnd = false
            }) { Text(tr("fav.save")) } }) { DatePicker(state) }
    }
}

@Composable
private fun StationChoice(title: String, sub: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(if (on) Navy else Chip).clickable(onClick = onClick).padding(10.dp)) {
        Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (on) Color.White else Navy)
        Text(sub, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = (if (on) Color.White else Navy).copy(alpha = 0.85f))
    }
}

@Composable
private fun Summary(train: FavouriteTrain, lang: String, a: TrainAlert, needsDays: Boolean) {
    val notRunning = if (train.runningDays.size == 7 && (a.recurrence == AlertRecurrence.WEEKLY || a.recurrence == AlertRecurrence.BIWEEKLY))
        TrainAlertText.weekdays(lang).filterIndexed { i, d -> d.first in a.weekdays && !train.runningDays[i] }.map { it.second } else emptyList()
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Blue.copy(alpha = 0.07f)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.NotificationsActive, null, tint = Blue, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(6.dp))
            Text(tr("fav.summary"), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Blue)
        }
        if (needsDays) {
            Text(tr(if (a.recurrence == AlertRecurrence.MONTHLY) "fav.pick_month_days" else "fav.pick_days"),
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Orange)
        } else {
            Text("${TrainAlertText.recurrence(a, lang)} · ${TrainAlertText.range(a, lang)}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Navy)
            Text(TrainAlertText.timing(a, train, lang), fontSize = 12.sp, color = Color(0xFF374151))
            Text(TrainAlertText.next(a, train, lang), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Blue)
            if (notRunning.isNotEmpty()) Text(trf("fav.not_running", notRunning.joinToString(", ")), fontSize = 11.sp, color = Orange)
            if (a.recurrence == AlertRecurrence.MONTHLY && a.monthDays.any { it > 28 }) Text(tr("fav.short_months"), fontSize = 11.sp, color = Muted)
        }
    }
}

// ── Favourites & Alerts screen ───────────────────────────────────────────────────

@Composable
fun FavouriteTrainsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val lang = LocalStrings.current.langCode
    LaunchedEffect(Unit) { TrainFavouritesStore.load(context); TrainFavouritesStore.reschedule(context) }
    val favs by TrainFavouritesStore.favourites.collectAsState()
    val alerts by TrainFavouritesStore.alerts.collectAsState()
    var open by remember { mutableStateOf<FavouriteTrain?>(null) }

    Column(Modifier.fillMaxSize().background(Bg)) {
        Row(Modifier.fillMaxWidth().background(Color.White).statusBarsPadding().padding(horizontal = 8.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, null, tint = Navy) }
            Text(tr("fav.title"), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Navy)
        }
        if (favs.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 30.dp, vertical = 60.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Outlined.FavoriteBorder, null, tint = Color(0xFFD1D5DB), modifier = Modifier.size(40.dp))
                Text(tr("fav.empty_title"), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF374151))
                Text(tr("fav.empty_body"), fontSize = 13.sp, color = Muted, textAlign = TextAlign.Center)
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 100.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(favs, key = { it.number }) { t ->
                    val mine = alerts.filter { it.trainNumber == t.number }
                    val active = mine.filter { it.enabled }
                    val next = active.mapNotNull { TrainFavouritesStore.nextFire(it, t) }.minOrNull()
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).clickable { open = t }.padding(14.dp),
                        verticalAlignment = Alignment.Top) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(Heart.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Favorite, null, tint = Heart, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(if (t.name.isBlank()) t.number else "${t.number} · ${t.name}", fontWeight = FontWeight.Bold, fontSize = 15.sp,
                                color = Navy, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${TrainAlertText.station(t.fromName, t.fromCode, lang)} → ${TrainAlertText.station(t.toName, t.toCode, lang)} · " +
                                listOf(t.departure, t.arrival).filter { it.isNotBlank() }.joinToString(" → "),
                                fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (mine.isEmpty()) tr("fav.no_alerts")
                                 else trf("fav.alert_count", active.size, mine.size) +
                                    (next?.let { " · " + IosStrings.f("fav.next", lang, TrainAlertText.dateTime(it, lang)) } ?: ""),
                                fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (active.isEmpty()) Color(0xFF9CA3AF) else Blue)
                        }
                        Icon(Icons.Filled.ChevronRight, null, tint = Color(0xFFD1D5DB), modifier = Modifier.padding(top = 10.dp))
                    }
                }
            }
        }
    }
    open?.let { t -> TrainAlertSheet(t) { open = null } }
}

// ── ♡ button for result cards ────────────────────────────────────────────────────

/** Favourites (♡ on cards) and the My Trains filter. Off for now (user feedback, Dec 2026);
 *  saved favourites and their alerts are kept, only the buttons are hidden. As iOS's FavouritesFeature. */
object FavouritesFeature {
    const val enabled = false
    /** The blue ♥ on local train cards (Fav | Stops | Live) and the My Trains filter: back on (Dec 2026). */
    const val onLocalCards = true
}

/** The local card's blue ♥ icon (Fav | Stops | Live): saves the train and opens its alert sheet; filled once saved. */
@Composable
fun FavouriteCardIcon(number: String, make: () -> FavouriteTrain, modifier: Modifier = Modifier, icon: @Composable (Boolean) -> Unit) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(Unit) { TrainFavouritesStore.load(context) }
    val favs by TrainFavouritesStore.favourites.collectAsState()
    val fav = favs.any { it.number == number }
    var sheet by remember { mutableStateOf<FavouriteTrain?>(null) }
    val label = tr(if (fav) "fav.a11y_on" else "fav.a11y_off")
    Box(modifier.clickable(onClickLabel = label, indication = null,
            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        val t = TrainFavouritesStore.favourite(number) ?: make()
        TrainFavouritesStore.addFavourite(context, t)
        sheet = t
    }.semantics { contentDescription = label }, contentAlignment = Alignment.Center) { icon(fav) }
    sheet?.let { t -> TrainAlertSheet(t) { sheet = null } }
}

@Composable
fun FavouriteHeartButton(number: String, make: () -> FavouriteTrain) =
    FavouriteHeartButton(number, Modifier, 24.dp, make)

/** ♡ in a given size (the compact train card uses a small one). */
@Composable
fun FavouriteHeartButton(number: String, modifier: Modifier, iconSize: androidx.compose.ui.unit.Dp, make: () -> FavouriteTrain) {
    if (!FavouritesFeature.enabled) return
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(Unit) { TrainFavouritesStore.load(context) }
    val favs by TrainFavouritesStore.favourites.collectAsState()
    val fav = favs.any { it.number == number }
    var sheet by remember { mutableStateOf<FavouriteTrain?>(null) }
    IconButton(modifier = modifier, onClick = {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        val t = TrainFavouritesStore.favourite(number) ?: make()
        TrainFavouritesStore.addFavourite(context, t)
        sheet = t
    }) {
        Icon(if (fav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
            contentDescription = tr(if (fav) "fav.a11y_on" else "fav.a11y_off"),
            tint = if (fav) Heart else Color(0xFF9CA3AF), modifier = Modifier.size(iconSize))
    }
    sheet?.let { t -> TrainAlertSheet(t) { sheet = null } }
}
