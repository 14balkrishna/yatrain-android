package com.yatrain.app.ui.screens.search

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.border
import androidx.compose.material.icons.outlined.*
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.annotation.SuppressLint
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.tasks.CancellationTokenSource
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yatrain.app.models.BetweenTrain
import com.yatrain.app.models.Passenger
import com.yatrain.app.models.PNRStatus
import com.yatrain.app.models.Station
import com.yatrain.app.models.Train
import com.yatrain.app.ui.screens.track.LiveTrainEntry
import com.yatrain.app.ui.screens.track.StationInfo
import com.yatrain.app.ui.screens.track.stationNameFor
import com.yatrain.app.i18n.LocalStrings
import com.yatrain.app.i18n.StationNameL10n
import com.yatrain.app.i18n.tr
import com.yatrain.app.i18n.trf
import com.yatrain.app.i18n.localTrainName
import com.yatrain.app.R
import com.yatrain.app.ui.components.HeroSection
import com.yatrain.app.ui.components.ProBannerCard
import com.yatrain.app.ui.screens.subscription.ProPaywallSheet
import com.yatrain.app.ui.screens.subscription.SubscriptionViewModel
import com.yatrain.app.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription

// ─────────────────────────────────────────────────────────────────────────────
//  Screen
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    viewModel: SearchViewModel = viewModel(),
    onNavigateToTrack: (String, PNRStatus?) -> Unit = { _, _ -> },
    onViewAll: () -> Unit = {},
    onNavigateToLocal: () -> Unit = {},
    onSeeRouteOnMap: (link: Map<String, String>) -> Unit = { },
    onTrackTrainOnMap: (at: String, to: String, dep: String, trainNumber: String?, userDest: String?) -> Unit = { _, _, _, _, _ -> }
) {
    val query              by viewModel.query.collectAsStateWithLifecycle()
    val results            by viewModel.results.collectAsStateWithLifecycle()
    val pnrResult          by viewModel.pnrResult.collectAsStateWithLifecycle()
    val isLoading          by viewModel.isLoading.collectAsStateWithLifecycle()
    val error              by viewModel.error.collectAsStateWithLifecycle()
    val selectedTrain      by viewModel.selectedTrain.collectAsStateWithLifecycle()
    val schedule           by viewModel.schedule.collectAsStateWithLifecycle()
    val scheduleLoading    by viewModel.scheduleLoading.collectAsStateWithLifecycle()
    val currentStop        by viewModel.currentStopIndex.collectAsStateWithLifecycle()
    val coachPnrInput      by viewModel.coachPnrInput.collectAsStateWithLifecycle()
    val coachPnrResult     by viewModel.coachPnrResult.collectAsStateWithLifecycle()
    val coachPnrLoading    by viewModel.coachPnrLoading.collectAsStateWithLifecycle()
    val alerted            by viewModel.alertedStations.collectAsStateWithLifecycle()
    val alertPickerStation by viewModel.alertPickerStation.collectAsStateWithLifecycle()
    val snackMsg           by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val isTicketSaved      by viewModel.isTicketSaved.collectAsStateWithLifecycle()
    val isTrainSaved       by viewModel.isTrainSaved.collectAsStateWithLifecycle()
    val popularTrains      by viewModel.popularTrains.collectAsStateWithLifecycle()
    val popularLoading     by viewModel.popularLoading.collectAsStateWithLifecycle()
    val stationSuggestions    by viewModel.stationSuggestions.collectAsStateWithLifecycle()
    val trainNameSuggestions  by viewModel.trainNameSuggestions.collectAsStateWithLifecycle()
    val selectedStation       by viewModel.selectedStation.collectAsStateWithLifecycle()
    val stationTrains         by viewModel.stationTrains.collectAsStateWithLifecycle()
    val stationTrainsLoading  by viewModel.stationTrainsLoading.collectAsStateWithLifecycle()
    val homeTab               by viewModel.homeTab.collectAsStateWithLifecycle()
    val fromQuery             by viewModel.fromQuery.collectAsStateWithLifecycle()
    val toQuery               by viewModel.toQuery.collectAsStateWithLifecycle()
    val fromStation           by viewModel.fromStation.collectAsStateWithLifecycle()
    val toStation             by viewModel.toStation.collectAsStateWithLifecycle()
    val fromSuggestions       by viewModel.fromSuggestions.collectAsStateWithLifecycle()
    val toSuggestions         by viewModel.toSuggestions.collectAsStateWithLifecycle()
    val betweenResults        by viewModel.betweenResults.collectAsStateWithLifecycle()
    val betweenLoading        by viewModel.betweenLoading.collectAsStateWithLifecycle()
    val betweenError          by viewModel.betweenError.collectAsStateWithLifecycle()
    // Train (Express) tab: express trains at the nearest express station, from location + time (iOS parity)
    val expressVm: ExpressNowViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val expressStation by expressVm.station.collectAsStateWithLifecycle()
    var fromAutoFilled by remember { mutableStateOf(false) }
    val langNow = LocalStrings.current.langCode
    LaunchedEffect(expressStation?.code, langNow) {
        val s = expressStation ?: return@LaunchedEffect
        if (expressVm.isAuto && (fromQuery.isBlank() || fromAutoFilled)) {
            viewModel.onFromStationSelected(s.copy(name = StationNameL10n.name(s.name, langNow, s.code)))
            fromAutoFilled = true
        }
    }
    LaunchedEffect(fromStation?.code) {
        val f = fromStation ?: return@LaunchedEffect
        if (!f.code.equals(expressStation?.code, true)) { fromAutoFilled = false; expressVm.setStation(f) }
    }


    // ── Mumbai Local ViewModel ────────────────────────────────────────────────
    val mlViewModel: MumbaiLocalViewModel = viewModel()
    val mlFromQuery      by mlViewModel.fromQuery.collectAsStateWithLifecycle()
    val mlToQuery        by mlViewModel.toQuery.collectAsStateWithLifecycle()
    val mlFromStation    by mlViewModel.fromStation.collectAsStateWithLifecycle()
    val mlToStation      by mlViewModel.toStation.collectAsStateWithLifecycle()
    val mlFromSuggestions by mlViewModel.fromSuggestions.collectAsStateWithLifecycle()
    val mlToSuggestions  by mlViewModel.toSuggestions.collectAsStateWithLifecycle()
    val mlDepartures     by mlViewModel.departures.collectAsStateWithLifecycle()
    val mlIsLoadingLive      by mlViewModel.isLoadingLive.collectAsStateWithLifecycle()
    val mlBoardLabel         by mlViewModel.boardLabel.collectAsStateWithLifecycle()
    val mlBoardError         by mlViewModel.boardError.collectAsStateWithLifecycle()
    val mlAwaitingLoc        by mlViewModel.awaitingLocation.collectAsStateWithLifecycle()
    val mlSelectedDeparture  by mlViewModel.selectedDeparture.collectAsStateWithLifecycle()
    val mlRouteOptions       by mlViewModel.routeOptions.collectAsStateWithLifecycle()
    val mlSelectedRoute      by mlViewModel.selectedRoute.collectAsStateWithLifecycle()

    val context             = LocalContext.current
    val fusedClient         = remember { LocationServices.getFusedLocationProviderClient(context) }
    val keyboardController  = LocalSoftwareKeyboardController.current
    val focusManager        = LocalFocusManager.current
    val snackbarHostState   = remember { SnackbarHostState() }
    val scope               = rememberCoroutineScope()
    var showPaywall         by remember { mutableStateOf(false) }
    val subViewModel: SubscriptionViewModel = viewModel()
    val isPro               by subViewModel.isPro.collectAsStateWithLifecycle()

    // ── Location helpers for Live Trains ─────────────────────────────────────
    @SuppressLint("MissingPermission")
    fun tryGetMlLocation() {
        fusedClient.lastLocation.addOnCompleteListener { task ->
            val last = task.result
            if (last != null) {
                // Any cached fix → trains appear instantly, no spinner
                mlViewModel.onLocationResult(last.latitude, last.longitude)
                // Then a fresh fix, silently: the cached one can be a station or more behind (on a train,
                // a 3-minute-old fix is the last station), and the board should be where the user is now.
                run {
                    val cts = CancellationTokenSource()
                    fusedClient.getCurrentLocation(
                        LocationRequest.PRIORITY_BALANCED_POWER_ACCURACY, cts.token
                    ).addOnSuccessListener { fresh ->
                        if (fresh != null) mlViewModel.onLocationResult(fresh.latitude, fresh.longitude, refined = true)
                    }
                }
            } else {
                // No cached fix in Play services. Android's own last-known fix (GPS / network) is often
                // there when the fused one isn't: use it at once, then refresh.
                val platformLast = platformLastKnown(context)
                if (platformLast != null) mlViewModel.onLocationResult(platformLast.latitude, platformLast.longitude)
                else mlViewModel.startLiveTrains()
                // A fresh fix: HIGH accuracy (BALANCED never turns GPS on, so it returned nothing on
                // phones without network location, leaving FROM empty), then Android's own provider.
                val cts = CancellationTokenSource()
                scope.launch {
                    delay(25_000L)
                    cts.cancel()
                    if (mlViewModel.awaitingLocation.value) mlViewModel.stopAwaitingLocation()
                }
                val fallback = {
                    platformCurrentLocation(context) { loc ->
                        if (loc != null) mlViewModel.onLocationResult(loc.latitude, loc.longitude)
                        else if (mlViewModel.awaitingLocation.value) mlViewModel.stopAwaitingLocation()
                    }
                }
                fusedClient.getCurrentLocation(
                    LocationRequest.PRIORITY_HIGH_ACCURACY, cts.token
                ).addOnSuccessListener { loc ->
                    if (loc != null) mlViewModel.onLocationResult(loc.latitude, loc.longitude) else fallback()
                }.addOnFailureListener { fallback() }
            }
        }.addOnFailureListener {
            // Play services unavailable: Android's own location.
            platformLastKnown(context)?.let { mlViewModel.onLocationResult(it.latitude, it.longitude) }
                ?: platformCurrentLocation(context) { loc ->
                    if (loc != null) mlViewModel.onLocationResult(loc.latitude, loc.longitude) else mlViewModel.stopAwaitingLocation()
                }
        }
    }

    val mlLocationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                      perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) tryGetMlLocation() else mlViewModel.stopAwaitingLocation()
    }

    // Auto-load: when ML tab becomes active, populate the board immediately
    LaunchedEffect(homeTab) {
        if (homeTab == HomeTab.MUMBAI_LOCAL &&
            !mlViewModel.awaitingLocation.value &&
            !mlViewModel.isLoadingLive.value) {
            val hasPerm = ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            when {
                // From the user's location (not a station they picked): where are they now? (as iOS)
                hasPerm && (mlViewModel.fromStation.value == null || mlViewModel.fromIsAuto) -> tryGetMlLocation()
                mlViewModel.fromStation.value != null -> mlViewModel.refreshIfNeeded()
                else -> {
                    // Auto-request location permission so the board populates on first open
                    mlViewModel.startLiveTrains()
                    mlLocationLauncher.launch(arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    ))
                }
            }
        }
    }

    LaunchedEffect(snackMsg) {
        snackMsg?.let {
            scope.launch {
                snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Short)
                viewModel.clearSnackbar()
            }
        }
    }

    // ── Route detail overlay ──────────────────────────────────────────────────
    if (selectedTrain != null) {
        Box(Modifier.fillMaxSize()) {
            RouteDetailView(
                train        = selectedTrain!!,
                schedule     = schedule,
                isLoading    = scheduleLoading,
                currentIndex = currentStop,
                alerted      = alerted,
                isSaved      = isTrainSaved,
                isPro        = isPro,
                onAlertTap   = { station ->
                    if (station.code in alerted) viewModel.cancelStationAlert(station)
                    else if (!isPro && alerted.size >= 2) showPaywall = true
                    else viewModel.showAlertPicker(station)
                },
                onBack       = { viewModel.clearSelection() },
                onTrack      = { onNavigateToTrack(selectedTrain!!.number, null) },
                onSave       = { viewModel.toggleSaveTrain() },
                onUpgrade    = { showPaywall = true }
            )

            // Alert picker sheet shown on top
            if (alertPickerStation != null) {
                AlertPickerSheet(
                    station     = alertPickerStation!!,
                    trainNumber = selectedTrain!!.number,
                    onConfirm   = { mins -> viewModel.setStationAlert(alertPickerStation!!, mins) },
                    onDismiss   = { viewModel.hideAlertPicker() }
                )
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier  = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)
            )
        }
        return
    }

    // ── Between-station results overlay ──────────────────────────────────────
    if (betweenLoading || betweenResults.isNotEmpty() || betweenError != null) {
        BetweenResultsView(
            fromName      = fromStation?.name ?: fromQuery,
            toName        = toStation?.name ?: toQuery,
            fromCode      = fromStation?.code ?: "",
            toCode        = toStation?.code ?: "",
            trains        = betweenResults,
            isLoading     = betweenLoading,
            error         = betweenError,
            onTrainTap    = { train ->
                keyboardController?.hide(); focusManager.clearFocus()
                viewModel.onBetweenTrainTapped(train)
            },
            onBack        = { viewModel.clearBetweenResults() },
            isPro         = isPro
        )
        if (showPaywall) ProPaywallSheet(viewModel = subViewModel, onDismiss = { showPaywall = false })
        return
    }

    // ── Default search layout ─────────────────────────────────────────────────
    val mlUseLocation = {
        keyboardController?.hide(); focusManager.clearFocus()
        val hasPerm = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        mlViewModel.startLiveTrains()
        if (hasPerm) tryGetMlLocation()
        else mlLocationLauncher.launch(arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ))
    }
    val homeList = rememberLazyListState()
    // Local tab, search card scrolled off the top: pin From ⇄ To and offer ↑ (as iOS).
    // Typing in the pinned bar: it stays pinned and shows its own suggestions (the list is not moved).
    var pinnedEditing by remember { mutableStateOf(false) }
    val searchPinned by remember(homeTab) {
        derivedStateOf { homeTab == HomeTab.MUMBAI_LOCAL && (homeList.firstVisibleItemIndex >= 2 || pinnedEditing) }
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state          = homeList,
            modifier       = Modifier.fillMaxSize().background(AppBackground),
            // Local tab: room at the end so the ↑ button never sits on the last train or "Next day's trains".
            contentPadding = PaddingValues(bottom = if (homeTab == HomeTab.MUMBAI_LOCAL) 170.dp else 24.dp)
        ) {
            item {
                val s = LocalStrings.current
                HeroSection(
                    eyebrow       = "",   // no "Where to today?" line
                    title         = s.homeTitle,
                    titleAccent   = s.homeAccent,
                    backgroundRes = if (homeTab == HomeTab.MUMBAI_LOCAL) R.drawable.hero_bg_local else R.drawable.hero_bg,
                    compact       = true
                )
            }

            item {
                TabbedSearchCard(
                    homeTab             = homeTab,
                    onTabChange         = { viewModel.setHomeTab(it) },
                    // TRAIN tab state
                    fromQuery           = fromQuery,
                    toQuery             = toQuery,
                    fromStation         = fromStation,
                    toStation           = toStation,
                    onFromQueryChange   = { viewModel.onFromQueryChange(it) },
                    onToQueryChange     = { viewModel.onToQueryChange(it) },
                    onSwap              = { viewModel.swapStations() },
                    onFindTrain         = {
                        keyboardController?.hide(); focusManager.clearFocus()
                        viewModel.searchBetween()
                    },
                    // MUMBAI LOCAL tab state
                    mlFromQuery         = mlFromQuery,
                    mlToQuery           = mlToQuery,
                    mlFromStation       = mlFromStation,
                    mlToStation         = mlToStation,
                    onMlFromQueryChange     = { mlViewModel.onFromQueryChange(it) },
                    onMlToQueryChange       = { mlViewModel.onToQueryChange(it) },
                    onMlSwap                = { mlViewModel.swapStations() },
                    onMlUseCurrentLocation  = mlUseLocation,
                    // TICKETS+ tab state
                    ticketsQuery        = query,
                    onTicketsQueryChange = { viewModel.onQueryChange(it) },
                    onTicketsSearch     = { keyboardController?.hide(); focusManager.clearFocus(); viewModel.search() },
                    modifier            = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)
                )
            }

            // MUMBAI LOCAL tab — ML station suggestions
            if (homeTab == HomeTab.MUMBAI_LOCAL && mlFromSuggestions.isNotEmpty() && !pinnedEditing) {
                item {
                    MlStationSuggestionsCard(
                        suggestions = mlFromSuggestions,
                        onSelect    = { station ->
                            keyboardController?.hide(); focusManager.clearFocus()
                            mlViewModel.onFromStationSelected(station)
                        },
                        modifier = Modifier.padding(horizontal = 18.dp).offset(y = (-6).dp)
                    )
                }
            }
            if (homeTab == HomeTab.MUMBAI_LOCAL && mlToSuggestions.isNotEmpty() && !pinnedEditing) {
                item {
                    MlStationSuggestionsCard(
                        suggestions = mlToSuggestions,
                        onSelect    = { station ->
                            keyboardController?.hide(); focusManager.clearFocus()
                            mlViewModel.onToStationSelected(station)
                        },
                        modifier = Modifier.padding(horizontal = 18.dp).offset(y = (-6).dp)
                    )
                }
            }

            // TRAIN tab — From station suggestions
            if (homeTab == HomeTab.TRAIN && fromSuggestions.isNotEmpty()) {
                item {
                    StationSuggestionsCard(
                        suggestions = fromSuggestions,
                        onSelect    = { station ->
                            keyboardController?.hide(); focusManager.clearFocus()
                            viewModel.onFromStationSelected(station)
                        },
                        modifier = Modifier.padding(horizontal = 18.dp).offset(y = (-6).dp)
                    )
                }
            }

            // TRAIN tab — To station suggestions
            if (homeTab == HomeTab.TRAIN && toSuggestions.isNotEmpty()) {
                item {
                    StationSuggestionsCard(
                        suggestions = toSuggestions,
                        onSelect    = { station ->
                            keyboardController?.hide(); focusManager.clearFocus()
                            viewModel.onToStationSelected(station)
                        },
                        modifier = Modifier.padding(horizontal = 18.dp).offset(y = (-6).dp)
                    )
                }
            }

            // TICKETS+ tab — station name typeahead
            if (homeTab == HomeTab.TICKETS_PLUS && stationSuggestions.isNotEmpty()) {
                item {
                    StationSuggestionsCard(
                        suggestions = stationSuggestions,
                        onSelect    = { station ->
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            viewModel.onStationSelected(station)
                        },
                        modifier = Modifier.padding(horizontal = 18.dp).offset(y = (-6).dp)
                    )
                }
            }

            // TICKETS+ tab — train name suggestions
            if (homeTab == HomeTab.TICKETS_PLUS && trainNameSuggestions.isNotEmpty()) {
                item {
                    TrainNameSuggestionsCard(
                        suggestions = trainNameSuggestions,
                        onSelect    = { train ->
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            viewModel.onTrainNameSelected(train)
                        },
                        modifier = Modifier.padding(horizontal = 18.dp).offset(y = (-6).dp)
                    )
                }
            }

            if (error != null) {
                item {
                    Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("⚠", color = AppOrange)
                        Spacer(Modifier.width(6.dp))
                        Text(error!!, fontSize = 13.sp, color = AppTitle)
                    }
                }
            }

            if (isLoading) {
                item {
                    Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = AppOrange, modifier = Modifier.size(32.dp))
                    }
                }
            } else if (pnrResult != null) {
                item {
                    PopularRightNowSection(
                        trains    = popularTrains,
                        isLoading = popularLoading,
                        onViewAll = onViewAll,
                        onTrainTap = { popularTrain ->
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            onNavigateToTrack(popularTrain.number, null)
                        }
                    )
                }
                item {
                    Box(Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) {
                        if (isPro) {
                            PNRBoardingCard(
                                pnr     = pnrResult!!,
                                isSaved = isTicketSaved,
                                onSave  = { viewModel.saveTicket() },
                                onTrack = { onNavigateToTrack(pnrResult!!.trainNumber, pnrResult) }
                            )
                        } else {
                            PNRBasicCard(
                                pnr     = pnrResult!!,
                                onTrack = { onNavigateToTrack(pnrResult!!.trainNumber, pnrResult) },
                                onUpgrade = { showPaywall = true }
                            )
                        }
                    }
                }
                item {
                    if (isPro) {
                        CoachMapCard(
                            coachPnrInput     = coachPnrInput,
                            coachPnrResult    = coachPnrResult,
                            isLoading         = coachPnrLoading,
                            onPnrChange       = { viewModel.onCoachPnrChange(it) },
                            onSearch          = { viewModel.searchCoachPnr() },
                            externalPnrResult = pnrResult
                        )
                    } else {
                        ProLockedCard(
                            title     = LocalStrings.current.proCoachFinder,
                            onUpgrade = { showPaywall = true },
                            modifier  = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
                        )
                    }
                }
                item {
                    com.yatrain.app.ui.components.AdBannerCarousel(
                        isPro    = isPro,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
            } else if (selectedStation != null) {
                item {
                    StationTrainsSection(
                        station    = selectedStation!!,
                        trains     = stationTrains,
                        isLoading  = stationTrainsLoading,
                        onTrainTap = { train ->
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            onNavigateToTrack(train.number, null)
                        },
                        onClear = { viewModel.clearStationSelection() }
                    )
                }
                item {
                    com.yatrain.app.ui.components.AdBannerCarousel(
                        isPro    = isPro,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
            } else if (results.isNotEmpty()) {
                items(results) { train ->
                    Box(Modifier.padding(horizontal = 18.dp, vertical = 5.dp)) {
                        TrainResultCard(
                            train = train,
                            onTap = { keyboardController?.hide(); focusManager.clearFocus(); viewModel.onTrainCardTapped(train) }
                        )
                    }
                }
                item {
                    com.yatrain.app.ui.components.AdBannerCarousel(
                        isPro    = isPro,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
            } else if (query.length >= 3 && pnrResult == null && error == null
                       && stationSuggestions.isEmpty() && selectedStation == null) {
                item {
                    val s = LocalStrings.current
                    Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                        Text(s.noTrainsFound, color = Zinc500)
                    }
                }
            } else if (stationSuggestions.isEmpty() && selectedStation == null) {
                if (homeTab == HomeTab.MUMBAI_LOCAL) {
                    item {
                        MumbaiLocalDepartureSection(
                            fromStation       = mlFromStation,
                            toStation         = mlToStation,
                            departures        = mlDepartures,
                            routeOptions      = mlRouteOptions,
                            isLoadingLive     = mlIsLoadingLive,
                            boardLabel        = mlBoardLabel,
                            awaitingLocation  = mlAwaitingLoc,
                            selectedDeparture = mlSelectedDeparture,
                            boardError        = mlBoardError,
                            onAutoRefresh     = { mlViewModel.refreshIfNeeded() },
                            vm                = mlViewModel,
                            onSelectDeparture = { mlViewModel.selectDeparture(it) },
                            onSelectRoute     = { mlViewModel.selectRoute(it) },
                            onTrackLive       = { row ->
                                val at   = mlFromStation
                                val dest = mlToStation?.let { "${it.code}|${it.name}" }
                                if (at != null) onTrackTrainOnMap("${at.code}|${at.name}", "${row.toCode}|${row.terminus}", row.departure, row.number, dest)
                                else onNavigateToLocal()
                            },
                            onTrackLiveDep    = { dep ->
                                val at = mlFromStation
                                if (at != null) onTrackTrainOnMap("${at.code}|${at.name}", "${dep.destinationCode}|${dep.destination}", dep.departureStr, dep.trainNumber, null)
                                else onNavigateToLocal()
                            },
                            onLiveTrainsTap   = {

                                keyboardController?.hide(); focusManager.clearFocus()
                                val hasPerm = ContextCompat.checkSelfPermission(
                                    context, Manifest.permission.ACCESS_COARSE_LOCATION
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasPerm) {
                                    mlViewModel.startLiveTrains()
                                    tryGetMlLocation()
                                } else {
                                    mlViewModel.startLiveTrains()
                                    mlLocationLauncher.launch(arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    ))
                                }
                            }
                        )
                    }
                    item {
                        com.yatrain.app.ui.components.AdBannerCarousel(
                            isPro    = isPro,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                } else {
                    if (homeTab == HomeTab.TRAIN) item {
                        ExpressNowList(expressVm) { no ->
                            keyboardController?.hide(); focusManager.clearFocus()
                            onNavigateToTrack(no, null)
                        }
                    }
                    item {
                        ProBannerCard(
                            viewModel = subViewModel,
                            onTap     = { showPaywall = true },
                            modifier  = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                        )
                    }
                    item {
                        PopularRightNowSection(
                            trains    = popularTrains,
                            isLoading = popularLoading,
                            onViewAll = onViewAll,
                            onTrainTap = { popularTrain ->
                                keyboardController?.hide()
                                focusManager.clearFocus()
                                onNavigateToTrack(popularTrain.number, null)
                            }
                        )
                    }
                    item { YourTicketCard() }
                    item {
                        if (isPro) {
                            CoachMapCard(
                                coachPnrInput  = coachPnrInput,
                                coachPnrResult = coachPnrResult,
                                isLoading      = coachPnrLoading,
                                onPnrChange    = { viewModel.onCoachPnrChange(it) },
                                onSearch       = { viewModel.searchCoachPnr() }
                            )
                        } else {
                            ProLockedCard(
                                title     = LocalStrings.current.proCoachFinder,
                                onUpgrade = { showPaywall = true },
                                modifier  = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
                            )
                        }
                    }
                    item {
                        com.yatrain.app.ui.components.AdBannerCarousel(
                            isPro    = isPro,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // Scrolled down the local board: From ⇄ To stays at the top…
        androidx.compose.animation.AnimatedVisibility(
            visible  = searchPinned,
            enter    = androidx.compose.animation.slideInVertically { -it } + androidx.compose.animation.fadeIn(),
            exit     = androidx.compose.animation.slideOutVertically { -it } + androidx.compose.animation.fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            // Usable where it is: type in it, pick a station from its own list — the board stays put.
            PinnedLocalSearch(
                from = mlFromQuery, to = mlToQuery, canSwap = mlToStation != null,
                onFromChange = { mlViewModel.onFromQueryChange(it) },
                onToChange = { mlViewModel.onToQueryChange(it) },
                fromSuggestions = mlFromSuggestions, toSuggestions = mlToSuggestions,
                onPickFrom = { keyboardController?.hide(); focusManager.clearFocus(); mlViewModel.onFromStationSelected(it) },
                onPickTo = { keyboardController?.hide(); focusManager.clearFocus(); mlViewModel.onToStationSelected(it) },
                onEditing = { pinnedEditing = it },
                onSwap = { mlViewModel.swapStations() }, onUseLocation = mlUseLocation)
        }
        // …and ↑ goes back to the top.
        androidx.compose.animation.AnimatedVisibility(
            visible  = searchPinned,
            enter    = androidx.compose.animation.scaleIn() + androidx.compose.animation.fadeIn(),
            exit     = androidx.compose.animation.scaleOut() + androidx.compose.animation.fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 112.dp)
        ) {
            val label = tr("ml.back_to_top")
            Box(Modifier.size(46.dp).shadow(6.dp, CircleShape).clip(CircleShape).background(AppNavy)
                    .clickable(onClickLabel = label) { scope.launch { homeList.animateScrollToItem(0) } }
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.KeyboardArrowUp, null, tint = Color.White, modifier = Modifier.size(28.dp))
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier  = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)
        )
    }

    if (showPaywall) {
        ProPaywallSheet(viewModel = subViewModel, onDismiss = { showPaywall = false })
    }

    // Every train card opens the journey details screen.
    mlSelectedDeparture?.let { selDep ->
        val syntheticRoute = remember(selDep, mlFromStation) { mlFromStation?.let { selDep.toRouteOption(it) } }
        if (syntheticRoute != null) {
            MlRouteDetailSheet(
                route      = syntheticRoute,
                nowMins    = currentDayMinutes(),
                onDismiss  = { mlViewModel.clearSelectedDeparture() },
                onSeeOnMap = { r -> onSeeRouteOnMap(r.mapLink()) }   // the journey path, with this train highlighted
            )
        } else {
            // Destination not on the local network at all: nothing to show, so don't leave a dead selection.
            LaunchedEffect(selDep) { mlViewModel.clearSelectedDeparture() }
        }
    }

    mlSelectedRoute?.let { selRoute ->
        MlRouteDetailSheet(
            route           = selRoute,
            allRouteOptions = mlRouteOptions,
            nowMins         = currentDayMinutes(),
            onDismiss = { mlViewModel.clearSelectedRoute() },
            // The route option on screen when tapped (passed in), drawn exactly: same changes, its train highlighted.
            onSeeOnMap = { r -> onSeeRouteOnMap(r.mapLink()) },
            onPlanJourney = {
                val r = selRoute    // captured: onDismiss() clears the selection before this runs
                onSeeRouteOnMap(r.mapLink() + ("plan" to "1"))
            }
        )
    }
}

/** "FROM" → "From": the label as ghost text (other languages' labels are already in sentence form). */
private fun ghostLabel(label: String, lang: String): String =
    if (lang == "en") label.lowercase().replaceFirstChar { it.uppercase() } else label

/** The compact From ⇄ To bar pinned at the top while the local board is scrolled (as iOS).
 *  Its fields are real: typing shows suggestions under them, so the board never jumps back to the top. */
@Composable
private fun PinnedLocalSearch(from: String, to: String, canSwap: Boolean,
                              onFromChange: (String) -> Unit, onToChange: (String) -> Unit,
                              fromSuggestions: List<MlStation>, toSuggestions: List<MlStation>,
                              onPickFrom: (MlStation) -> Unit, onPickTo: (MlStation) -> Unit,
                              onEditing: (Boolean) -> Unit,
                              onSwap: () -> Unit, onUseLocation: () -> Unit) {
    val s = LocalStrings.current
    var fromFocused by remember { mutableStateOf(false) }
    var toFocused by remember { mutableStateOf(false) }
    LaunchedEffect(fromFocused, toFocused) { onEditing(fromFocused || toFocused) }
    DisposableEffect(Unit) { onDispose { onEditing(false) } }
    Column(Modifier.fillMaxWidth().shadow(8.dp).background(Color.White)
        .windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StationInputField(query = from, label = s.fromLabel, hint = ghostLabel(s.fromLabel, s.langCode),
                onChange = onFromChange, ghost = true,
                modifier = Modifier.weight(1f).onFocusChanged { fromFocused = it.hasFocus })
            Box(Modifier.size(34.dp).clip(CircleShape).background(if (canSwap) AppNavy else Color(0xFF9CA3AF))
                .clickable(enabled = canSwap, onClick = onSwap), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.SwapHoriz, null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
            StationInputField(query = to, label = s.toLabel, hint = ghostLabel(s.toLabel, s.langCode),
                onChange = onToChange, ghost = true,
                modifier = Modifier.weight(1f).onFocusChanged { toFocused = it.hasFocus })
        }
        Spacer(Modifier.height(8.dp))
        val list = when { fromFocused -> fromSuggestions; toFocused -> toSuggestions; else -> emptyList() }
        if (list.isNotEmpty()) {
            Box(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                MlStationSuggestionsCard(suggestions = list, onSelect = { if (fromFocused) onPickFrom(it) else onPickTo(it) })
            }
        } else if (!fromFocused && !toFocused) {
            Row(Modifier.clip(RoundedCornerShape(50.dp)).background(Color(0xFFEEF2FF)).clickable(onClick = onUseLocation)
                .padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(Icons.Filled.LocationOn, null, tint = AppNavy, modifier = Modifier.size(14.dp))
                Text(s.mlUseCurrentLocation, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AppNavy)
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Search pill
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun SearchPill(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .shadow(16.dp, RoundedCornerShape(50.dp))
            .clip(RoundedCornerShape(50.dp))
            .background(Color.White)
    ) {
        Icon(Icons.Filled.Search, null, tint = Color(0xFF9CA3AF), modifier = Modifier.padding(start = 18.dp).size(20.dp))
        BasicTextField(
            value           = query,
            onValueChange   = onQueryChange,
            singleLine      = true,
            textStyle       = TextStyle(fontSize = 14.sp, color = Color(0xFF1F2937)),
            cursorBrush     = SolidColor(AppNavy),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            modifier        = Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 17.dp),
            decorationBox   = { inner ->
                Box {
                    if (query.isEmpty()) {
                        Text(LocalStrings.current.searchHint, fontSize = 14.sp, color = Color(0xFF9CA3AF), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    inner()
                }
            }
        )
        if (query.isNotEmpty()) {
            IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Filled.Clear, null, tint = Color(0xFFD1D5DB), modifier = Modifier.size(18.dp))
            }
        } else {
            Spacer(Modifier.width(12.dp))
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Tabbed search card  (Train  |  Ticket+)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun TabbedSearchCard(
    homeTab: HomeTab,
    onTabChange: (HomeTab) -> Unit,
    // TRAIN tab
    fromQuery: String,
    toQuery: String,
    fromStation: StationInfo?,
    toStation: StationInfo?,
    onFromQueryChange: (String) -> Unit,
    onToQueryChange: (String) -> Unit,
    onSwap: () -> Unit,
    onFindTrain: () -> Unit,
    // MUMBAI LOCAL tab
    mlFromQuery: String = "",
    mlToQuery: String = "",
    mlFromStation: MlStation? = null,
    mlToStation: MlStation? = null,
    onMlFromQueryChange: (String) -> Unit = {},
    onMlToQueryChange: (String) -> Unit = {},
    onMlSwap: () -> Unit = {},
    onMlUseCurrentLocation: () -> Unit = {},
    // TICKETS+ tab
    ticketsQuery: String,
    onTicketsQueryChange: (String) -> Unit,
    onTicketsSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val navGradient = Brush.linearGradient(colors = listOf(Color(0xFF173573), Color(0xFF13264D)))
    val s = LocalStrings.current
    Card(
        modifier  = modifier,
        shape     = RoundedCornerShape(20.dp),
        colors    = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(10.dp)
    ) {
        Column(Modifier.padding(14.dp)) {
            // ── Tab row ──────────────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50.dp))
                    .background(Color(0xFFF1F3F6)),
                horizontalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                listOf(
                    Triple(HomeTab.MUMBAI_LOCAL, s.tabMumbaiLocal, Icons.Outlined.Tram),
                    Triple(HomeTab.TRAIN,        s.tabTrain,       Icons.Outlined.DirectionsRailway),
                    Triple(HomeTab.TICKETS_PLUS, s.tabTicketPlus,  Icons.Outlined.ConfirmationNumber)
                ).forEach { (tab, label, icon) ->
                    val selected = homeTab == tab
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50.dp))
                            .background(if (selected) navGradient else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onTabChange(tab) }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (selected) Color.White else AppNavy,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (selected) Color.White else AppNavy)
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            if (homeTab == HomeTab.MUMBAI_LOCAL) {
                // ── MUMBAI LOCAL tab: ML-scoped From / swap / To ─────────────
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StationInputField(
                        query    = mlFromQuery,
                        label    = s.fromLabel,
                        hint     = ghostLabel(s.fromLabel, s.langCode),
                        onChange = onMlFromQueryChange,
                        modifier = Modifier.weight(1f),
                        ghost    = true
                    )
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(AppNavy)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null, onClick = onMlSwap
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.SwapHoriz, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    StationInputField(
                        query    = mlToQuery,
                        label    = s.toLabel,
                        hint     = ghostLabel(s.toLabel, s.langCode),
                        onChange = onMlToQueryChange,
                        modifier = Modifier.weight(1f),
                        ghost    = true
                    )
                }
                // ── Use current location chip ─────────────────────────────────
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication        = null,
                            onClick           = onMlUseCurrentLocation
                        )
                        .background(Color(0xFFEEF2FF))
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        Icons.Filled.LocationOn,
                        contentDescription = null,
                        tint     = AppNavy,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        s.mlUseCurrentLocation,
                        fontSize   = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color      = AppNavy
                    )
                }
            } else if (homeTab == HomeTab.TRAIN) {
                // ── TRAIN tab: From / swap / To ──────────────────────────────
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StationInputField(
                        query     = fromQuery,
                        label     = s.fromLabel,
                        hint      = s.stationCodeHint,
                        onChange  = onFromQueryChange,
                        modifier  = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(AppNavy)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null, onClick = onSwap
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.SwapHoriz, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    StationInputField(
                        query       = toQuery,
                        label       = s.toLabel,
                        hint        = s.stationCodeHint,
                        onChange    = onToQueryChange,
                        imeAction   = ImeAction.Search,
                        onImeAction = onFindTrain,
                        modifier    = Modifier.weight(1f)
                    )
                }
            } else {
                // ── TICKETS+ tab: single query field ─────────────────────────
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFF1F3F6))
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                ) {
                    BasicTextField(
                        value           = ticketsQuery,
                        onValueChange   = onTicketsQueryChange,
                        singleLine      = true,
                        textStyle       = TextStyle(fontSize = 14.sp, color = Color(0xFF1F2937)),
                        cursorBrush     = SolidColor(AppNavy),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onTicketsSearch() }),
                        modifier        = Modifier.weight(1f).padding(vertical = 13.dp),
                        decorationBox   = { inner ->
                            Box {
                                if (ticketsQuery.isEmpty()) Text(LocalStrings.current.searchHint, fontSize = 14.sp, color = Color(0xFF9CA3AF), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                inner()
                            }
                        }
                    )
                    IconButton(
                        onClick  = { onTicketsQueryChange("") },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Filled.Clear, null,
                            tint     = if (ticketsQuery.isNotEmpty()) Color(0xFFB0B7C3) else Color(0xFFD8DCE5),
                            modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun StationInputField(
    query: String,
    label: String,
    hint: String,
    onChange: (String) -> Unit,
    imeAction: ImeAction = ImeAction.Next,
    onImeAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    /** From / To as the ghost text: one line, no label above, so a shorter field (Local tab, as iOS). */
    ghost: Boolean = false
) {
    val borderColor = if (query.isNotEmpty()) AppNavy.copy(alpha = 0.5f) else Color(0xFFE5E7EB)
    if (ghost) {
        Row(modifier.clip(RoundedCornerShape(12.dp)).border(1.dp, borderColor, RoundedCornerShape(12.dp))
                .background(Color.White).padding(start = 10.dp, end = 4.dp, top = 11.dp, bottom = 11.dp)
                .semantics { contentDescription = label },
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.LocationOn, null, tint = AppNavy, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
            BasicTextField(
                value = query, onValueChange = onChange, singleLine = true,
                textStyle = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF1F2937)),
                cursorBrush = SolidColor(AppNavy),
                keyboardOptions = KeyboardOptions(imeAction = imeAction),
                keyboardActions = KeyboardActions(onSearch = { onImeAction?.invoke() }, onDone = { onImeAction?.invoke() },
                    onGo = { onImeAction?.invoke() }),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    Box { if (query.isEmpty()) Text(hint, fontSize = 14.sp, color = Color(0xFF9CA3AF), maxLines = 1); inner() }
                })
            if (query.isNotEmpty()) Icon(Icons.Filled.Clear, contentDescription = "Clear", tint = Color(0xFFB0B7C3),
                modifier = Modifier.size(18.dp).clickable(interactionSource = remember { MutableInteractionSource() },
                    indication = null) { onChange("") })
            Spacer(Modifier.width(2.dp))
        }
        return
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .background(Color.White)
            .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Icon(Icons.Outlined.LocationOn, null, tint = AppNavy, modifier = Modifier.size(12.dp))
            Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = AppNavy, letterSpacing = 0.5.sp)
        }
        Row(
            modifier          = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicTextField(
                value           = query,
                onValueChange   = onChange,
                singleLine      = true,
                textStyle       = TextStyle(fontSize = 13.sp, color = Color(0xFF1F2937)),
                cursorBrush     = SolidColor(AppNavy),
                keyboardOptions = KeyboardOptions(imeAction = imeAction),
                keyboardActions = KeyboardActions(
                    onSearch = { onImeAction?.invoke() },
                    onDone   = { onImeAction?.invoke() },
                    onGo     = { onImeAction?.invoke() }
                ),
                modifier        = Modifier.weight(1f),
                decorationBox   = { inner ->
                    Box {
                        if (query.isEmpty()) Text(hint, fontSize = 12.sp, color = Color(0xFF9CA3AF))
                        inner()
                    }
                }
            )
            Icon(
                Icons.Filled.Clear,
                contentDescription = "Clear",
                tint     = if (query.isNotEmpty()) Color(0xFFB0B7C3) else Color(0xFFD8DCE5),
                modifier = Modifier
                    .size(18.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onChange("") }
            )
            Spacer(Modifier.width(2.dp))
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Between-station results view
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun BetweenResultsView(
    fromName: String,
    toName: String,
    fromCode: String = "",
    toCode: String = "",
    trains: List<BetweenTrain>,
    isLoading: Boolean,
    error: String?,
    onTrainTap: (BetweenTrain) -> Unit,
    onBack: () -> Unit,
    isPro: Boolean = false
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
    ) {
        // Header
        Row(
            modifier          = Modifier
                .fillMaxWidth()
                .background(Color.White)
                .padding(horizontal = 8.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.ArrowBack, null, tint = AppNavy)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text       = "${fromName.uppercase()} → ${toName.uppercase()}",
                    fontSize   = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color      = AppNavy,
                    maxLines   = 1,
                    overflow   = TextOverflow.Ellipsis
                )
                if (!isLoading && trains.isNotEmpty()) {
                    Text("${trains.size} ${LocalStrings.current.trainsFound}", fontSize = 12.sp, color = AppMuted)
                }
            }
        }

        HorizontalDivider(color = AppBorder, thickness = 0.5.dp)

        when {
            isLoading && trains.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AppOrange, modifier = Modifier.size(36.dp))
                }
            }
            error != null && trains.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("⚠", fontSize = 32.sp)
                        Text(error, fontSize = 14.sp, color = AppTitle, textAlign = TextAlign.Center,
                             modifier = Modifier.padding(horizontal = 32.dp))
                    }
                }
            }
            else -> {
                LazyColumn(
                    contentPadding        = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement   = Arrangement.spacedBy(10.dp)
                ) {
                    // Google ad banners (IRCTC booking hand-off removed, as on iOS)
                    item { com.yatrain.app.ui.components.AdBannerCarousel(isPro = isPro) }
                    items(trains) { train ->
                        BetweenTrainCard(train = train, onTap = { onTrainTap(train) }) {
                            // ♡ favourite + recurring alerts (same as iOS)
                            com.yatrain.app.ui.screens.favourites.FavouriteHeartButton(train.number) {
                                val labels = listOf("M", "T", "W", "Th", "F", "Sa", "Su")
                                com.yatrain.app.services.favourites.FavouriteTrain(
                                    number = train.number, name = train.name,
                                    fromCode = fromCode.ifBlank { train.sourceCode }, fromName = fromName.ifBlank { train.source },
                                    toCode = toCode.ifBlank { train.destinationCode }, toName = toName.ifBlank { train.destination },
                                    departure = train.departureTime, arrival = train.arrivalTime,
                                    runningDays = if (train.runsOn.isEmpty()) emptyList() else labels.map { it in train.runsOn })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IrctcBookingCard(
    fromCode: String,
    toCode:   String,
    fromName: String,
    toName:   String,
    context:  android.content.Context
) {
    val irctcUrl = buildString {
        append("https://www.irctc.co.in/nget/train-search")
        if (fromCode.isNotBlank() && toCode.isNotBlank()) {
            append("?srcStn=${Uri.encode(fromCode)}&destStn=${Uri.encode(toCode)}")
        }
    }
    Card(
        modifier  = Modifier.fillMaxWidth(),
        shape     = RoundedCornerShape(14.dp),
        colors    = CardDefaults.cardColors(containerColor = Color(0xFFFFF8F0)),
        border    = BorderStroke(1.dp, Color(0xFFFFD580)),
        elevation = CardDefaults.cardElevation(0.dp)
    ) {
        Row(
            modifier          = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    "Book Reserved Seat",
                    fontSize   = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color      = Color(0xFF7B4F00)
                )
                Text(
                    "Sleeper · 3AC · 2AC · Tatkal · ${fromName.uppercase()} → ${toName.uppercase()}",
                    fontSize = 11.sp,
                    color    = Color(0xFFB87333),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(10.dp))
            Button(
                onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(irctcUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                },
                shape  = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF8C00), contentColor = Color.White)
            ) {
                Text("Book on IRCTC", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun BetweenTrainCard(train: BetweenTrain, onTap: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Card(
        modifier  = Modifier.fillMaxWidth(),
        shape     = RoundedCornerShape(14.dp),
        colors    = CardDefaults.cardColors(containerColor = AppCard),
        border    = BorderStroke(1.dp, AppBorder),
        elevation = CardDefaults.cardElevation(2.dp),
        onClick   = onTap
    ) {
        Row(
            modifier          = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // Row 1: Train number + time badge
                Row(
                    modifier              = Modifier.fillMaxWidth(),
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text       = train.number,
                        fontSize   = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color      = AppNavy
                    )
                    if (train.departureTime.isNotBlank() || train.arrivalTime.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFFF1F3F6))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text     = "${train.departureTime.ifBlank { "?" }} → ${train.arrivalTime.ifBlank { "?" }}",
                                fontSize = 11.sp,
                                color    = AppMuted,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
                // Row 2: Train name · From → To
                Text(
                    text     = "${train.name.localTrainName()} · ${train.source.ifBlank { train.sourceCode }} → ${train.destination.ifBlank { train.destinationCode }}",
                    fontSize = 12.sp,
                    color    = AppMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                // Row 3: Running day chips (active days only)
                if (train.runsOn.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        train.runsOn.forEach { day ->
                            Box(
                                modifier         = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(AppNavy)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(day, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }
                    }
                }
                // Row 4: where the train is right now
                TrainNowLine(train.number, train.name.localTrainName().ifBlank { train.number }, minsAway = null)
            }
            Spacer(Modifier.width(4.dp))
            trailing()   // ♡ replaces the chevron (the whole card still opens the train)
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Popular Right Now
// ─────────────────────────────────────────────────────────────────────────────

data class PopularTrain(
    val number: String,
    val name: String,
    val from: String,
    val to: String,
    val departure: String = "",
    val arrival: String = "",
    val delayMinutes: Int = 0
)

@Composable
private fun PopularRightNowSection(
    trains: List<PopularTrain>,
    isLoading: Boolean,
    onViewAll: () -> Unit = {},
    onTrainTap: (PopularTrain) -> Unit
) {
    val s = LocalStrings.current
    Column {
        Row(
            modifier              = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment     = Alignment.CenterVertically
        ) {
            Text(s.popularRightNow, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = AppMuted)
            Text(
                text     = s.viewAll,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color    = AppTitle,
                modifier = Modifier.clickable(onClick = onViewAll)
            )
        }
        if (isLoading && trains.isEmpty()) {
            LazyRow(
                contentPadding        = PaddingValues(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(5) { PopularTrainShimmer() }
            }
        } else {
            LazyRow(
                contentPadding        = PaddingValues(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(trains) { train ->
                    PopularTrainCard(train = train, onClick = { onTrainTap(train) })
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PopularTrainShimmer() {
    val infiniteTransition = rememberInfiniteTransition(label = "shimmer")
    val alpha by infiniteTransition.animateFloat(
        initialValue  = 0.3f,
        targetValue   = 0.7f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label         = "shimmerAlpha"
    )
    Box(
        modifier = Modifier
            .width(220.dp)
            .height(72.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(AppCard.copy(alpha = alpha))
    )
}

@Composable
private fun PopularTrainCard(train: PopularTrain, onClick: () -> Unit) {
    Card(
        modifier  = Modifier.width(220.dp),
        shape     = RoundedCornerShape(14.dp),
        colors    = CardDefaults.cardColors(containerColor = AppCard),
        border    = BorderStroke(1.dp, AppBorder),
        elevation = CardDefaults.cardElevation(2.dp),
        onClick   = onClick
    ) {
        Row(
            modifier          = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier         = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(AppNavy.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.DirectionsRailway, null, tint = AppNavy, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(train.number, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = AppTitle)
                    if (train.delayMinutes > 0) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(AppOrange)
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        ) {
                            Text("+${train.delayMinutes}m", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                }
                Text(train.name.localTrainName(), fontSize = 12.sp, color = AppBody, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${train.from} → ${train.to}", fontSize = 11.sp, color = Zinc500, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Outlined.ChevronRight, null, tint = AppOrange, modifier = Modifier.size(18.dp))
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Your Ticket card
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun YourTicketCard() {
    Card(
        modifier  = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
        shape     = RoundedCornerShape(16.dp),
        colors    = CardDefaults.cardColors(containerColor = AppCard),
        border    = BorderStroke(1.5.dp, Zinc200),
        elevation = CardDefaults.cardElevation(0.dp)
    ) {
        Row(
            modifier          = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier         = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(AppNavy.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.ConfirmationNumber, null, tint = AppNavy, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(LocalStrings.current.yourTicket, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = AppNavy)
                Text(LocalStrings.current.yourTicketSub, fontSize = 12.sp, color = Zinc500)
            }
            Icon(Icons.Filled.Search, null, tint = Zinc400, modifier = Modifier.size(20.dp))
        }
    }
    Spacer(Modifier.height(12.dp))
}

// ─────────────────────────────────────────────────────────────────────────────
//  Mumbai Local departure board
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun MumbaiLocalDepartureSection(
    fromStation: MlStation?,
    toStation: MlStation? = null,
    departures: List<MlDeparture>,
    routeOptions: List<MlRouteOption> = emptyList(),
    isLoadingLive: Boolean,
    boardLabel: MlBoardLabel,
    awaitingLocation: Boolean,
    onLiveTrainsTap: () -> Unit,
    selectedDeparture: MlDeparture? = null,
    onSelectDeparture: (MlDeparture) -> Unit = {},
    onSelectRoute: (MlRouteOption) -> Unit = {},
    onTrackLive: ((LocalTrainRow) -> Unit)? = null,
    onTrackLiveDep: ((MlDeparture) -> Unit)? = null,
    boardError: String? = null,
    onAutoRefresh: () -> Unit = {},
    vm: MumbaiLocalViewModel? = null
) {
    // Live board refreshes every 5 min, only while this section is on screen (RailRadar's quota is
    // monthly; the countdowns still move every 30 s without a request)
    LaunchedEffect(fromStation?.code) {
        if (fromStation == null) return@LaunchedEffect
        while (true) { delay(300_000L); onAutoRefresh() }
    }
    val s        = LocalStrings.current
    val ledAmber = Color(0xFFFFB300)
    val ledGreen = Color(0xFF00E676)
    val boardBg  = Color(0xFF0A0A0A)
    var nowMins  by remember { mutableIntStateOf(currentDayMinutes()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            nowMins = currentDayMinutes()
        }
    }

    val boardLabelText = when (val lbl = boardLabel) {
        is MlBoardLabel.PickStation -> s.mlPickStation
        is MlBoardLabel.Live        -> "Live · ${lbl.stationName} · ${s.mlUpdatedAt} ${lbl.hhmm}"
        is MlBoardLabel.Route       -> "${lbl.fromName}  →  ${lbl.toName}"
        is MlBoardLabel.Stale       -> "${lbl.stationName}  ·  ${s.mlShowingLastUpdate}"
        is MlBoardLabel.LoadError   -> "${lbl.stationName}  ·  ${s.mlCouldntLoad}"
        is MlBoardLabel.Timetable   -> "${lbl.stationName}  ·  ${tr("bw.timetable")}"
    }

    Column(modifier = Modifier.padding(horizontal = 18.dp)) {
        // Live trains | ◎ Dadar · Updated 1:16 PM   (⟳) — as the iOS design
        run {
            val (place, status) = when (val lbl = boardLabel) {
                is MlBoardLabel.PickStation -> "" to s.mlPickStation
                is MlBoardLabel.Live        -> lbl.stationName to trf("ml.updated", lbl.hhmm.to12Hour()).replaceFirstChar { it.uppercase() }
                is MlBoardLabel.Route       -> "${lbl.fromName} → ${lbl.toName}" to ""
                is MlBoardLabel.Stale       -> lbl.stationName to s.mlShowingLastUpdate
                is MlBoardLabel.LoadError   -> lbl.stationName to s.mlCouldntLoad
                is MlBoardLabel.Timetable   -> lbl.stationName to tr("bw.timetable")
            }
            val spinning = isLoadingLive || awaitingLocation || (vm?.refreshing?.collectAsState()?.value == true)
            LiveTrainsHeader(place, status, spinning, if (fromStation != null) s.mlRefreshBtn else s.mlLiveTrainsButton) {
                // Always tappable: every tap re-reads location (if automatic), the clock and the server.
                if (vm != null && fromStation != null) vm.refreshNow(onLiveTrainsTap) else onLiveTrainsTap()
            }
        }

        if (fromStation == null) {
            Box(
                modifier         = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(boardBg).height(120.dp),
                contentAlignment = Alignment.Center
            ) {
                if (awaitingLocation || isLoadingLive) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier    = Modifier.size(22.dp),
                            color       = ledAmber.copy(0.8f),
                            strokeWidth = 2.dp
                        )
                        Text(
                            s.mlDetectingLocation,
                            fontFamily = LedFontFamily,
                            color      = ledAmber.copy(0.7f),
                            fontSize   = 15.sp
                        )
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            s.mlEnterDeparture,
                            fontFamily = LedFontFamily,
                            color      = ledAmber.copy(0.6f),
                            fontSize   = 16.sp,
                            textAlign  = TextAlign.Center,
                            modifier   = Modifier.padding(horizontal = 16.dp)
                        )
                        Text(
                            s.mlTapLiveTrains,
                            fontFamily = LedFontFamily,
                            color      = ledAmber.copy(0.4f),
                            fontSize   = 13.sp,
                            textAlign  = TextAlign.Center,
                            modifier   = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }
            }
        } else if (vm != null) {
            // ── iOS parity: time chip, sort, fast/slow, list (default) ⇄ indicator ─────
            val listMode = rememberLocalListMode()
            val picked by vm.pickedTime.collectAsState()
            val speedSel by vm.speed.collectAsState()
            val acSel by vm.acOnly.collectAsState()
            val nextSel by vm.nextOnly.collectAsState()
            val mineSel by vm.myTrainsOnly.collectAsState()
            val favs by com.yatrain.app.services.favourites.TrainFavouritesStore.favourites.collectAsState()
            // My Trains: the saved trains only (live, or at their saved times later today).
            val boardDeps = if (mineSel) myTrainsBoard(departures, favs, fromStation) else departures
            var lineFilter by remember(fromStation.code) { mutableStateOf<MlLine?>(null) }
            val ctx = remember(fromStation.code) { speedCtx(fromStation) }
            val transHarbour = remember(fromStation.code) {
                netStationFor(fromStation)?.lines?.let { com.yatrain.app.services.local.NetLine.TRANSHARBOUR in it && com.yatrain.app.services.local.NetLine.HARBOUR !in it } == true }
            val boardLines = if (toStation != null) listOf(fromStation.line)
                else departures.map { it.line }.distinct().sortedBy { it.ordinal }.ifEmpty { listOf(fromStation.line) }
            // The whole day (as iOS): where the list opens, which day, and the next day's button.
            val jump by vm.jumpToken.collectAsState()
            val dayOffset = remember(picked) { vm.dayOffset() }
            val anchorMs = picked ?: remember(nowMins) { System.currentTimeMillis() }
            val dayView = DayView(anchorMs = anchorMs, liveDay = dayOffset == 0, nowLine = picked == null,
                hourHeaders = vm.sort.collectAsState().value == BwSort.NEXT,
                resetKey = Triple(fromStation.code, toStation?.code, jump),
                onNextDay = if (dayOffset < com.yatrain.app.services.local.MumbaiTimetable.MAX_DAYS - 1) vm::showNextDay else null)
            // A new day or time from the bottom of the list: back up to the toolbar.
            val toolbarReq = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
            var seenJump by remember { mutableIntStateOf(jump) }
            LaunchedEffect(jump) { if (jump != seenJump) { seenJump = jump; toolbarReq.bringIntoView() } }
            Box(Modifier.bringIntoViewRequester(toolbarReq)) {
                LocalToolbar(vm, isRoute = toStation != null, listMode = listMode, lines = boardLines, transHarbour = transHarbour,
                    lineFilter = lineFilter, onLine = { lineFilter = it })
            }
            if (toStation != null) {
                val present by vm.speedsPresent.collectAsState()
                val acPresent by vm.acPresent.collectAsState()
                LocalFilterRow(vm, present - BwSpeed.ALL, acPresent)
            } else {
                val onLine = departures.filter { lineFilter == null || it.line == lineFilter }
                LocalFilterRow(vm, onLine.map { it.speedAt(ctx) }.toSet() - BwSpeed.ALL, onLine.any { it.isAc })
            }
            if (dayOffset > 0) Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Outlined.CalendarMonth, null, tint = AppOrange, modifier = Modifier.size(16.dp).padding(top = 1.dp))
                Spacer(Modifier.width(8.dp))
                Text(trf("ml.day_note", dayTitle(vm.serviceDate(), s.langCode)), fontSize = 12.5.sp, color = Color(0xFF4B5563))
            }
            if (mineSel) {
                // My Trains: every saved train, from any station and on any line (not just this board's).
                MyTrainsList(favs, onTrackLive = onTrackLive, onOpen = { row: LocalTrainRow, from: MlStation, to: MlStation ->
                    val depMins = row.departure.replace(".", ":").split(":").let { p ->
                        ((p.getOrNull(0)?.toIntOrNull() ?: 0) % 24) * 60 + (p.getOrNull(1)?.take(2)?.toIntOrNull() ?: 0) }
                    val dur = row.durationMin ?: travelTimeBetween(from.code, to.code, from.line) ?: networkRideMins(from.code, to.code) ?: 0
                    onSelectRoute(MlRouteOption(from = from, to = to,
                        segments = listOf(MlRouteSegment.Train(MlRouteLeg(
                            fromCode = from.code, fromName = from.name, toCode = to.code, toName = to.name, line = from.line,
                            departureMins = depMins, arrivalMins = depMins + dur, platform = 0,
                            isFast = when (row.speed) { BwSpeed.FAST -> true; BwSpeed.SLOW -> false; else -> null },
                            trainNumber = row.number, delayMinutes = 0, terminus = row.terminus.takeIf { it.isNotBlank() }))),
                        totalMins = dur, firstDepartureMins = depMins))
                })
            } else if (toStation != null) {
                val rows by vm.betweenRows.collectAsState()
                val bwLoading by vm.betweenLoading.collectAsState()
                // Build the route option directly from the already-resolved fromStation/toStation so
                // the live code stored in row.toCode doesn't cause a lookup miss in toRouteOption.
                val openRow = openRow@{ row: LocalTrainRow ->
                    // A train for the first leg of a journey with changes: open the whole journey.
                    if (row.changeAt != null) { routeOptions.firstOrNull()?.let { onSelectRoute(it) }; return@openRow }
                    val p = row.departure.replace(".", ":").split(":")
                    val depMins = ((p.getOrNull(0)?.toIntOrNull() ?: 0) % 24) * 60 + (p.getOrNull(1)?.take(2)?.toIntOrNull() ?: 0)
                    // Travel time: the train's own timetable, else the offline pattern; if neither is
                    // known, open the best journey option rather than show arrival == departure.
                    // A Central train from "Dadar (WR)" boards at Dadar (CR): use the entries on the train's line.
                    val (bFrom, bTo) = mlDirectPair(fromStation, toStation)
                    val dur = row.durationMin
                        ?: travelTimeBetween(bFrom.code, bTo.code, bFrom.line)
                        ?: networkRideMins(bFrom.code, bTo.code)
                        ?: run { routeOptions.firstOrNull()?.let { onSelectRoute(it) }; return@openRow }
                    val leg = MlRouteLeg(
                        fromCode = bFrom.code, fromName = bFrom.name,
                        toCode   = bTo.code,   toName   = bTo.name,
                        line     = bFrom.line,
                        departureMins = depMins, arrivalMins = depMins + dur,
                        platform = Regex("\\d+").find(row.platform)?.value?.toIntOrNull() ?: 0,
                        isFast   = when (row.speed) { BwSpeed.FAST -> true; BwSpeed.SLOW -> false; else -> null },
                        trainNumber  = row.number,
                        delayMinutes = row.delay,
                        terminus     = row.terminus.takeIf { it.isNotBlank() }
                    )
                    onSelectRoute(MlRouteOption(
                        from = bFrom, to = bTo,
                        segments = listOf(MlRouteSegment.Train(leg)),
                        totalMins = dur, firstDepartureMins = depMins
                    ))
                }
                if (listMode.value) LocalRouteList(rows, bwLoading, picked == null, fromStation, toStation, openRow, onTrackLive = onTrackLive,
                    emptyText = if (mineSel) tr("bw.my_trains_empty") else null, day = dayView)
                else MlIndicatorBoard(rows.filter { it.atMs == 0L || it.atMs >= anchorMs - 60_000 }.take(80)
                    .map { it.asDeparture(fromStation.line) }, null, bwLoading, null) { d ->
                    rows.firstOrNull { it.number == d.trainNumber }?.let(openRow) ?: onSelectDeparture(d) }
                // Journey options with changes + fare (unchanged)
                Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    routeOptions.forEachIndexed { idx, route -> MlRouteCard(route = route, nowMins = nowMins, isFirst = idx == 0, onClick = { onSelectRoute(route) }) }
                    // Fares are charged on the shortest way actually travelled (changes included).
                    MlFareCard(from = fromStation, to = toStation, modifier = Modifier.padding(top = 4.dp),
                        distanceKm = routeOptions.minOfOrNull { it.railKm() })
                }
            } else if (listMode.value) {
                if (isLoadingLive && departures.isEmpty()) Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = AppOrange) }
                else LocalStationList(filterStationBoard(boardDeps, lineFilter, speedSel, acSel, nextSel, ctx, nowMins, anchorMs),
                    ctx, fromStation.code, fromStation.name, picked == null, onSelectDeparture, onTrackLive = onTrackLiveDep,
                    emptyText = if (mineSel) tr("bw.my_trains_empty") else null, day = dayView)
            } else {
                // The LED board: what leaves from the chosen time on.
                MlIndicatorBoard(departures = filterStationBoard(boardDeps, lineFilter, speedSel, acSel, nextSel, ctx, nowMins, anchorMs)
                    .filter { (it.expectedAtMs ?: Long.MAX_VALUE) >= anchorMs - 60_000 }.take(80),
                    error = boardError, loading = isLoadingLive,
                    selectedDeparture = selectedDeparture, onSelect = onSelectDeparture)
            }
        } else if (routeOptions.isNotEmpty()) {
            // ── Route planning mode ──────────────────────────────────────────
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                routeOptions.forEachIndexed { idx, route ->
                    MlRouteCard(
                        route    = route,
                        nowMins  = nowMins,
                        isFirst  = idx == 0,
                        onClick  = { onSelectRoute(route) }
                    )
                }
                if (fromStation != null && toStation != null) {
                    MlFareCard(
                        from       = fromStation,
                        to         = toStation,
                        modifier   = Modifier.padding(top = 4.dp),
                        distanceKm = routeOptions.minOfOrNull { it.railKm() }
                    )
                }
            }
        } else {
            // ── Station indicator board (real trains from RailRadar) ─────────
            MlIndicatorBoard(
                departures        = departures,
                error             = boardError,
                loading           = isLoadingLive,
                selectedDeparture = selectedDeparture,
                onSelect          = onSelectDeparture
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Station indicator board — styled after Mumbai platform displays
// ─────────────────────────────────────────────────────────────────────────────

private val BoardBlack  = Color(0xFF07090C)
private val BoardFrame  = Color(0xFF2A2F36)
// ~10% lighter than the original LED colours, for readability (same values as iOS).
private val LedYellow   = Color(0xFFFFD735)   // slow / not stated
private val LedCyan     = Color(0xFF61D8FF)   // fast
private val LedRed      = Color(0xFFFF4F45)
private val HeaderGold  = Color(0xFFEACB59)

/** LED look for NEI LED V2: Android's synthetic bold thickens the single-dot strokes. No glow — it blurred the digits. */
private fun ledStyle(color: Color, size: TextUnit) = TextStyle(
    fontFamily = TimetableLedFontFamily, fontWeight = FontWeight.Bold, fontSize = size, color = color
)

@Composable
internal fun MlIndicatorBoard(
    departures: List<MlDeparture>,
    error: String?,
    loading: Boolean,
    selectedDeparture: MlDeparture?,
    onSelect: (MlDeparture) -> Unit
) {
    val s = LocalStrings.current
    var clock by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        val ist = java.time.ZoneId.of("Asia/Kolkata")
        while (true) {
            val t = java.time.LocalTime.now(ist)
            clock = "%02d:%02d:%02d".format(t.hour, t.minute, t.second)
            delay(1000L - (System.currentTimeMillis() % 1000))
        }
    }
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(BoardBlack)
            .border(3.dp, BoardFrame, shape)
            .padding(horizontal = 10.dp, vertical = 10.dp)
    ) {
        // Header strip (gold outline, like the station board)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, HeaderGold.copy(alpha = 0.8f), RoundedCornerShape(4.dp))
                .padding(vertical = 6.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BoardHeader(tr("ml.led.h_pf"), Modifier.width(32.dp))
            BoardHeader(tr("ml.led.h_dest"), Modifier.weight(1f).padding(start = 4.dp), TextAlign.Start)
            BoardHeader(tr("ml.led.h_time"), Modifier.width(62.dp))
            BoardHeader(tr("ml.led.h_late"), Modifier.width(40.dp))
            BoardHeader(tr("ml.led.h_sf"), Modifier.width(28.dp))
        }
        Spacer(Modifier.height(6.dp))

        when {
            departures.isEmpty() && loading -> BoardMessage(s.mlLoadingTrains, LedYellow)
            departures.isEmpty() && error != null -> {
                BoardMessage(s.mlCouldntLoad.uppercase(), LedRed)
                Text(s.mlRailRadarNote,
                    fontSize = 11.sp, color = Color(0xFF9AA4B2), textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp))
            }
            departures.isEmpty() -> BoardMessage(s.mlNoTrains2h, LedYellow)
            else -> departures.forEach { dep ->
                BoardRow(dep, selected = selectedDeparture == dep, onClick = { onSelect(dep) })
            }
        }
        if (departures.isNotEmpty() && error != null) {
            Text("⚠ ${s.mlCouldntLoad} — ${s.mlShowingLastUpdate}", fontSize = 11.sp, color = LedRed,
                modifier = Modifier.padding(top = 4.dp, start = 4.dp))
        }

        // Red LED clock + legend
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Text(tr("ml.led.legend_s"), fontFamily = TimetableLedFontFamily, fontSize = 12.sp, color = LedYellow)
                Spacer(Modifier.width(10.dp))
                Text(tr("ml.led.legend_f"), fontFamily = TimetableLedFontFamily, fontSize = 12.sp, color = LedCyan)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFFF4F4F4))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(clock, style = ledStyle(LedRed, 18.sp), letterSpacing = 1.sp)
            }
        }
    }
}

@Composable
private fun BoardHeader(text: String, modifier: Modifier, align: TextAlign = TextAlign.Center) {
    // Regional headers are longer than "PF": shrink them to stay inside their column.
    val size = if (align == TextAlign.Center && text.length > 4) 9.sp else 12.sp
    Text(text, modifier = modifier, style = ledStyle(HeaderGold, size),
        letterSpacing = if (text.any { it.code > 0x7F }) 0.sp else 1.sp, textAlign = align, maxLines = 1, softWrap = false,
        overflow = TextOverflow.Clip)
}

@Composable
private fun BoardMessage(text: String, color: Color) {
    Box(Modifier.fillMaxWidth().padding(vertical = 22.dp), contentAlignment = Alignment.Center) {
        // NEI LED V2 has no dashes/ellipsis glyphs: map them to ones it has
        Text(text.replace('—', '-').replace('–', '-').replace("…", "..."), style = ledStyle(color, 15.sp),
            textAlign = TextAlign.Center)
    }
}

@Composable
private fun BoardRow(dep: MlDeparture, selected: Boolean, onClick: () -> Unit) {
    val led = if (dep.isFast == true) LedCyan else LedYellow
    val late = dep.delayMinutes
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .then(if (selected) Modifier.background(Color.White.copy(alpha = 0.08f)) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(dep.platformText ?: "-", modifier = Modifier.width(32.dp), style = ledStyle(led, 30.sp),
            textAlign = TextAlign.Center, maxLines = 1)
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Regional script for the destination (the LED font has Latin glyphs only; the
                // system font takes over for other scripts, as on iOS).
                val lang = LocalStrings.current.langCode
                Text(if (lang == "en") dep.destination.uppercase() else StationNameL10n.name(dep.destination, lang),
                    style = ledStyle(led, 22.sp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (dep.isAc) {
                    Spacer(Modifier.width(4.dp))
                    Text("AC", fontFamily = TimetableLedFontFamily, fontSize = 11.sp, color = BoardBlack,
                        modifier = Modifier.clip(RoundedCornerShape(3.dp)).background(led).padding(horizontal = 3.dp))
                }
            }
            dep.trainNumber?.let {
                Text(it, fontSize = 10.sp, color = led.copy(alpha = 0.55f), letterSpacing = 1.sp)
            }
        }
        Text(minsTo12h(dep.departureMins), modifier = Modifier.width(70.dp),
            style = ledStyle(led, 20.sp), textAlign = TextAlign.Center)
        Text(when { late == null -> "--"; late <= 0 -> "00"; else -> "%02d".format(late.coerceAtMost(99)) },
            modifier = Modifier.width(40.dp), style = ledStyle(if (late != null && late >= 5) LedRed else led, 22.sp),
            textAlign = TextAlign.Center)
        val sfText  = when { dep.isAc -> "AC"; dep.isFast == true -> tr("ml.led.f"); dep.isFast == false -> tr("ml.led.s"); else -> "-" }
        val sfColor = when { dep.isAc -> LedCyan; dep.isFast == true -> LedCyan; else -> led }
        Text(sfText, modifier = Modifier.width(28.dp),
            style = ledStyle(sfColor, if (dep.isAc) 16.sp else 22.sp), textAlign = TextAlign.Center)
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Route option card (shown when both From + To stations are selected)
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MlRouteCard(
    route:   MlRouteOption,
    nowMins: Int,
    isFirst: Boolean,
    onClick: () -> Unit
) {
    val s         = LocalStrings.current
    var showFare  by remember { mutableStateOf(false) }
    val minsAway  = route.firstDepartureMins - nowMins
    val etaGreen  = Color(0xFF1B8A4A)
    val etaAmber  = Color(0xFFF57C00)
    val etaColor  = if (minsAway <= 2) etaGreen else etaAmber
    val etaText   = if (minsAway <= 0) s.mlNow else "${minsAway} ${s.mlMinUnit}"
    val cardShape = RoundedCornerShape(12.dp)

    fun MlLine.chipColor() = when (this) {
        MlLine.WESTERN -> Color(0xFFFF8C00)
        MlLine.CENTRAL -> Color(0xFF7B68EE)
        MlLine.HARBOUR -> Color(0xFF00ACC1)
    }

    Card(
        modifier  = Modifier.fillMaxWidth(),
        shape     = cardShape,
        colors    = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border    = if (isFirst) BorderStroke(1.5.dp, etaGreen.copy(0.5f)) else
                        BorderStroke(1.dp, Color(0xFFEEEEEE)),
        onClick   = onClick
    ) {
        Column(
            modifier            = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Row 1: line chips + total time + ETA badge
            Row(
                modifier              = Modifier.fillMaxWidth(),
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment     = Alignment.CenterVertically
                ) {
                    route.legs.map { it.line }.distinct().forEachIndexed { i, line ->
                        if (i > 0) Text("→", fontFamily = LedFontFamily, color = Color(0xFF999999), fontSize = 13.sp)
                        val lineName = when (line) {
                            MlLine.WESTERN -> s.mlLineWestern
                            MlLine.CENTRAL -> s.mlLineCentral
                            MlLine.HARBOUR -> s.mlLineHarbour
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50.dp))
                                .background(line.chipColor().copy(0.13f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                lineName,
                                fontFamily = LedFontFamily,
                                fontSize   = 14.sp,
                                color      = line.chipColor()
                            )
                        }
                    }
                    if (route.legs.any { it.isFast == true }) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50.dp))
                                .background(LedCyan.copy(0.15f))
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Text("F", fontFamily = LedFontFamily, fontSize = 13.sp, color = LedCyan)
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment     = Alignment.CenterVertically
                ) {
                    Text(
                        "${route.totalMins} min",
                        fontFamily = LedFontFamily,
                        fontSize   = 15.sp,
                        color      = Color(0xFF666666)
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(etaColor.copy(0.12f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(etaText, fontFamily = LedFontFamily, fontSize = 14.sp, color = etaColor)
                    }
                }
            }

            // Row 2: From · departure time · arrow · To station
            Row(
                modifier          = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    route.from.name,
                    fontFamily = LedFontFamily,
                    fontSize   = 18.sp,
                    color      = AppNavy,
                    modifier   = Modifier.weight(1f),
                    maxLines   = 1,
                    overflow   = TextOverflow.Ellipsis
                )
                Text(
                    route.firstDepartureStr,
                    fontFamily = LedFontFamily,
                    fontSize   = 18.sp,
                    color      = AppOrange
                )
                Text("  →  ", fontFamily = LedFontFamily, fontSize = 15.sp, color = Color(0xFF999999))
                Text(
                    route.to.name,
                    fontFamily = LedFontFamily,
                    fontSize   = 18.sp,
                    color      = AppNavy.copy(alpha = 0.75f),
                    modifier   = Modifier.weight(1f),
                    maxLines   = 1,
                    overflow   = TextOverflow.Ellipsis
                )
            }

            // Row 3: interchange summary
            val subText = if (route.interchangeCount > 0) {
                val names = route.segments
                    .filterIsInstance<MlRouteSegment.Walk>()
                    .joinToString(" · ") { it.info.toName }
                "${s.mlChangeAt} $names  ·  ${route.interchangeCount} ${if (route.interchangeCount > 1) s.mlInterchanges else s.mlInterchange}"
            } else {
                s.mlDirect
            }
            Text(subText, fontFamily = LedFontFamily, fontSize = 14.sp, color = Color(0xFF888888))

            // Row 4: inline fare + Check Fare button
            val fareResult = remember(route) { route.fare() }
            if (fareResult != null) {
                HorizontalDivider(color = Color(0xFFF0F0F0), modifier = Modifier.padding(top = 4.dp))
                Row(
                    modifier              = Modifier.fillMaxWidth().padding(top = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment     = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "₹${fareResult.second.single}  ·  ${s.mlFare2ndClass}  ·  ~${"%.0f".format(fareResult.distanceKm)} km",
                            fontFamily = LedFontFamily,
                            fontSize   = 13.sp,
                            color      = AppNavy.copy(alpha = 0.65f)
                        )
                        Text(
                            "⚠ ${s.mlFareApprox}",
                            fontFamily = LedFontFamily,
                            fontSize   = 10.sp,
                            color      = Color(0xFFF57C00).copy(alpha = 0.75f)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .padding(start = 10.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF1B8A4A))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication        = null
                            ) { showFare = true }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            s.mlCheckFares,
                            fontFamily = LedFontFamily,
                            fontSize   = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color      = Color.White
                        )
                    }
                    // Buy Ticket: hands off to RailOne (iOS and the map: the same, next to Check Fares).
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    Box(
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFFFFEDD5))
                            .clickable { com.yatrain.app.services.RailOne.open(ctx) }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            tr("ml.buy_ticket"),
                            fontFamily = LedFontFamily,
                            fontSize   = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color      = Color(0xFF9A3412)
                        )
                    }
                }
            }
        }
    }

    // ── Check Fare overlay ────────────────────────────────────────────────────
    if (showFare) {
        ModalBottomSheet(
            onDismissRequest = { showFare = false },
            sheetState       = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor   = AppNavy,
            dragHandle = {
                Box(
                    modifier         = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier.width(36.dp).height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color.White.copy(alpha = 0.30f))
                    )
                }
            }
        ) {
            MlFareOverlay(
                from    = route.from,
                to      = route.to,
                onBack  = { showFare = false },
                onClose = { showFare = false }
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Coach map card — enabled only when a valid PNR is entered
// ─────────────────────────────────────────────────────────────────────────────

private enum class CoachKind { LOCO, POWER, GENERAL, SLEEPER, AC3T, AC2T, AC1T }
private data class CoachInfo(
    val code: String, val typeName: String, val kind: CoachKind, val highlighted: Boolean = false
)

private fun composeCoachList(trainName: String): List<CoachInfo> {
    val n = trainName.lowercase()
    val isRajdhani = n.contains("rajdhani") || n.contains("duronto")
    val isShatabdi = n.contains("shatabdi") || n.contains("vande bharat") || n.contains("vande")
    return when {
        isRajdhani -> listOf(
            CoachInfo("ENG",  "Loco",   CoachKind.LOCO),
            CoachInfo("EOG1", "Power",  CoachKind.POWER),
            CoachInfo("H1",   "1A",     CoachKind.AC1T),
            CoachInfo("H2",   "1A",     CoachKind.AC1T),
            CoachInfo("A1",   "2A",     CoachKind.AC2T),
            CoachInfo("A2",   "2A",     CoachKind.AC2T),
            CoachInfo("A3",   "2A",     CoachKind.AC2T),
            CoachInfo("PAN",  "Pantry", CoachKind.POWER),
            CoachInfo("B1",   "3A",     CoachKind.AC3T),
            CoachInfo("B2",   "3A",     CoachKind.AC3T),
            CoachInfo("B3",   "3A",     CoachKind.AC3T),
            CoachInfo("B4",   "3A",     CoachKind.AC3T),
            CoachInfo("B5",   "3A",     CoachKind.AC3T),
            CoachInfo("B6",   "3A",     CoachKind.AC3T),
            CoachInfo("B7",   "3A",     CoachKind.AC3T),
            CoachInfo("B8",   "3A",     CoachKind.AC3T),
            CoachInfo("EOG2", "Power",  CoachKind.POWER),
            CoachInfo("GRD",  "Guard",  CoachKind.GENERAL),
        )
        isShatabdi -> listOf(
            CoachInfo("ENG",  "Loco",   CoachKind.LOCO),
            CoachInfo("EOG1", "Power",  CoachKind.POWER),
            CoachInfo("EC1",  "EC",     CoachKind.AC1T),
            CoachInfo("EC2",  "EC",     CoachKind.AC1T),
            CoachInfo("C1",   "CC",     CoachKind.AC2T),
            CoachInfo("C2",   "CC",     CoachKind.AC2T),
            CoachInfo("C3",   "CC",     CoachKind.AC2T),
            CoachInfo("PAN",  "Pantry", CoachKind.POWER),
            CoachInfo("C4",   "CC",     CoachKind.AC2T),
            CoachInfo("C5",   "CC",     CoachKind.AC2T),
            CoachInfo("C6",   "CC",     CoachKind.AC2T),
            CoachInfo("C7",   "CC",     CoachKind.AC2T),
            CoachInfo("C8",   "CC",     CoachKind.AC2T),
            CoachInfo("EOG2", "Power",  CoachKind.POWER),
            CoachInfo("GRD",  "Guard",  CoachKind.GENERAL),
        )
        else -> listOf(
            CoachInfo("ENG",  "Loco",   CoachKind.LOCO),
            CoachInfo("D1",   "GEN",    CoachKind.GENERAL),
            CoachInfo("D2",   "GEN",    CoachKind.GENERAL),
            CoachInfo("H1",   "1A",     CoachKind.AC1T),
            CoachInfo("A1",   "2A",     CoachKind.AC2T),
            CoachInfo("A2",   "2A",     CoachKind.AC2T),
            CoachInfo("PAN",  "Pantry", CoachKind.POWER),
            CoachInfo("B1",   "3A",     CoachKind.AC3T),
            CoachInfo("B2",   "3A",     CoachKind.AC3T),
            CoachInfo("B3",   "3A",     CoachKind.AC3T),
            CoachInfo("B4",   "3A",     CoachKind.AC3T),
            CoachInfo("B5",   "3A",     CoachKind.AC3T),
            CoachInfo("S1",   "SL",     CoachKind.SLEEPER),
            CoachInfo("S2",   "SL",     CoachKind.SLEEPER),
            CoachInfo("S3",   "SL",     CoachKind.SLEEPER),
            CoachInfo("S4",   "SL",     CoachKind.SLEEPER),
            CoachInfo("S5",   "SL",     CoachKind.SLEEPER),
            CoachInfo("S6",   "SL",     CoachKind.SLEEPER),
            CoachInfo("D3",   "GEN",    CoachKind.GENERAL),
            CoachInfo("GRD",  "Guard",  CoachKind.GENERAL),
        )
    }
}

private fun inferTypeName(code: String): String = when {
    code.startsWith("A", ignoreCase = true) -> "2A"
    code.startsWith("B", ignoreCase = true) -> "3A"
    code.startsWith("H", ignoreCase = true) -> "1A"
    code.startsWith("S", ignoreCase = true) -> "SL"
    code.startsWith("D", ignoreCase = true) -> "GEN"
    else -> code
}

private fun inferKind(code: String): CoachKind = when {
    code.startsWith("A", ignoreCase = true) -> CoachKind.AC2T
    code.startsWith("B", ignoreCase = true) -> CoachKind.AC3T
    code.startsWith("H", ignoreCase = true) -> CoachKind.AC1T
    code.startsWith("S", ignoreCase = true) -> CoachKind.SLEEPER
    else -> CoachKind.GENERAL
}

private fun buildCoachList(assignedCode: String?, trainName: String = ""): Pair<List<CoachInfo>, Int> {
    val base = composeCoachList(trainName)
    if (assignedCode.isNullOrBlank()) return base to -1
    val normalised = assignedCode.trim().uppercase()
    val idx = base.indexOfFirst { it.code.uppercase() == normalised }
    return if (idx >= 0) {
        base.mapIndexed { i, c -> c.copy(highlighted = i == idx) } to idx
    } else {
        // Coach not in standard list — append it as highlighted
        val extra = CoachInfo(
            assignedCode.trim(),
            inferTypeName(assignedCode.trim()),
            inferKind(assignedCode.trim()),
            highlighted = true
        )
        (base + extra) to base.size
    }
}

private fun PNRStatus.effectiveCoachId(): String {
    val p = passengers.firstOrNull() ?: return coach
    return p.currentCoachId.ifBlank { p.bookingCoachId }.ifBlank { coach }
}

private fun PNRStatus.effectiveBerthNo(): Int {
    val p = passengers.firstOrNull() ?: return 0
    return if (p.currentBerthNo > 0) p.currentBerthNo else p.bookingBerthNo
}

private fun coachPositionHint(coachCode: String, dest: String): String {
    val u = coachCode.uppercase()
    val n = u.filter { it.isDigit() }.toIntOrNull() ?: 1
    // Engine leads the train facing the destination — AC coaches are near the engine.
    val engineSide = if (dest.isNotBlank()) "Walk towards $dest (engine end)" else "Walk towards engine end"
    val guardSide  = "Walk towards guard's van (rear end)"
    return when {
        u.startsWith("H") -> "$engineSide\n1st AC — near the locomotive"
        u.startsWith("A") -> "$engineSide\n2nd AC — near the locomotive"
        u.startsWith("B") -> if (n <= 4) "$engineSide\n3rd AC — front-middle of train"
                             else "Middle of train\n3rd AC — rear-middle section"
        u.startsWith("S") -> if (n <= 6) "Middle of train\nSleeper — mid section"
                             else "$guardSide\nSleeper — rear section"
        u.startsWith("D") && n <= 2 -> "$engineSide\nGeneral coach near the engine"
        u.startsWith("D") -> "$guardSide\nGeneral coach near the guard"
        u.startsWith("G") || u == "GRD" -> "$guardSide\nGuard's van at very rear"
        else -> "Check platform display board"
    }
}

@Composable
private fun CoachMapCard(
    coachPnrInput:     String,
    coachPnrResult:    PNRStatus?,
    isLoading:         Boolean,
    onPnrChange:       (String) -> Unit,
    onSearch:          (() -> Unit)? = null,
    externalPnrResult: PNRStatus? = null
) {
    val effectiveResult = externalPnrResult ?: coachPnrResult
    val (coaches, highlightIdx) = remember(effectiveResult) {
        buildCoachList(effectiveResult?.effectiveCoachId(), effectiveResult?.trainName ?: "")
    }
    val listState  = rememberLazyListState()
    val infinite   = rememberInfiniteTransition(label = "coachAnim")
    val pulseScale by infinite.animateFloat(
        initialValue  = 0.85f, targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label         = "pulse"
    )
    val shimmer by infinite.animateFloat(
        initialValue  = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
        label         = "shimmer"
    )

    val isPnrValid     = coachPnrInput.length == 10 && coachPnrInput.all { it.isDigit() }
    val isActive       = effectiveResult != null && highlightIdx >= 0
    val isExternalMode = externalPnrResult != null

    // Auto-scroll and CENTER the highlighted coach when result arrives
    LaunchedEffect(highlightIdx) {
        if (highlightIdx >= 0) {
            // First snap to make the item visible, then measure & center
            listState.scrollToItem(highlightIdx)
            delay(60)
            val info     = listState.layoutInfo
            val itemInfo = info.visibleItemsInfo.find { it.index == highlightIdx }
            if (itemInfo != null) {
                val viewportSize = info.viewportEndOffset - info.viewportStartOffset
                val delta = (itemInfo.offset + itemInfo.size / 2) - (viewportSize / 2)
                listState.animateScrollBy(delta.toFloat())
            }
        }
    }
    // Auto-cycle only when no active highlight
    LaunchedEffect(isActive) {
        if (!isActive) {
            while (true) {
                delay(1400)
                val next = (listState.firstVisibleItemIndex + 1) % coaches.size.coerceAtLeast(1)
                listState.animateScrollToItem(next)
            }
        }
    }

    Card(
        modifier  = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
        shape     = RoundedCornerShape(18.dp),
        colors    = CardDefaults.cardColors(containerColor = AppCard),
        border    = BorderStroke(1.dp, AppBorder),
        elevation = CardDefaults.cardElevation(3.dp)
    ) {
        Column(Modifier.padding(top = 18.dp, bottom = 14.dp)) {

            // ── Header ────────────────────────────────────────────────────
            Row(
                modifier              = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                verticalAlignment     = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(LocalStrings.current.coachMap, fontSize = 12.sp, color = Zinc500)
                    Text(
                        LocalStrings.current.findYourCoach,
                        fontSize = 19.sp, fontWeight = FontWeight.Bold, color = AppNavy
                    )
                }
                if (isActive) {
                    val activeCoach = effectiveResult?.effectiveCoachId() ?: ""
                    val activeBerth = effectiveResult?.effectiveBerthNo() ?: 0
                    Row(
                        modifier = Modifier
                            .scale(pulseScale)
                            .clip(RoundedCornerShape(50.dp))
                            .background(AppGreen.copy(alpha = 0.12f))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(AppGreen))
                        Text(
                            buildString {
                                append(activeCoach)
                                if (activeBerth > 0) append(" · Seat $activeBerth")
                            },
                            fontSize = 13.sp, fontWeight = FontWeight.Bold, color = AppGreen
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // ── PNR input field — hidden when external PNR provides data ─────
            if (!isExternalMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isPnrValid) AppOrange.copy(0.06f) else AppBackground)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Outlined.ConfirmationNumber, null,
                        tint     = if (isPnrValid) AppOrange else AppMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    BasicTextField(
                        value           = coachPnrInput,
                        onValueChange   = { if (it.length <= 10) onPnrChange(it) },
                        singleLine      = true,
                        textStyle       = TextStyle(fontSize = 14.sp, color = AppNavy, fontWeight = FontWeight.SemiBold),
                        cursorBrush     = SolidColor(AppOrange),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
                        modifier        = Modifier.weight(1f),
                        decorationBox   = { inner ->
                            Box {
                                if (coachPnrInput.isEmpty()) {
                                    Text(LocalStrings.current.enterPnrToFindCoach, fontSize = 13.sp, color = AppMuted)
                                }
                                inner()
                            }
                        }
                    )
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = AppOrange, strokeWidth = 2.dp)
                    } else if (coachPnrInput.isNotEmpty()) {
                        IconButton(onClick = { onPnrChange("") }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Filled.Clear, null, tint = AppMuted, modifier = Modifier.size(14.dp))
                        }
                    }
                }

                // Result summary row (only for self-entered PNR)
                if (effectiveResult != null && !isExternalMode) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(AppGreen))
                        val c = effectiveResult.effectiveCoachId()
                        val b = effectiveResult.effectiveBerthNo()
                        Text(
                            "${effectiveResult.trainName}  ·  Coach ${c.ifBlank { "–" }}  ·  Berth ${if (b > 0) b else "–"}",
                            fontSize = 11.sp, color = AppBody, fontWeight = FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                } else if (isPnrValid && !isLoading) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        LocalStrings.current.coachAssignmentNotFound,
                        fontSize = 11.sp, color = AppMuted,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                }

                Spacer(Modifier.height(14.dp))
            }

            // ── Direction pill ────────────────────────────────────────────
            // Arrow direction: engine faces destination (←), guard is at rear (→).
            // AC coaches (H,A,B) are near engine → point towards destination.
            // Sleeper/General rear (S7+, D3, GRD) → point towards guard.
            val sDir = LocalStrings.current
            val activeCode = effectiveResult?.effectiveCoachId()?.uppercase() ?: ""
            val activeNum  = activeCode.filter { it.isDigit() }.toIntOrNull() ?: 1
            val dirArrow = when {
                activeCode.isEmpty() -> "←"
                activeCode.startsWith("H") || activeCode.startsWith("A") -> "←"
                activeCode.startsWith("B") -> "←"
                activeCode.startsWith("S") && activeNum > 6 -> "→"
                activeCode.startsWith("S") -> "←"
                activeCode.startsWith("D") && activeNum >= 3 -> "→"
                else -> "←"
            }
            Row(
                modifier = Modifier
                    .padding(horizontal = 18.dp)
                    .clip(RoundedCornerShape(50.dp))
                    .background(AppBackground)
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(dirArrow, fontSize = 15.sp, color = AppOrange, fontWeight = FontWeight.Bold)
                Text(
                    if (effectiveResult != null) "${sDir.directionTowards} ${stationNameFor(effectiveResult.to)}"
                    else sDir.directionDefault,
                    fontSize = 13.sp, color = AppBody
                )
            }

            // ── Coach position hint (external mode only) ──────────────────
            if (isExternalMode && isActive) {
                val hintCoach = effectiveResult!!.effectiveCoachId()
                val hintText  = coachPositionHint(hintCoach, effectiveResult.to)
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .padding(horizontal = 18.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(AppOrange.copy(0.08f))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier         = Modifier.size(36.dp).clip(CircleShape).background(AppOrange.copy(0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.ArrowForward, null, tint = AppOrange, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(hintText.lines().first(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = AppNavy)
                        Text(hintText.lines().getOrElse(1) { "" }, fontSize = 11.sp, color = AppMuted)
                    }
                    Box(
                        modifier         = Modifier.clip(RoundedCornerShape(8.dp)).background(AppOrange).padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(hintCoach, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }

            if (!isExternalMode) Spacer(Modifier.height(14.dp)) else Spacer(Modifier.height(14.dp))

            Spacer(Modifier.height(18.dp))

            // ── Animated coach strip ──────────────────────────────────────
            Box {
                LazyRow(
                    state                 = listState,
                    contentPadding        = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier              = Modifier.graphicsLayer { alpha = if (isActive) 0.9f else 0.2f }
                ) {
                    itemsIndexed(coaches) { idx, coach ->
                        CoachItem(
                            coach          = coach,
                            shimmerProgress = shimmer,
                            mirrored       = idx == coaches.lastIndex && coach.kind == CoachKind.LOCO
                        )
                    }
                }
                // Disabled overlay when no PNR entered (only in self-entry mode)
                if (!isExternalMode && !isPnrValid && !isLoading) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(Color.White.copy(alpha = 0.60f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            LocalStrings.current.enterPnrAbove,
                            fontSize  = 12.sp,
                            color     = AppMuted,
                            textAlign = TextAlign.Center,
                            modifier  = Modifier.padding(horizontal = 24.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                "${coaches.size} ${LocalStrings.current.coachesCount}",
                fontSize = 12.sp, color = Zinc400,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                textAlign = TextAlign.End
            )
        }
    }
    Spacer(Modifier.height(12.dp))
}

// ─────────────────────────────────────────────────────────────────────────────
//  Single coach illustration — train-graphic(3).html commuter style
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun CoachItem(coach: CoachInfo, shimmerProgress: Float, mirrored: Boolean = false) {
    val isHighlighted = coach.highlighted

    // Dark grey strokes (not jet black), pastel peach highlight body
    val ink      = Color(0xFF6E6E6E)
    val bodyFill = if (isHighlighted) Color(0xFFFFE4C8) else Color.White
    val winFill  = Color.White

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(136.dp)) {

        // ── YOU chip — fixed-height slot so every coach rows up ───────────
        Box(Modifier.height(30.dp), contentAlignment = Alignment.BottomCenter) {
            if (isHighlighted) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50.dp))
                        .background(AppOrange)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Outlined.AccountCircle, null, tint = Color.White,
                        modifier = Modifier.size(12.dp))
                    Text(LocalStrings.current.youLabel,
                        fontSize = 11.sp, fontWeight = FontWeight.ExtraBold,
                        color = Color.White, letterSpacing = 0.5.sp)
                }
            }
        }
        Spacer(Modifier.height(3.dp))

        Canvas(modifier = Modifier.fillMaxWidth().height(70.dp)) {
            val w = size.width
            val h = size.height

            val shellW  = 2.6f.dp.toPx()
            val lineW   = 2.0f.dp.toPx()
            val winStW  = 2.0f.dp.toPx()
            val wheelSt = 2.0f.dp.toPx()
            val railW   = 2.2f.dp.toPx()

            val bodyT = h * 0.10f
            val bodyB = h * 0.895f
            val bodyH = bodyB - bodyT
            val cr    = CornerRadius(3.dp.toPx())
            val wR    = bodyH * 0.130f
            val wCY   = bodyB
            val railY = h - 0.5f.dp.toPx()

            // Rail
            drawLine(ink, Offset(0f, railY), Offset(w, railY), railW)

            if (coach.kind == CoachKind.LOCO) {
                val leftFace = !mirrored
                val nX = w * 0.45f

                val body = Path()
                if (leftFace) {
                    body.moveTo(0f, bodyB)
                    body.quadraticTo(w*0.03f, bodyT + bodyH*0.68f, w*0.09f, bodyT + bodyH*0.54f)
                    body.lineTo(w*0.30f, bodyT + bodyH*0.23f)
                    body.quadraticTo(w*0.39f, bodyT, nX, bodyT)
                    body.lineTo(w, bodyT)
                    body.lineTo(w, bodyB)
                    body.close()
                } else {
                    body.moveTo(w, bodyB)
                    body.quadraticTo(w*0.97f, bodyT + bodyH*0.68f, w*0.91f, bodyT + bodyH*0.54f)
                    body.lineTo(w*0.70f, bodyT + bodyH*0.23f)
                    body.quadraticTo(w*0.61f, bodyT, w - nX, bodyT)
                    body.lineTo(0f, bodyT)
                    body.lineTo(0f, bodyB)
                    body.close()
                }

                // Wheels behind body
                val wxA = if (leftFace) w*0.63f else w*0.13f
                val wxB = if (leftFace) w*0.84f else w*0.37f
                for (wx in listOf(wxA, wxB)) {
                    drawCircle(Color.White, wR, Offset(wx, wCY))
                    drawCircle(ink, wR, Offset(wx, wCY), style = Stroke(wheelSt))
                }

                // Body fill + outline
                drawPath(body, bodyFill)
                drawPath(body, ink, style = Stroke(shellW))

                // Headlight at nose tip
                val hlX = if (leftFace) w*0.025f else w*0.975f
                val hlY = bodyT + bodyH*0.80f
                drawCircle(Color.White, 3.dp.toPx(), Offset(hlX, hlY))
                drawCircle(ink, 3.dp.toPx(), Offset(hlX, hlY), style = Stroke(1.8f.dp.toPx()))

                // Horizontal dash below cab window area
                val hLy = bodyT + bodyH*0.71f
                drawLine(ink,
                    Offset(if (leftFace) w*0.01f else w*0.59f, hLy),
                    Offset(if (leftFace) w*0.23f else w*0.99f, hLy), lineW)

                // One window on body section
                val wW = w*0.22f; val wH = bodyH*0.36f; val wY = bodyT + bodyH*0.16f
                val wX = if (leftFace) w*0.56f else w*0.22f
                drawRoundRect(winFill, Offset(wX, wY), Size(wW, wH), CornerRadius(3.dp.toPx()))
                drawRoundRect(ink,     Offset(wX, wY), Size(wW, wH), CornerRadius(3.dp.toPx()), style = Stroke(winStW))

                // Lower stripe on rectangular portion only
                val strY = bodyT + bodyH*0.74f
                drawLine(ink,
                    Offset(if (leftFace) nX else 0f, strY),
                    Offset(if (leftFace) w  else w - nX, strY), lineW)

                // Pantograph — simple ∧ (two lines only, no crossbar)
                val px0  = if (leftFace) w*0.58f else w*0.12f
                val px1  = px0 + w*0.22f
                val pMid = (px0 + px1) / 2f
                drawLine(ink, Offset(px0,  bodyT), Offset(pMid, 0.5f.dp.toPx()), lineW * 0.70f)
                drawLine(ink, Offset(pMid, 0.5f.dp.toPx()), Offset(px1, bodyT),  lineW * 0.70f)

            } else {
                // Wheels behind body
                val wxL = w*0.22f; val wxR = w*0.78f
                for (wx in listOf(wxL, wxR)) {
                    drawCircle(Color.White, wR, Offset(wx, wCY))
                    drawCircle(ink, wR, Offset(wx, wCY), style = Stroke(wheelSt))
                }

                // Body
                drawRoundRect(bodyFill, Offset(0f, bodyT), Size(w, bodyH), cr)
                drawRoundRect(ink,      Offset(0f, bodyT), Size(w, bodyH), cr, style = Stroke(shellW))

                // Sliding door frames ⊓ left + right
                val dW  = w*0.11f
                val dX0 = w*0.08f;  val dX1 = dX0 + dW
                val rX1 = w*0.92f;  val rX0 = rX1 - dW
                val dT  = bodyT + 2.dp.toPx()
                val dB  = bodyB - 2.dp.toPx()
                drawLine(ink, Offset(dX0, dT), Offset(dX0, dB), lineW)
                drawLine(ink, Offset(dX0, dT), Offset(dX1, dT), lineW)
                drawLine(ink, Offset(dX1, dT), Offset(dX1, dB), lineW)
                drawLine(ink, Offset(rX0, dT), Offset(rX0, dB), lineW)
                drawLine(ink, Offset(rX0, dT), Offset(rX1, dT), lineW)
                drawLine(ink, Offset(rX1, dT), Offset(rX1, dB), lineW)

                // Windows between doors (3; 2 for power)
                val nWin  = if (coach.kind == CoachKind.POWER) 2 else 3
                val zoneL = dX1 + 2.dp.toPx()
                val zoneR = rX0 - 2.dp.toPx()
                val wGap  = 3.dp.toPx()
                val wW    = (zoneR - zoneL - (nWin - 1) * wGap) / nWin
                val wH    = bodyH * 0.36f
                val wY    = bodyT + bodyH * 0.16f
                for (i in 0 until nWin) {
                    val wx = zoneL + i * (wW + wGap)
                    drawRoundRect(winFill, Offset(wx, wY), Size(wW, wH), CornerRadius(3.dp.toPx()))
                    drawRoundRect(ink,     Offset(wx, wY), Size(wW, wH), CornerRadius(3.dp.toPx()), style = Stroke(winStW))
                }

                // Single lower body stripe
                val stripeY = bodyT + bodyH*0.74f
                drawLine(ink, Offset(2.dp.toPx(), stripeY), Offset(w - 2.dp.toPx(), stripeY), lineW)
            }
        }

        Spacer(Modifier.height(5.dp))
        Text(coach.code,
            fontSize   = 11.sp,
            fontWeight = if (isHighlighted) FontWeight.ExtraBold else FontWeight.Medium,
            color      = if (isHighlighted) AppOrange else Color(0xFF444444))
        Text(coach.typeName,
            fontSize   = 9.sp,
            fontWeight = FontWeight.Medium,
            color      = if (isHighlighted) AppOrange.copy(0.75f) else Color(0xFF888888))
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  PNR Boarding-pass card  (home screen, shown when PNR result arrives)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun PNRBoardingCard(
    pnr:     PNRStatus,
    isSaved: Boolean       = false,
    onSave:  () -> Unit    = {},
    onTrack: () -> Unit    = {}
) {
    var expanded by remember { mutableStateOf(true) }

    val firstPax = pnr.passengers.firstOrNull()
    val coachId  = firstPax?.let { it.currentCoachId.ifBlank { it.bookingCoachId } } ?: ""
    val berthNo  = firstPax?.let { if (it.currentBerthNo > 0) it.currentBerthNo else it.bookingBerthNo } ?: 0
    val berthCd  = firstPax?.let { it.currentBerthCode.ifBlank { it.bookingBerthCode } } ?: ""
    val paxStatus = firstPax?.let { it.currentStatus.ifBlank { it.bookingStatus } } ?: pnr.currentStatus

    val seatDisplay = buildString {
        val st = paxStatus.substringBefore("/").trim().take(3)
        if (st.isNotBlank()) append(st)
        if (coachId.isNotBlank()) append("/$coachId")
        if (berthNo > 0) append("/$berthNo")
        if (berthCd.isNotBlank()) append("/$berthCd")
    }.ifBlank { "–" }

    val isConfirmed = paxStatus.contains("CNF", ignoreCase = true)
    val isWaiting   = paxStatus.contains("WL",  ignoreCase = true)
    val statusColor = when { isConfirmed -> AppGreen; isWaiting -> AppOrange; else -> AppMuted }

    // Barcode seed — split PNR digits into groups for visual display
    val pnrDigits   = pnr.pnrNumber.filter { it.isDigit() }
    val barcodeLeft = if (pnrDigits.length >= 5) "${pnrDigits.take(1)}${pnrDigits.drop(1).take(4).chunked(2).joinToString("")}" else pnrDigits
    val barcodeRight = if (pnrDigits.length >= 9) pnrDigits.takeLast(4) else ""

    Card(
        modifier  = Modifier.fillMaxWidth(),
        shape     = RoundedCornerShape(20.dp),
        colors    = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(6.dp)
    ) {
        Column {

            // ── Header row ────────────────────────────────────────────────
            Row(
                modifier          = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier         = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(AppNavy),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.DirectionsRailway, null, tint = Color.White, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("PNR ${pnr.pnrNumber}", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = AppNavy)
                    Text(
                        buildString {
                            append(pnr.trainName)
                            if (pnr.trainNumber.isNotBlank()) append(" · ${pnr.trainNumber}")
                        },
                        fontSize = 11.sp, color = AppMuted, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { expanded = !expanded }, modifier = Modifier.size(32.dp)) {
                    Icon(
                        if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                        null, tint = AppMuted, modifier = Modifier.size(20.dp)
                    )
                }
            }

            HorizontalDivider(color = Color(0xFFF0F0F0))

            // ── Route section ─────────────────────────────────────────────
            Row(
                modifier          = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Source
                Column {
                    Text(pnr.from, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = AppNavy)
                    Text(
                        stationNameFor(pnr.from).let { if (it.length > 14) it.take(14) + "…" else it },
                        fontSize = 11.sp, color = AppMuted
                    )
                }

                // Connector
                Row(
                    modifier          = Modifier.weight(1f).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(AppNavy.copy(0.30f)))
                    Canvas(Modifier.weight(1f).height(1.dp)) {
                        val dotW = 6.dp.toPx(); val gap = 5.dp.toPx()
                        var x = 0f
                        while (x < size.width - dotW) {
                            drawLine(Color(0xFFD1D5DB), Offset(x, 0f), Offset(x + dotW, 0f), 1.5f.dp.toPx())
                            x += dotW + gap
                        }
                    }
                    Box(
                        modifier         = Modifier.size(26.dp).clip(CircleShape).background(AppNavy),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.DirectionsRailway, null, tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                    Canvas(Modifier.weight(1f).height(1.dp)) {
                        val dotW = 6.dp.toPx(); val gap = 5.dp.toPx()
                        var x = 0f
                        while (x < size.width - dotW) {
                            drawLine(AppOrange.copy(0.50f), Offset(x, 0f), Offset(x + dotW, 0f), 1.5f.dp.toPx())
                            x += dotW + gap
                        }
                    }
                    Box(Modifier.size(8.dp).clip(CircleShape).background(AppOrange))
                }

                // Destination
                Column(horizontalAlignment = Alignment.End) {
                    Text(pnr.to, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = AppOrange)
                    Text(
                        stationNameFor(pnr.to).let { if (it.length > 14) it.take(14) + "…" else it },
                        fontSize = 11.sp, color = AppOrange.copy(0.75f), textAlign = TextAlign.End
                    )
                }
            }

            // ── Perforated divider ─────────────────────────────────────────
            Canvas(Modifier.fillMaxWidth().height(20.dp)) {
                val cR = 10.dp.toPx()
                drawCircle(Color(0xFFF5F5F5), cR, Offset(-cR * 0.5f, cR))
                drawCircle(Color(0xFFF5F5F5), cR, Offset(size.width + cR * 0.5f, cR))
                val dotW = 8.dp.toPx(); val gap = 6.dp.toPx(); var x = cR * 1.5f
                while (x < size.width - cR) {
                    drawLine(Color(0xFFE5E7EB), Offset(x, cR), Offset(x + dotW, cR), 1.5f.dp.toPx())
                    x += dotW + gap
                }
            }

            // ── Journey date row ───────────────────────────────────────────
            if (pnr.dateOfJourney.isNotBlank() || pnr.numberOfPassenger > 0) {
                val sBc = LocalStrings.current
                Row(
                    modifier              = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment     = Alignment.CenterVertically
                ) {
                    Column {
                        Text(sBc.departure, fontSize = 9.sp, color = AppMuted, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                        Spacer(Modifier.height(3.dp))
                        Text(pnr.dateOfJourney.ifBlank { "–" }, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AppNavy)
                    }
                    if (pnr.numberOfPassenger > 0) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(sBc.passengers, fontSize = 9.sp, color = AppMuted, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                            Spacer(Modifier.height(3.dp))
                            Text("${pnr.numberOfPassenger}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AppNavy, textAlign = TextAlign.End)
                        }
                    }
                }
                HorizontalDivider(color = Color(0xFFF0F0F0), modifier = Modifier.padding(horizontal = 20.dp))
            }

            // ── Expandable detail section ──────────────────────────────────
            if (expanded) {

                // 2-column label+value grid
                val sGrid = LocalStrings.current
                Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                    PNRGridRow(
                        label1 = sGrid.classLabel,  value1 = pnr.journeyClass.ifBlank { "–" },
                        label2 = sGrid.seatLabel,   value2 = seatDisplay
                    )
                    Spacer(Modifier.height(14.dp))
                    PNRGridRow(
                        label1 = sGrid.chartLabel,  value1 = pnr.chartStatus.ifBlank { "Not Prepared" },
                        label2 = sGrid.pnrLabel,    value2 = pnr.pnrNumber
                    )
                    Spacer(Modifier.height(14.dp))
                    PNRGridRow(
                        label1 = sGrid.trainLabel,  value1 = "${pnr.trainName}${if (pnr.trainNumber.isNotBlank()) " · ${pnr.trainNumber}" else ""}",
                        label2 = sGrid.statusLabel, value2 = paxStatus.ifBlank { "–" },
                        value2Color = statusColor
                    )
                    if (pnr.quota.isNotBlank() || pnr.ticketFare > 0) {
                        Spacer(Modifier.height(14.dp))
                        PNRGridRow(
                            label1 = sGrid.quotaLabel, value1 = pnr.quota.ifBlank { "–" },
                            label2 = sGrid.fareLabel,  value2 = if (pnr.ticketFare > 0) "₹${pnr.ticketFare}" else "–"
                        )
                    }
                }

                // ── Passenger rows ────────────────────────────────────────────
                if (pnr.passengers.isNotEmpty()) {
                    HorizontalDivider(color = Color(0xFFF0F0F0), modifier = Modifier.padding(horizontal = 20.dp))
                    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                        Text(
                            "PASSENGERS",
                            fontSize = 9.sp, fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp, color = AppMuted
                        )
                        Spacer(Modifier.height(8.dp))
                        pnr.passengers.forEachIndexed { idx, pax ->
                            if (idx > 0) Spacer(Modifier.height(8.dp))
                            val curStatus  = pax.currentStatus.ifBlank  { pax.bookingStatus }
                            val curDetails = pax.currentStatusDetails.ifBlank { pax.bookingStatusDetails }
                            val coachBerth = buildString {
                                val c = pax.currentCoachId.ifBlank { pax.bookingCoachId }
                                val b = if (pax.currentBerthNo > 0) pax.currentBerthNo else pax.bookingBerthNo
                                val bc = pax.currentBerthCode.ifBlank { pax.bookingBerthCode }
                                if (c.isNotBlank()) append(c)
                                if (b > 0) { if (isNotEmpty()) append("/"); append(b) }
                                if (bc.isNotBlank()) { if (isNotEmpty()) append(" "); append(bc) }
                            }
                            val isConf = curStatus.contains("CNF", ignoreCase = true)
                            val isWL   = curStatus.contains("WL",  ignoreCase = true) ||
                                         curStatus.contains("CAN", ignoreCase = true)
                            val sColor = when { isConf -> AppGreen; isWL -> AppOrange; else -> AppMuted }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier.size(28.dp).clip(CircleShape).background(AppNavy.copy(0.08f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "${idx + 1}", fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold, color = AppNavy
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "Passenger ${idx + 1}",
                                        fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = AppTitle
                                    )
                                    if (curDetails.isNotBlank()) {
                                        Text(curDetails, fontSize = 11.sp, color = AppMuted)
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        curStatus.ifBlank { "–" },
                                        fontSize = 12.sp, fontWeight = FontWeight.Bold, color = sColor
                                    )
                                    if (coachBerth.isNotBlank()) {
                                        Text(coachBerth, fontSize = 11.sp, color = AppMuted)
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = Color(0xFFF0F0F0), modifier = Modifier.padding(horizontal = 20.dp))

                // Decorative barcode
                Canvas(
                    modifier = Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 20.dp, vertical = 10.dp)
                ) {
                    val seed = pnr.pnrNumber.hashCode().toLong()
                    val totalW = size.width; val barH = size.height * 0.75f
                    var x = 0f; var i = 0
                    while (x < totalW) {
                        val barW = ((((seed * 1103515245L + 12345L + i * 6364136223846793005L) ushr 33) and 0xF) + 2f).toFloat().coerceIn(2f, 8f).dp.toPx()
                        val isOrange = (i % 7 == 3 || i % 11 == 5)
                        drawRect(
                            color   = if (isOrange) AppOrange else AppNavy,
                            topLeft = Offset(x, (size.height - barH) / 2f),
                            size    = Size(barW, barH)
                        )
                        x += barW + 1.5f.dp.toPx()
                        i++
                    }
                }

                // Barcode text label
                val bcLabel = buildString {
                    if (pnrDigits.length >= 5) {
                        append(pnrDigits.take(1))
                        append(pnrDigits.drop(1).take(4).chunked(2).joinToString(""))
                        append(" ")
                        append(pnrDigits.drop(5).take(3))
                        if (pnrDigits.length > 8) { append(" · "); append("B"); append(pnrDigits.drop(8)) }
                    } else append(pnrDigits)
                }
                Text(bcLabel, fontSize = 10.sp, color = AppMuted, letterSpacing = 1.sp,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp), textAlign = TextAlign.Center)

                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = Color(0xFFF0F0F0))

                // ── Action buttons ────────────────────────────────────────
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment     = Alignment.CenterVertically
                ) {
                    val sAct = LocalStrings.current
                    // Hide / Show ticket toggle
                    OutlinedButton(
                        onClick  = { expanded = false },
                        modifier = Modifier.weight(1f),
                        shape    = RoundedCornerShape(12.dp),
                        colors   = ButtonDefaults.outlinedButtonColors(contentColor = AppNavy),
                        border   = BorderStroke(1.dp, AppNavy.copy(0.35f))
                    ) {
                        Icon(Icons.Outlined.ConfirmationNumber, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(sAct.hideTicket, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }

                    // Track button
                    Button(
                        onClick  = onTrack,
                        modifier = Modifier.weight(1f),
                        shape    = RoundedCornerShape(12.dp),
                        colors   = ButtonDefaults.buttonColors(containerColor = AppOrange)
                    ) {
                        Icon(Icons.Outlined.TrackChanges, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(sAct.trackArrow, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }

                    // Bookmark
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSaved) AppGreen.copy(0.12f) else Color(0xFFF5F5F5))
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onSave),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (isSaved) Icons.Outlined.BookmarkAdded else Icons.Outlined.BookmarkBorder,
                            null, tint = if (isSaved) AppGreen else AppMuted, modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PNRGridRow(
    label1: String, value1: String,
    label2: String, value2: String,
    value2Color: Color = AppNavy
) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(label1, fontSize = 10.sp, color = AppMuted, fontWeight = FontWeight.Medium, letterSpacing = 0.5.sp)
            Spacer(Modifier.height(2.dp))
            Text(value1, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AppNavy, maxLines = 2)
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            Text(label2, fontSize = 10.sp, color = AppMuted, fontWeight = FontWeight.Medium, letterSpacing = 0.5.sp)
            Spacer(Modifier.height(2.dp))
            Text(value2, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = value2Color, textAlign = TextAlign.End, maxLines = 2)
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  PNR Status card — full detail
// ─────────────────────────────────────────────────────────────────────────────

private fun berthFullName(code: String) = when (code.uppercase()) {
    "LB"  -> "Lower Berth"
    "MB"  -> "Middle Berth"
    "UB"  -> "Upper Berth"
    "SL"  -> "Side Lower"
    "SU"  -> "Side Upper"
    "WS"  -> "Window Seat"
    "AN"  -> "Aisle (No Pref)"
    else  -> code
}

@Composable
fun PNRStatusCard(
    pnr:          PNRStatus,
    isSaved:      Boolean     = false,
    onSaveTicket: (() -> Unit)? = null,
    onViewRoute:  (() -> Unit)? = null
) {
    // Derive overall status from passenger list (first passenger is representative)
    val firstPax     = pnr.passengers.firstOrNull()
    val overallStatus = firstPax?.currentStatus?.ifBlank { firstPax.bookingStatus }
        ?: pnr.currentStatus
    val isConfirmed  = overallStatus.contains("CNF", ignoreCase = true)
    val isWaiting    = overallStatus.contains("WL",  ignoreCase = true)
    val statusColor  = when { isConfirmed -> AppGreen; isWaiting -> AppOrange; else -> AppMuted }

    val chartReady   = pnr.chartStatus.contains("Prepared", ignoreCase = true)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {

        // ── Header card (navy) ────────────────────────────────────────────────
        Card(
            modifier  = Modifier.fillMaxWidth(),
            shape     = RoundedCornerShape(20.dp),
            colors    = CardDefaults.cardColors(containerColor = AppNavy),
            elevation = CardDefaults.cardElevation(4.dp)
        ) {
            Column(Modifier.padding(20.dp)) {

                // PNR row
                Row(
                    modifier              = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment     = Alignment.Top
                ) {
                    Column {
                        Text(LocalStrings.current.pnrStatus, fontSize = 9.sp, fontWeight = FontWeight.Black,
                            letterSpacing = 2.sp, color = Color.White.copy(0.50f))
                        Spacer(Modifier.height(2.dp))
                        Text(pnr.pnrNumber, fontSize = 26.sp, fontWeight = FontWeight.Black, color = Color.White)
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier.clip(RoundedCornerShape(50.dp))
                                .background(statusColor.copy(0.20f))
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                overallStatus.ifBlank { "UNKNOWN" },
                                fontSize = 12.sp, fontWeight = FontWeight.Bold, color = statusColor
                            )
                        }
                        if (pnr.chartStatus.isNotBlank()) {
                            Box(
                                modifier = Modifier.clip(RoundedCornerShape(50.dp))
                                    .background(if (chartReady) AppGreen.copy(0.15f) else Color.White.copy(0.10f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    pnr.chartStatus,
                                    fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                                    color = if (chartReady) AppGreen else Color.White.copy(0.65f)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Train name + meta
                Text(pnr.trainName.orEmpty().localTrainName(), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier              = Modifier.padding(top = 2.dp)
                ) {
                    Text(pnr.trainNumber.orEmpty(), fontSize = 12.sp, color = Color.White.copy(0.55f))
                    if (pnr.journeyClass.orEmpty().isNotBlank()) {
                        Box(Modifier.size(3.dp).clip(CircleShape).background(Color.White.copy(0.30f)))
                        Box(
                            modifier = Modifier.clip(RoundedCornerShape(4.dp))
                                .background(AppOrange.copy(0.25f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(pnr.journeyClass, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AppOrange)
                        }
                    }
                    if (pnr.quota.isNotBlank()) {
                        Box(Modifier.size(3.dp).clip(CircleShape).background(Color.White.copy(0.30f)))
                        Text(pnr.quota, fontSize = 11.sp, color = Color.White.copy(0.55f))
                    }
                }

                Spacer(Modifier.height(18.dp))

                // Route row
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val sFromTo = LocalStrings.current
                    Column(horizontalAlignment = Alignment.Start) {
                        Text(pnr.from, fontSize = 22.sp, fontWeight = FontWeight.Black, color = Color.White)
                        Text(sFromTo.fromLabel, fontSize = 9.sp, color = Color.White.copy(0.45f), letterSpacing = 1.sp)
                    }
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxWidth().height(1.dp)) {
                            drawLine(Color.White.copy(0.20f), Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
                        }
                        Icon(Icons.Outlined.DirectionsRailway, null, tint = AppOrange,
                            modifier = Modifier.clip(CircleShape).background(AppNavy).padding(5.dp).size(20.dp))
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(pnr.to, fontSize = 22.sp, fontWeight = FontWeight.Black, color = Color.White)
                        Text(sFromTo.toLabel, fontSize = 9.sp, color = Color.White.copy(0.45f), letterSpacing = 1.sp)
                    }
                }

                // Boarding point (if different from source)
                if (pnr.boardingPoint.isNotBlank() && pnr.boardingPoint != pnr.from) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Outlined.MyLocation, null, tint = AppOrange, modifier = Modifier.size(13.dp))
                        Text(
                            "Boarding at ${pnr.boardingPoint}",
                            fontSize = 12.sp, color = AppOrange, fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Date of journey
                if (pnr.dateOfJourney.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Outlined.CalendarToday, null, tint = Color.White.copy(0.50f), modifier = Modifier.size(13.dp))
                        Text(
                            pnr.dateOfJourney.substringBefore(" "),
                            fontSize = 12.sp, color = Color.White.copy(0.65f)
                        )
                        if (pnr.distance > 0) {
                            Box(Modifier.size(3.dp).clip(CircleShape).background(Color.White.copy(0.25f)))
                            Icon(Icons.Outlined.Straighten, null, tint = Color.White.copy(0.40f), modifier = Modifier.size(13.dp))
                            Text("${pnr.distance} km", fontSize = 12.sp, color = Color.White.copy(0.55f))
                        }
                    }
                }
            }
        }

        // ── Passenger details ─────────────────────────────────────────────────
        if (pnr.passengers.isNotEmpty()) {
            Card(
                modifier  = Modifier.fillMaxWidth(),
                shape     = RoundedCornerShape(16.dp),
                colors    = CardDefaults.cardColors(containerColor = AppCard),
                border    = BorderStroke(1.dp, AppBorder),
                elevation = CardDefaults.cardElevation(0.dp)
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
                    Text(
                        "PASSENGERS  ·  ${pnr.passengers.size}",
                        fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, color = AppMuted
                    )
                    Spacer(Modifier.height(12.dp))
                    pnr.passengers.forEachIndexed { index, p ->
                        if (index > 0) HorizontalDivider(color = AppBorder, thickness = 0.5.dp, modifier = Modifier.padding(vertical = 10.dp))
                        PassengerRow(p)
                    }
                }
            }
        }

        // ── Journey meta row ──────────────────────────────────────────────────
        val showMeta = pnr.bookingFare > 0 || pnr.ticketFare > 0 || pnr.reservationUpto.isNotBlank()
        if (showMeta) {
            Card(
                modifier  = Modifier.fillMaxWidth(),
                shape     = RoundedCornerShape(16.dp),
                colors    = CardDefaults.cardColors(containerColor = AppCard),
                border    = BorderStroke(1.dp, AppBorder),
                elevation = CardDefaults.cardElevation(0.dp)
            ) {
                Row(
                    modifier              = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    if (pnr.ticketFare > 0)
                        PNRMetaItem("FARE", "₹${pnr.ticketFare}")
                    if (pnr.reservationUpto.isNotBlank())
                        PNRMetaItem("RESERVED UPTO", pnr.reservationUpto)
                    if (pnr.boardingPoint.isNotBlank())
                        PNRMetaItem("BOARDING", pnr.boardingPoint)
                }
            }
        }

        // ── Info messages ─────────────────────────────────────────────────────
        if (pnr.informationMessage.isNotEmpty()) {
            Card(
                modifier  = Modifier.fillMaxWidth(),
                shape     = RoundedCornerShape(14.dp),
                colors    = CardDefaults.cardColors(containerColor = Color(0xFFFFF7ED)),
                border    = BorderStroke(1.dp, AppOrange.copy(0.20f)),
                elevation = CardDefaults.cardElevation(0.dp)
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    pnr.informationMessage.forEach { msg ->
                        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Outlined.Info, null, tint = AppOrange, modifier = Modifier.size(14.dp).padding(top = 2.dp))
                            Text(msg, fontSize = 12.sp, color = Color(0xFF92400E), lineHeight = 18.sp)
                        }
                    }
                }
            }
        }

        // ── Action buttons ────────────────────────────────────────────────────
        if (onViewRoute != null) {
            val sPnrAct = LocalStrings.current
            Button(
                onClick  = onViewRoute,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape    = RoundedCornerShape(14.dp),
                colors   = ButtonDefaults.buttonColors(containerColor = AppOrange)
            ) {
                Icon(Icons.Outlined.Map, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(sPnrAct.viewRouteSetAlerts, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }

        if (onSaveTicket != null) {
            val sSave = LocalStrings.current
            OutlinedButton(
                onClick  = onSaveTicket,
                enabled  = !isSaved,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape    = RoundedCornerShape(14.dp),
                colors   = ButtonDefaults.outlinedButtonColors(
                    contentColor         = if (isSaved) AppGreen else AppNavy,
                    disabledContentColor = AppGreen
                ),
                border = BorderStroke(1.dp, if (isSaved) AppGreen.copy(0.4f) else AppBorder)
            ) {
                Icon(
                    if (isSaved) Icons.Outlined.BookmarkAdded else Icons.Outlined.BookmarkAdd,
                    null, modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (isSaved) sSave.ticketSaved else sSave.saveTicket,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

// ── Per-passenger row ─────────────────────────────────────────────────────────

@Composable
private fun PassengerRow(p: Passenger) {
    val coach  = p.currentCoachId.ifBlank { p.bookingCoachId }
    val berth  = if (p.currentBerthNo > 0) p.currentBerthNo else p.bookingBerthNo
    val bCode  = p.currentBerthCode.ifBlank { p.bookingBerthCode }
    val status = p.currentStatus.ifBlank { p.bookingStatus }

    val isConf = status.contains("CNF", ignoreCase = true)
    val isWL   = status.contains("WL",  ignoreCase = true)
    val pColor = when { isConf -> AppGreen; isWL -> AppOrange; else -> AppMuted }

    Row(
        modifier          = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left: passenger number + berth type label
        Column {
            Text("Passenger ${p.serialNumber}", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AppTitle)
            if (bCode.isNotBlank()) {
                Text(berthFullName(bCode), fontSize = 12.sp, color = AppMuted)
            }
        }

        // Center: Coach + Berth number pills
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (coach.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(AppNavy.copy(0.08f))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(coach, fontSize = 16.sp, fontWeight = FontWeight.Black, color = AppNavy)
                        Text(LocalStrings.current.coachLabel, fontSize = 8.sp, color = AppMuted, letterSpacing = 0.8.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (berth > 0) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(AppOrange.copy(0.10f))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$berth", fontSize = 16.sp, fontWeight = FontWeight.Black, color = AppOrange)
                        Text(LocalStrings.current.berthLabel, fontSize = 8.sp, color = AppOrange.copy(0.70f), letterSpacing = 0.8.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Right: status chip
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(pColor.copy(0.12f))
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Text(status.ifBlank { "–" }, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = pColor)
        }
    }
}

@Composable
private fun PNRMetaItem(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.Black, color = AppNavy)
        Text(label, fontSize = 9.sp, color = AppMuted, letterSpacing = 1.sp, fontWeight = FontWeight.Bold)
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Train result card
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun TrainResultCard(train: Train, onTap: () -> Unit = {}) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = AppCard), border = BorderStroke(1.dp, AppBorder),
        elevation = CardDefaults.cardElevation(2.dp), onClick = onTap) {
        Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(AppOrange.copy(alpha = 0.10f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.DirectionsRailway, null, tint = AppOrange, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(train.name.orEmpty().localTrainName(), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF1565C0), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (train.source.orEmpty().isNotEmpty() && train.destination.orEmpty().isNotEmpty()) {
                    Text("${train.source} → ${train.destination}", fontSize = 12.sp, color = Zinc500)
                }
                Text(train.number.orEmpty(), fontSize = 12.sp, color = AppMuted, fontWeight = FontWeight.Medium)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(LocalStrings.current.routeLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AppOrange)
                Icon(Icons.Outlined.ChevronRight, null, tint = AppOrange, modifier = Modifier.size(16.dp))
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Route detail view — light background, alert buttons on future stops
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun RouteDetailView(
    train:        Train,
    schedule:     List<Station>,
    isLoading:    Boolean,
    currentIndex: Int,
    alerted:      Set<String>,
    isSaved:      Boolean,
    isPro:        Boolean,
    onAlertTap:   (Station) -> Unit,
    onBack:       () -> Unit,
    onTrack:      () -> Unit,
    onSave:       () -> Unit,
    onUpgrade:    () -> Unit
) {
    val listState = rememberLazyListState()
    val scope     = rememberCoroutineScope()
    val showGoTop by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }

    Box(Modifier.fillMaxSize()) {
    LazyColumn(
        state          = listState,
        modifier       = Modifier.fillMaxSize().background(AppBackground),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        item {
            Row(
                Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, "Back", tint = AppNavy)
                }
                Spacer(Modifier.width(4.dp))
                Column(Modifier.weight(1f)) {
                    Text(train.name.orEmpty().localTrainName(), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = AppNavy, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${train.number.orEmpty()}  ·  ${train.source.orEmpty().ifBlank { "–" }} → ${train.destination.orEmpty().ifBlank { "–" }}", fontSize = 12.sp, color = AppMuted)
                }
            }
            HorizontalDivider(color = AppBorder, thickness = 0.5.dp)
            // ── CTAs matching Track screen ────────────────────────────────
            Row(
                Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick  = { if (isPro) onTrack() else onUpgrade() },
                    modifier = Modifier.weight(1f),
                    shape    = RoundedCornerShape(14.dp),
                    colors   = ButtonDefaults.buttonColors(containerColor = AppOrange, contentColor = Color.White)
                ) {
                    Icon(Icons.Outlined.Map, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isPro) "Live Map" else "Live Map (Pro)", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                }
                OutlinedButton(
                    onClick  = onSave,
                    modifier = Modifier.weight(1f),
                    shape    = RoundedCornerShape(14.dp),
                    colors   = ButtonDefaults.outlinedButtonColors(contentColor = if (isSaved) AppOrange else AppNavy),
                    border   = BorderStroke(1.dp, if (isSaved) AppOrange.copy(0.5f) else AppBorder)
                ) {
                    Icon(if (isSaved) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isSaved) "Saved" else "Save Train", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1)
                }
            }
            HorizontalDivider(color = AppBorder, thickness = 0.5.dp)
        }

        if (isLoading) {
            item {
                Box(Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AppOrange, modifier = Modifier.size(36.dp))
                }
            }
            return@LazyColumn
        }

        item {
            val sStream = LocalStrings.current
            Spacer(Modifier.height(8.dp))
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
                Text(sStream.theStream, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, color = Color(0xFF005BA2))
                Text(sStream.stationsAlongRoute, fontSize = 22.sp, fontWeight = FontWeight.Black, color = AppNavy)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val sStr = LocalStrings.current
                    Text("${schedule.size} ${sStr.stopsLabel}", fontSize = 13.sp, color = AppMuted)
                    Text("·", fontSize = 13.sp, color = AppMuted)
                    Text("${sStr.tapSetAlertPre} ", fontSize = 13.sp, color = AppMuted)
                    Icon(Icons.Outlined.NotificationsNone, null, tint = AppMuted, modifier = Modifier.size(13.dp))
                    Text(" ${sStr.tapSetAlertPost}", fontSize = 13.sp, color = AppMuted)
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        if (schedule.isEmpty() && !isLoading) {
            item {
                Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                    Text("Schedule not available for this train.", fontSize = 14.sp, color = AppMuted, fontWeight = FontWeight.Medium)
                }
            }
            return@LazyColumn
        }

        itemsIndexed(schedule) { index, station ->
            SearchStationRow(
                station      = station,
                index        = index,
                currentIndex = currentIndex,
                isLast       = index == schedule.lastIndex,
                isAlerted    = station.code in alerted,
                onAlertTap   = { onAlertTap(station) }
            )
        }

        item {
            com.yatrain.app.ui.components.AdBannerCarousel(
                isPro    = isPro,
                modifier = Modifier.padding(vertical = 4.dp)
            )
        }
    }

    AnimatedVisibility(
        visible  = showGoTop,
        modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .shadow(8.dp, CircleShape)
                .clip(CircleShape)
                .background(Color.White)
                .clickable { scope.launch { listState.animateScrollToItem(0) } },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector        = Icons.Outlined.KeyboardArrowUp,
                contentDescription = "Go to top",
                tint               = AppNavy,
                modifier           = Modifier.size(24.dp)
            )
        }
    }
    } // end Box
}

// ─────────────────────────────────────────────────────────────────────────────
//  Station row (with alert bell for future stops)
// ─────────────────────────────────────────────────────────────────────────────

private val SearchPastColor    = Color(0xFF38BDF8)
private val SearchCurrentColor = AppOrange
private val SearchFutureColor  = Color(0xFFCDD5E0)

@Composable
private fun SearchStationRow(
    station:      Station,
    index:        Int,
    currentIndex: Int,
    isLast:       Boolean,
    isAlerted:    Boolean = false,
    onAlertTap:   (() -> Unit)? = null
) {
    val isPast    = index < currentIndex
    val isCurrent = index == currentIndex
    val isFuture  = index > currentIndex

    val nameColor = if (isPast) Color(0xFFA0AEC0) else AppNavy
    val metaColor = if (isPast) Color(0xFFCDD5E0) else AppMuted
    val timeColor = if (isCurrent) AppOrange else if (isPast) Color(0xFFA0AEC0) else AppNavy
    val lineColor = if (index < currentIndex) SearchPastColor else Color(0xFFE2E8F0)

    val alertColor by animateColorAsState(
        targetValue = if (isAlerted) AppOrange else AppMuted,
        animationSpec = tween(250), label = "alertColor"
    )

    val rawTime     = if (index == 0) station.departure.orEmpty() else station.arrival.orEmpty()
    val displayTime = rawTime.replace(".", ":").trim()
    val dayNum      = station.day.orEmpty().trim().toIntOrNull() ?: 1
    val daySuffix   = if (dayNum > 1) "+${dayNum - 1}" else ""

    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(28.dp)) {
            when {
                isCurrent -> Box(
                    Modifier.size(22.dp).clip(CircleShape).background(SearchCurrentColor.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) { Box(Modifier.size(14.dp).clip(CircleShape).background(SearchCurrentColor)) }
                isFuture  -> Box(
                    Modifier.size(14.dp).clip(CircleShape).background(Color.White).drawBehind {
                        drawCircle(SearchFutureColor, size.minDimension / 2f, style = Stroke(width = 2.dp.toPx()))
                    }
                )
                else      -> Box(Modifier.size(14.dp).clip(CircleShape).background(SearchPastColor))
            }
            if (!isLast) Box(Modifier.width(2.dp).height(72.dp).background(lineColor))
        }

        Spacer(Modifier.width(14.dp))

        Row(
            Modifier.weight(1f).padding(bottom = if (isLast) 4.dp else 0.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment     = Alignment.Top
        ) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    station.name.orEmpty(),
                    fontSize   = if (isCurrent) 17.sp else 16.sp,
                    fontWeight = if (isCurrent || isLast || index == 0) FontWeight.Bold else FontWeight.Normal,
                    color      = nameColor, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                    Text(station.code.orEmpty(), fontSize = 12.sp, color = metaColor, fontWeight = FontWeight.Medium)
                    if (station.halt > 0) { Text("·", fontSize = 11.sp, color = metaColor); Text("${station.halt}m halt", fontSize = 12.sp, color = metaColor) }
                    if (station.distance.orEmpty().isNotBlank() && station.distance != "0") { Text("·", fontSize = 11.sp, color = metaColor); Text("${station.distance} km", fontSize = 12.sp, color = metaColor) }
                }
                if (isCurrent) {
                    val sCurr = LocalStrings.current
                    Spacer(Modifier.height(5.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(AppOrange.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(AppOrange))
                        Text(sCurr.trainIsHereNow, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = AppOrange)
                    }
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                // Alert bell — future stops only
                if (isFuture && onAlertTap != null) {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(50.dp))
                            .background(if (isAlerted) AppOrange.copy(0.10f) else Color(0xFFF1F5F9))
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onAlertTap)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            if (isAlerted) Icons.Filled.Notifications else Icons.Outlined.NotificationsNone,
                            null, tint = alertColor, modifier = Modifier.size(14.dp)
                        )
                        Text(LocalStrings.current.alertLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = alertColor)
                    }
                    Spacer(Modifier.height(4.dp))
                }

                if (displayTime.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(displayTime, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = timeColor)
                        if (daySuffix.isNotBlank()) Text(daySuffix, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF6366F1))
                    }
                }
            }
        }
    }
    if (!isLast) Spacer(Modifier.height(4.dp))
}

// ─────────────────────────────────────────────────────────────────────────────
//  Alert Picker Sheet — light / white theme
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlertPickerSheet(
    station:     Station,
    trainNumber: String,
    onConfirm:   (Int) -> Unit,
    onDismiss:   () -> Unit
) {
    val sheetState  = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedMin by remember { mutableIntStateOf(15) }
    val options     = listOf(15, 30, 45, 60)

    val etaDisplay = station.arrival.orEmpty()
        .ifBlank { station.departure.orEmpty() }
        .replace(".", ":")
        .trim()
        .ifBlank { "–" }

    val sAp = LocalStrings.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState       = sheetState,
        containerColor   = Color.White,
        dragHandle       = { BottomSheetDefaults.DragHandle(color = Zinc300) }
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Bell icon — orange on light background
            Box(
                Modifier.size(56.dp).clip(CircleShape).background(AppOrange.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Notifications, null, tint = AppOrange, modifier = Modifier.size(28.dp))
            }

            Spacer(Modifier.height(12.dp))
            Text(sAp.arrivalAlert, fontSize = 22.sp, fontWeight = FontWeight.Black, color = AppNavy)
            Text(station.name.orEmpty(), fontSize = 14.sp, color = AppBody, textAlign = TextAlign.Center)

            if (trainNumber.isNotBlank() || etaDisplay != "–") {
                Text(
                    buildString {
                        if (trainNumber.isNotBlank()) append("Train $trainNumber")
                        if (etaDisplay != "–") { if (trainNumber.isNotBlank()) append(" · "); append("ETA $etaDisplay") }
                    },
                    fontSize = 13.sp, color = AppOrange, textAlign = TextAlign.Center,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(Modifier.height(24.dp))
            Text(sAp.wakeMeBeforeArrival, fontSize = 10.sp, letterSpacing = 1.2.sp, fontWeight = FontWeight.Bold, color = AppMuted)
            Spacer(Modifier.height(12.dp))

            // Minute pills
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { mins ->
                    val isSelected = mins == selectedMin
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSelected) AppNavy else Zinc100)
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { selectedMin = mins }
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                "$mins",
                                fontSize   = 20.sp,
                                fontWeight = FontWeight.Black,
                                color      = if (isSelected) Color.White else AppNavy
                            )
                            Text(
                                sAp.minLabel,
                                fontSize = 11.sp,
                                color    = if (isSelected) Color.White.copy(alpha = 0.75f) else AppMuted
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            // Set Alert button
            Button(
                onClick  = { onConfirm(selectedMin) },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape    = RoundedCornerShape(16.dp),
                colors   = ButtonDefaults.buttonColors(containerColor = AppOrange)
            ) {
                Icon(Icons.Filled.Notifications, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("${sAp.setAlertMin} $selectedMin ${sAp.minLabel}", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }

            Spacer(Modifier.height(8.dp))

            // Cancel
            TextButton(
                onClick  = onDismiss,
                modifier = Modifier.fillMaxWidth().height(44.dp),
                shape    = RoundedCornerShape(16.dp)
            ) {
                Text(sAp.cancel, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AppMuted)
            }
        }
    }
}

// ── PNR basic card (Free tier) ────────────────────────────────────────────────

@Composable
private fun PNRBasicCard(
    pnr: com.yatrain.app.models.PNRStatus,
    onTrack: () -> Unit,
    onUpgrade: () -> Unit
) {
    val s = LocalStrings.current
    Card(
        modifier  = Modifier.fillMaxWidth(),
        shape     = RoundedCornerShape(18.dp),
        colors    = CardDefaults.cardColors(containerColor = AppCard),
        border    = BorderStroke(1.dp, AppBorder),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {
        Column(Modifier.padding(18.dp)) {
            // Train name + PNR badge
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment     = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(pnr.trainName.orEmpty().ifBlank { pnr.trainNumber.orEmpty() }.localTrainName(), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AppTitle)
                    Text("${s.pnrLabel} ${pnr.pnrNumber}", fontSize = 11.sp, color = AppMuted)
                }
                val currentStatus = pnr.currentStatus.orEmpty()
                val statusColor = when {
                    currentStatus.startsWith("CNF", true) -> Color(0xFF22C55E)
                    currentStatus.startsWith("WL",  true) -> Color(0xFFEF4444)
                    currentStatus.startsWith("RAC", true) -> Color(0xFFF59E0B)
                    else -> AppMuted
                }
                Box(
                    Modifier.clip(RoundedCornerShape(8.dp)).background(statusColor.copy(0.12f)).padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(currentStatus.ifBlank { pnr.bookingStatus.orEmpty() }, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = statusColor)
                }
            }

            Spacer(Modifier.height(12.dp))

            // From → To
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(pnr.from.orEmpty(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = AppNavy)
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    androidx.compose.material3.HorizontalDivider(color = AppBorder, thickness = 1.dp)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(pnr.to.orEmpty(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = AppNavy)
                }
            }

            if (pnr.dateOfJourney.orEmpty().isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(pnr.dateOfJourney.orEmpty(), fontSize = 11.sp, color = AppMuted)
            }

            Spacer(Modifier.height(14.dp))

            // Locked details strip
            Card(
                modifier  = Modifier.fillMaxWidth(),
                shape     = RoundedCornerShape(12.dp),
                colors    = CardDefaults.cardColors(containerColor = AppNavy.copy(0.06f)),
                border    = BorderStroke(1.dp, AppNavy.copy(0.12f))
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Outlined.Lock, null, tint = AppNavy, modifier = Modifier.size(18.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.proLockedFeature, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AppNavy)
                        Text(s.freePnrHint, fontSize = 11.sp, color = AppMuted, lineHeight = 15.sp)
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Action row
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick  = onTrack,
                    modifier = Modifier.weight(1f),
                    shape    = RoundedCornerShape(14.dp),
                    border   = BorderStroke(1.dp, AppBorder)
                ) {
                    Icon(Icons.Outlined.Map, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.trackArrow, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick  = onUpgrade,
                    modifier = Modifier.weight(1f),
                    shape    = RoundedCornerShape(14.dp),
                    colors   = ButtonDefaults.buttonColors(containerColor = AppOrange)
                ) {
                    Icon(Icons.Outlined.Star, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.upgradeToPro, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
    }
}

// ── Generic Pro locked feature card ──────────────────────────────────────────

@Composable
private fun ProLockedCard(
    title: String,
    onUpgrade: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalStrings.current
    Card(
        modifier  = modifier.fillMaxWidth(),
        shape     = RoundedCornerShape(18.dp),
        colors    = CardDefaults.cardColors(containerColor = AppCard),
        border    = BorderStroke(1.dp, AppNavy.copy(0.15f)),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(AppNavy.copy(0.08f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.Lock, null, tint = AppNavy, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = AppTitle)
                Text(s.proLockedFeature, fontSize = 11.sp, color = AppMuted)
            }
            Button(
                onClick  = onUpgrade,
                shape    = RoundedCornerShape(10.dp),
                colors   = ButtonDefaults.buttonColors(containerColor = AppOrange),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(s.upgradeToPro, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Mumbai Local station typeahead suggestions dropdown
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun MlStationSuggestionsCard(
    suggestions: List<MlStation>,
    onSelect:    (MlStation) -> Unit,
    modifier:    Modifier = Modifier
) {
    Card(
        modifier  = modifier.fillMaxWidth(),
        shape     = RoundedCornerShape(16.dp),
        colors    = CardDefaults.cardColors(containerColor = Color.White),
        border    = BorderStroke(1.dp, AppBorder),
        elevation = CardDefaults.cardElevation(12.dp)
    ) {
        Column {
            suggestions.forEachIndexed { i, station ->
                if (i > 0) HorizontalDivider(color = AppBorder, thickness = 0.5.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect(station) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier         = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF1B8A4A).copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Tram, null, tint = Color(0xFF1B8A4A), modifier = Modifier.size(18.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(station.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            color = AppNavy, maxLines = 1)
                        Text("${station.code}  ·  ${station.line.displayName}", fontSize = 12.sp, color = AppMuted)
                    }
                    Icon(Icons.Outlined.ChevronRight, null, tint = AppOrange, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Station typeahead suggestions dropdown
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun StationSuggestionsCard(
    suggestions: List<StationInfo>,
    onSelect:    (StationInfo) -> Unit,
    modifier:    Modifier = Modifier
) {
    Card(
        modifier  = modifier.fillMaxWidth(),
        shape     = RoundedCornerShape(16.dp),
        colors    = CardDefaults.cardColors(containerColor = Color.White),
        border    = BorderStroke(1.dp, AppBorder),
        elevation = CardDefaults.cardElevation(12.dp)
    ) {
        Column {
            suggestions.forEachIndexed { i, station ->
                if (i > 0) HorizontalDivider(color = AppBorder, thickness = 0.5.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect(station) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier         = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(AppNavy.copy(0.08f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.LocationOn, null, tint = AppNavy, modifier = Modifier.size(18.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(station.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AppNavy, maxLines = 1)
                        Text("${station.code}  ·  ${station.city}", fontSize = 12.sp, color = AppMuted)
                    }
                    Icon(Icons.Outlined.ChevronRight, null, tint = AppOrange, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Train name suggestions card
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun TrainNameSuggestionsCard(
    suggestions: List<com.yatrain.app.ui.screens.track.TrainRef>,
    onSelect:    (com.yatrain.app.ui.screens.track.TrainRef) -> Unit,
    modifier:    Modifier = Modifier
) {
    Card(
        modifier  = modifier.fillMaxWidth(),
        shape     = RoundedCornerShape(16.dp),
        colors    = CardDefaults.cardColors(containerColor = Color.White),
        border    = BorderStroke(1.dp, AppBorder),
        elevation = CardDefaults.cardElevation(12.dp)
    ) {
        Column {
            suggestions.forEachIndexed { i, train ->
                if (i > 0) HorizontalDivider(color = AppBorder, thickness = 0.5.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect(train) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier         = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(AppOrange.copy(0.10f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.DirectionsRailway, null, tint = AppOrange, modifier = Modifier.size(18.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(train.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AppNavy, maxLines = 1)
                        Text(train.number, fontSize = 12.sp, color = AppMuted)
                    }
                    Icon(Icons.Outlined.ChevronRight, null, tint = AppOrange, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Station trains section — shown after selecting a station from typeahead
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun StationTrainsSection(
    station:    StationInfo,
    trains:     List<LiveTrainEntry>,
    isLoading:  Boolean = false,
    onTrainTap: (LiveTrainEntry) -> Unit,
    onClear:    () -> Unit
) {
    Column(modifier = Modifier.padding(horizontal = 18.dp)) {
        Row(
            modifier              = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment     = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    "TRAINS AT STATION",
                    fontSize = 10.sp, fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp, color = AppMuted
                )
                Text(station.name, fontSize = 20.sp, fontWeight = FontWeight.Black, color = AppNavy)
                val subtitle = listOfNotNull(
                    station.code.takeIf { it.isNotBlank() },
                    station.city.takeIf { it.isNotBlank() }
                ).joinToString("  ·  ")
                if (subtitle.isNotBlank())
                    Text(subtitle, fontSize = 12.sp, color = AppMuted)
            }
            IconButton(onClick = onClear) {
                Icon(Icons.Filled.Clear, null, tint = AppMuted)
            }
        }

        if (isLoading) {
            Box(
                Modifier.fillMaxWidth().height(120.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(32.dp), color = AppNavy, strokeWidth = 2.5.dp)
            }
        } else if (trains.isEmpty()) {
            Box(
                Modifier.fillMaxWidth().height(100.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("No scheduled trains found for this station.", fontSize = 13.sp, color = AppMuted)
            }
        } else {
            Card(
                modifier  = Modifier.fillMaxWidth(),
                shape     = RoundedCornerShape(18.dp),
                colors    = CardDefaults.cardColors(containerColor = AppCard),
                border    = BorderStroke(1.dp, AppBorder),
                elevation = CardDefaults.cardElevation(2.dp)
            ) {
                Column {
                    trains.forEachIndexed { i, train ->
                        if (i > 0) HorizontalDivider(
                            color = AppBorder, thickness = 0.5.dp,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )
                        StationTrainRow(train = train, onTap = { onTrainTap(train) }) {
                            com.yatrain.app.ui.screens.favourites.FavouriteHeartButton(train.number) {
                                // Station board: board here; the destination time isn't in this listing.
                                val dep = if (train.departure == "Last") train.arrival else train.departure
                                com.yatrain.app.services.favourites.FavouriteTrain(
                                    number = train.number, name = train.name,
                                    fromCode = station.code, fromName = station.name,
                                    toCode = train.toCode, toName = train.toName.ifBlank { train.toCode },
                                    departure = dep.replace(".", ":"), arrival = "")
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun StationTrainRow(train: LiveTrainEntry, onTap: () -> Unit, trailing: @Composable () -> Unit = {}) {
    val isDelayed   = train.delayMin > 0
    val delayLabel  = if (isDelayed) "+${train.delayMin}m" else "On time"
    val delayColor  = if (isDelayed) Color(0xFFE53935) else Color(0xFF22C55E)
    val depDisplay  = if (train.departure == "Last") train.arrival else train.departure

    Row(
        modifier          = Modifier
            .fillMaxWidth()
            .clickable(onClick = onTap)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier         = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(AppOrange.copy(0.10f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.DirectionsRailway, null, tint = AppOrange, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    train.name.localTrainName(),
                    fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1565C0),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text(delayLabel, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = delayColor)
            }
            Text(
                "${train.number}  ·  ${train.fromName} → ${train.toName}",
                fontSize = 11.sp, color = AppMuted,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                depDisplay.replace(".", ":"),
                fontSize = 14.sp, fontWeight = FontWeight.Bold, color = AppTitle
            )
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text("Track", fontSize = 11.sp, color = AppOrange, fontWeight = FontWeight.Medium)
                Icon(Icons.Outlined.ChevronRight, null, tint = AppOrange, modifier = Modifier.size(14.dp))
            }
        }
        trailing()
    }
}

// ── Android's own location (fallback when Play services has no fix) ───────────────

/** The newest last-known fix from the GPS and network providers, or null. */
@SuppressLint("MissingPermission")
private fun platformLastKnown(context: android.content.Context): android.location.Location? {
    val lm = context.getSystemService(android.content.Context.LOCATION_SERVICE) as? android.location.LocationManager ?: return null
    return listOf(android.location.LocationManager.GPS_PROVIDER, android.location.LocationManager.NETWORK_PROVIDER)
        .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
        .maxByOrNull { it.time }
}

/** One fresh fix from the best enabled provider (network first, it's quicker), or null after 20 s. */
@SuppressLint("MissingPermission")
private fun platformCurrentLocation(context: android.content.Context, done: (android.location.Location?) -> Unit) {
    val lm = context.getSystemService(android.content.Context.LOCATION_SERVICE) as? android.location.LocationManager
        ?: return done(null)
    val providers = listOf(android.location.LocationManager.NETWORK_PROVIDER, android.location.LocationManager.GPS_PROVIDER)
        .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
    if (providers.isEmpty()) return done(null)
    val main = android.os.Handler(android.os.Looper.getMainLooper())
    var finished = false
    val finish: (android.location.Location?) -> Unit = { loc -> if (!finished) { finished = true; done(loc) } }
    main.postDelayed({ finish(null) }, 20_000)
    try {
        for (p in providers) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                lm.getCurrentLocation(p, null, context.mainExecutor) { if (it != null) finish(it) }
            } else {
                @Suppress("DEPRECATION")
                lm.requestSingleUpdate(p, object : android.location.LocationListener {
                    override fun onLocationChanged(location: android.location.Location) = finish(location)
                    @Deprecated("Deprecated in Java") override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                }, android.os.Looper.getMainLooper())
            }
        }
    } catch (_: SecurityException) { finish(null) }
}
