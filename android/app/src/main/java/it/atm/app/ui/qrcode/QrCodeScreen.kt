package it.atm.app.ui.qrcode

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.nfc.NfcAdapter
import android.nfc.cardemulation.CardEmulation
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.graphics.ExperimentalAnimationGraphicsApi
import androidx.compose.animation.graphics.res.animatedVectorResource
import androidx.compose.animation.graphics.res.rememberAnimatedVectorPainter
import androidx.compose.animation.graphics.vector.AnimatedImageVector
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBackIos
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import coil.compose.AsyncImage
import it.atm.app.R
import it.atm.app.data.local.PassArtwork
import it.atm.app.nfc.NfcHostApduService
import it.atm.app.qr.BarcodeEncoder
import kotlinx.coroutines.delay
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

// This page follows ATM's own branding, so it deliberately ignores the dynamic Material colours.
private data class PassColors(
    val background: Color,
    val surface: Color,
    val text: Color,
    val mutedText: Color,
    val divider: Color,
    val accent: Color,
    val onAccent: Color,
    val contactlessReady: Color,
    val contactlessDone: Color,
    val contactlessError: Color
)

private val LightPassColors = PassColors(
    background = Color.White,
    surface = Color.White,
    text = Color(0xFF1D2939),
    mutedText = Color(0xFF667085),
    divider = Color(0xFFD0D5DD),
    accent = Color(0xFFCF3700),
    onAccent = Color.White,
    contactlessReady = Color(0xFF3B82F7),
    contactlessDone = Color(0xFF027A48),
    contactlessError = Color(0xFFC20202)
)

private val DarkPassColors = PassColors(
    background = Color(0xFF000D27),
    surface = Color(0xFF1D2939),
    text = Color.White,
    mutedText = Color(0xFFE4E7ED),
    divider = Color(0xFF475467),
    accent = Color(0xFFF06123),
    onAccent = Color(0xFF1D2939),
    contactlessReady = Color(0xFF3B82F7),
    contactlessDone = Color(0xFF32D583),
    contactlessError = Color(0xFFF04438)
)

private val DarkText = Color(0xFF1D2939)
private val SuccessGreen = Color(0xFF027A48)
private val ErrorRed = Color(0xFFC62828)
private val LocalPassArtwork = staticCompositionLocalOf { PassArtwork() }

private val BodyStyle: TextStyle
    @Composable @ReadOnlyComposable
    get() = TextStyle(
        fontFamily = LocalPassArtwork.current.bodyFont,
        fontSize = 14.sp,
        lineHeight = 20.sp
    )
private val HeadingStyle: TextStyle
    @Composable @ReadOnlyComposable
    get() = TextStyle(
        fontFamily = LocalPassArtwork.current.headingFont,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    )
private val DateFormat = DateTimeFormatter.ofPattern("dd/MM/yy")

@Composable
fun SubscriptionPage(
    viewModel: QrCodeViewModel,
    onDismiss: () -> Unit
) {
    val pass by viewModel.pass.collectAsState()
    val artwork by viewModel.artwork.collectAsState()
    val qrBitmap by viewModel.qrBitmap.collectAsState()
    val error by viewModel.error.collectAsState()
    val isServingNfc by viewModel.isServingNfc.collectAsState()
    val isPreparing by viewModel.isPreparing.collectAsState()
    val secondsRemaining by viewModel.secondsRemaining.collectAsState()
    var tab by rememberSaveable { mutableStateOf(PassTab.QR_CODE) }

    val context = LocalContext.current
    val isHceSupported = remember(context) {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION)
    }

    val isNfcEnabled = rememberNfcEnabled()

    BackHandler(onBack = onDismiss)
    KeepScreenOn()
    if (isHceSupported && isNfcEnabled) PreferredNfcService()
    if (tab == PassTab.QR_CODE) FullBrightness()

    CompositionLocalProvider(LocalPassArtwork provides artwork) {
        PassContent(
            pass = pass,
            tab = tab,
            onTabChange = { tab = it },
            contactless = contactlessStatus(
                isSupported = isHceSupported,
                isNfcEnabled = isNfcEnabled,
                isServingPass = isServingNfc,
                isPreparing = isPreparing
            ),
            readerDone = rememberReaderDone(),
            qrBitmap = qrBitmap,
            secondsRemaining = secondsRemaining,
            error = error,
            onBack = onDismiss
        )
    }
}

@Composable
private fun KeepScreenOn() {
    val window = (LocalContext.current as? Activity)?.window
    DisposableEffect(window) {
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
}

@Composable
private fun FullBrightness() {
    val window = (LocalContext.current as? Activity)?.window
    DisposableEffect(window) {
        val original = window?.attributes?.screenBrightness
            ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window?.attributes = window?.attributes?.apply { screenBrightness = 1f }
        onDispose {
            window?.attributes = window?.attributes?.apply { screenBrightness = original }
        }
    }
}

/**
 * Sends readers to this app while the pass is open, on either tab. The official app registers the
 * same AID, so with both installed Android could otherwise pick that one or ask the user.
 */
@Composable
private fun PreferredNfcService() {
    val activity = LocalContext.current as? Activity ?: return
    LifecycleResumeEffect(activity) {
        val cardEmulation = NfcAdapter.getDefaultAdapter(activity)?.let(CardEmulation::getInstance)
        cardEmulation?.setPreferredService(
            activity,
            ComponentName(activity, NfcHostApduService::class.java)
        )
        onPauseOrDispose { cardEmulation?.unsetPreferredService(activity) }
    }
}

@Composable
private fun rememberNfcEnabled(): Boolean {
    val context = LocalContext.current
    val adapter = remember(context) { NfcAdapter.getDefaultAdapter(context) }
    var enabled by remember { mutableStateOf(adapter?.isEnabled == true) }

    LifecycleResumeEffect(adapter) {
        enabled = adapter?.isEnabled == true
        onPauseOrDispose {}
    }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                enabled = adapter?.isEnabled == true
            }
        }
        // Exported: the broadcast comes from the NFC process, which does not run as system.
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED),
            ContextCompat.RECEIVER_EXPORTED
        )
        onDispose { context.unregisterReceiver(receiver) }
    }
    return enabled
}

/**
 * True for a moment after a reader completes its exchange with [NfcHostApduService]. That only
 * means the data was read, not that the gate accepted the pass.
 */
@Composable
private fun rememberReaderDone(): Boolean {
    val context = LocalContext.current
    // The service can report the same tap more than once; repeats only extend the state.
    var exchanges by remember { mutableIntStateOf(0) }
    var isDone by remember { mutableStateOf(false) }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                exchanges++
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(NfcHostApduService.ACTION_EXCHANGE_COMPLETE),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose { context.unregisterReceiver(receiver) }
    }
    LaunchedEffect(exchanges) {
        if (exchanges == 0) return@LaunchedEffect
        isDone = true
        delay(READER_DONE_MILLIS)
        isDone = false
    }
    return isDone
}

private const val READER_DONE_MILLIS = 2_500L

@Composable
private fun PassContent(
    pass: PassInfo?,
    tab: PassTab,
    onTabChange: (PassTab) -> Unit,
    contactless: ContactlessStatus,
    readerDone: Boolean,
    qrBitmap: Bitmap?,
    secondsRemaining: Int,
    error: String?,
    onBack: () -> Unit,
    today: LocalDate = LocalDate.now()
) {
    val colors = if (isSystemInDarkTheme()) DarkPassColors else LightPassColors
    var showHelp by remember { mutableStateOf(false) }
    var showDetails by remember { mutableStateOf(false) }
    var isQrEnlarged by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = colors.background,
        contentColor = colors.text
    ) {
        Column(modifier = Modifier.statusBarsPadding().navigationBarsPadding()) {
            PassTopBar(colors, onBack)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 24.dp)
            ) {
                if (pass != null) {
                    PassCard(pass, today, Modifier.align(Alignment.CenterHorizontally))
                    Spacer(Modifier.height(24.dp))
                }
                PassTabs(tab, colors, onTabChange)
                Spacer(Modifier.height(24.dp))
                when (tab) {
                    PassTab.QR_CODE -> QrPanel(qrBitmap, secondsRemaining, error, colors) {
                        isQrEnlarged = true
                    }
                    PassTab.CONTACTLESS -> ContactlessIcon(contactless, readerDone, colors)
                }
                HelpLink(tab, colors, Modifier.align(Alignment.CenterHorizontally)) {
                    showHelp = true
                }
                if (tab == PassTab.CONTACTLESS) ContactlessAlert(contactless, error)
                if (pass != null) {
                    Spacer(Modifier.height(24.dp))
                    PassSummary(pass, today, colors)
                }
            }

            Button(
                onClick = { showDetails = true },
                enabled = pass != null,
                modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 48.dp),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.onAccent
                )
            ) {
                Text(
                    stringResource(R.string.pass_details),
                    style = BodyStyle,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Drawn in this window rather than in a dialog, which would drop the full brightness.
        if (isQrEnlarged && qrBitmap != null) EnlargedQr(qrBitmap) { isQrEnlarged = false }
    }

    if (showHelp) HelpDialog(tab, colors) { showHelp = false }
    if (showDetails && pass != null) DetailsSheet(pass, colors) { showDetails = false }
}

@Composable
private fun PassTopBar(colors: PassColors, onBack: () -> Unit) {
    Box(modifier = Modifier.fillMaxWidth().height(56.dp), contentAlignment = Alignment.Center) {
        IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBackIos,
                contentDescription = stringResource(R.string.pass_back),
                tint = colors.accent,
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            stringResource(R.string.pass_title),
            fontFamily = LocalPassArtwork.current.headingFont,
            fontWeight = FontWeight.Medium,
            fontSize = 16.sp
        )
    }
}

@Composable
private fun PassTabs(selected: PassTab, colors: PassColors, onSelect: (PassTab) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().selectableGroup()) {
        PassTab.entries.forEach { tab ->
            val isSelected = tab == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .selectable(isSelected, role = Role.Tab) { onSelect(tab) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    stringResource(
                        when (tab) {
                            PassTab.CONTACTLESS -> R.string.pass_tab_contactless
                            PassTab.QR_CODE -> R.string.pass_tab_qr
                        }
                    ),
                    style = BodyStyle,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(if (isSelected) 3.dp else 1.dp)
                        .background(if (isSelected) colors.accent else colors.divider)
                )
            }
        }
    }
}

private enum class ContactlessAnimation(@DrawableRes val drawable: Int, @StringRes val label: Int) {
    WAITING(R.drawable.avd_contactless_waiting, R.string.pass_ready),
    SUCCESS(R.drawable.avd_contactless_success, R.string.pass_reader_done),
    ERROR(R.drawable.avd_contactless_error, R.string.pass_nfc_off_title)
}

@Composable
private fun ContactlessIcon(status: ContactlessStatus, readerDone: Boolean, colors: PassColors) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        if (status == ContactlessStatus.PREPARING) {
            Box(Modifier.size(100.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.accent)
            }
        } else {
            val animation = when {
                status != ContactlessStatus.READY -> ContactlessAnimation.ERROR
                readerDone -> ContactlessAnimation.SUCCESS
                else -> ContactlessAnimation.WAITING
            }
            ContactlessAnimationImage(
                animation,
                tint = when (animation) {
                    ContactlessAnimation.WAITING -> colors.contactlessReady
                    ContactlessAnimation.SUCCESS -> colors.contactlessDone
                    ContactlessAnimation.ERROR -> colors.contactlessError
                }
            )
        }
    }
}

/**
 * Waiting loops; success and error play once and hold their last frame. All three start on the
 * same frame, so switching between them is seamless.
 */
@OptIn(ExperimentalAnimationGraphicsApi::class)
@Composable
private fun ContactlessAnimationImage(animation: ContactlessAnimation, tint: Color) {
    val image = AnimatedImageVector.animatedVectorResource(animation.drawable)
    val isStill = LocalInspectionMode.current
    val loops = animation == ContactlessAnimation.WAITING
    var cycle by remember(animation) { mutableIntStateOf(0) }
    key(animation, cycle) {
        var atEnd by remember { mutableStateOf(isStill && !loops) }
        LaunchedEffect(Unit) {
            if (isStill) return@LaunchedEffect
            atEnd = true
            // Follows the system animation speed; when animations are off the first frame stays.
            val speed = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
            if (loops && speed > 0f) {
                delay((image.totalDuration * speed).toLong())
                cycle++
            }
        }
        Image(
            rememberAnimatedVectorPainter(image, atEnd),
            contentDescription = stringResource(animation.label),
            colorFilter = ColorFilter.tint(tint),
            modifier = Modifier
                .size(100.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }
        )
    }
}

@Composable
private fun ContactlessAlert(status: ContactlessStatus, error: String?) {
    val body = when (status) {
        ContactlessStatus.PREPARING, ContactlessStatus.READY -> return
        ContactlessStatus.NFC_OFF -> stringResource(R.string.pass_nfc_off_body)
        ContactlessStatus.UNSUPPORTED -> stringResource(R.string.pass_unsupported_body)
        ContactlessStatus.NOT_ACTIVATED ->
            error ?: stringResource(R.string.pass_not_activated_body)
    }
    Column(
        modifier = Modifier
            .padding(top = 18.dp)
            .fillMaxWidth()
            .background(Color(0xFFFCE8E6), RoundedCornerShape(8.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .size(24.dp)
                    .background(ErrorRed, RoundedCornerShape(4.dp))
                    .padding(4.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(R.string.pass_nfc_off_title),
                style = BodyStyle,
                fontWeight = FontWeight.SemiBold,
                color = DarkText
            )
        }
        Text(
            buildAnnotatedString {
                append(body)
                if (error == null) {
                    append(" ")
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                        append(stringResource(R.string.pass_use_qr))
                    }
                }
            },
            style = BodyStyle,
            color = DarkText
        )
    }
}

@Composable
private fun QrPanel(
    bitmap: Bitmap?,
    secondsRemaining: Int,
    error: String?,
    colors: PassColors,
    onEnlarge: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (bitmap != null) {
            Text(
                boldMarkup(stringResource(R.string.pass_qr_regeneration, secondsRemaining)),
                style = BodyStyle,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
        }
        when {
            // The tile stays white in dark mode: readers need the contrast and the quiet zone.
            bitmap != null -> Image(
                bitmap.asImageBitmap(),
                contentDescription = stringResource(R.string.pass_tab_qr),
                modifier = Modifier
                    .size(150.dp)
                    .background(Color.White)
                    .clickable(
                        onClickLabel = stringResource(R.string.pass_qr_enlarge),
                        role = Role.Button,
                        onClick = onEnlarge
                    )
            )
            error != null -> Text(error, style = BodyStyle, textAlign = TextAlign.Center)
            else -> Box(Modifier.size(150.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.accent)
            }
        }
    }
}

@Composable
private fun EnlargedQr(bitmap: Bitmap, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .clickable(onClickLabel = stringResource(R.string.pass_back), onClick = onClose),
        contentAlignment = Alignment.Center
    ) {
        Image(
            bitmap.asImageBitmap(),
            contentDescription = stringResource(R.string.pass_tab_qr),
            modifier = Modifier.fillMaxWidth().aspectRatio(1f)
        )
    }
}

/** Renders the `**bold**` markers used by the pass texts. */
private fun boldMarkup(text: String): AnnotatedString = buildAnnotatedString {
    text.split("**").forEachIndexed { index, part ->
        if (index % 2 == 0) append(part)
        else withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(part) }
    }
}

@Composable
private fun HelpLink(
    tab: PassTab,
    colors: PassColors,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            helpTitle(tab),
            style = BodyStyle,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.accent,
            textDecoration = TextDecoration.Underline,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun helpTitle(tab: PassTab): String = stringResource(
    when (tab) {
        PassTab.CONTACTLESS -> R.string.pass_contactless_help_title
        PassTab.QR_CODE -> R.string.pass_qr_help_title
    }
)

@Composable
private fun PassSummary(pass: PassInfo, today: LocalDate, colors: PassColors) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(
                when (pass.validityOn(today)) {
                    PassValidity.VALID -> R.string.pass_current_subscription
                    PassValidity.NOT_STARTED -> R.string.pass_next_subscription
                    PassValidity.EXPIRED, PassValidity.UNKNOWN -> R.string.pass_last_subscription
                }
            ),
            style = HeadingStyle
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = colors.surface,
            contentColor = colors.text,
            shadowElevation = 6.dp
        ) {
            Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                Box(
                    Modifier
                        .padding(vertical = 12.dp)
                        .width(4.dp)
                        .fillMaxHeight()
                        .background(colors.accent, RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
                )
                Column(
                    modifier = Modifier.weight(1f).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        stringResource(R.string.pass_subscription_label),
                        style = BodyStyle,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.mutedText
                    )
                    Text(
                        pass.title,
                        style = BodyStyle,
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (pass.startDate != null && pass.endDate != null) {
                        Text(
                            boldMarkup(
                                stringResource(
                                    R.string.pass_validity,
                                    pass.startDate.format(DateFormat),
                                    pass.endDate.format(DateFormat)
                                )
                            ),
                            style = BodyStyle,
                            fontSize = 16.sp,
                            lineHeight = 22.sp
                        )
                    }
                }
            }
        }
    }
}

private fun PassInfo.validityRange(): String? =
    listOfNotNull(startDate, endDate)
        .takeIf { it.isNotEmpty() }
        ?.joinToString(" - ") { it.format(DateFormat) }

private val PlainCardBrush = Brush.linearGradient(listOf(Color(0xFFB93100), Color(0xFFDB4A12)))

@Composable
private fun PassCard(pass: PassInfo, today: LocalDate, modifier: Modifier = Modifier) {
    val artwork = LocalPassArtwork.current
    Surface(
        modifier = modifier.widthIn(max = 400.dp).fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = LightPassColors.accent,
        contentColor = Color.White,
        shadowElevation = 6.dp
    ) {
        Box {
            if (artwork.cardBackground != null) {
                Image(
                    artwork.cardBackground,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
            } else {
                Box(Modifier.matchParentSize().background(PlainCardBrush))
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    // A minimum rather than a fixed ratio, so large font sizes don't clip.
                    .heightIn(min = 196.dp)
                    .padding(start = 20.dp, top = 16.dp, end = 20.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.pass_card_label),
                        style = BodyStyle,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    if (artwork.logo != null) {
                        Image(
                            artwork.logo,
                            contentDescription = "ATM",
                            colorFilter = ColorFilter.tint(Color.White),
                            modifier = Modifier.height(20.dp)
                        )
                    } else {
                        Text("ATM", style = BodyStyle, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    HolderPhoto(pass.photoUrl)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ValidityPill(pass, today)
                        Text(
                            pass.holder,
                            style = BodyStyle,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 18.sp,
                            lineHeight = 24.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (pass.cardNumber.isNotBlank()) {
                            Text(pass.cardNumber, style = BodyStyle, fontSize = 16.sp)
                        }
                    }
                }
            }
        }
    }
}

/** The avatar sits underneath, so it stays visible until a photo loads. */
@Composable
private fun HolderPhoto(url: String?) {
    val missingAvatar = LocalPassArtwork.current.missingAvatar
    Box(
        modifier = Modifier
            .size(85.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(DarkText),
        contentAlignment = Alignment.Center
    ) {
        if (missingAvatar != null) {
            Image(
                missingAvatar,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                Icons.Rounded.Person,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(40.dp)
            )
        }
        AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun ValidityPill(pass: PassInfo, today: LocalDate) {
    val validity = pass.validityOn(today)
    val label = when (validity) {
        PassValidity.VALID -> stringResource(R.string.pass_valid)
        PassValidity.NOT_STARTED ->
            stringResource(R.string.pass_valid_from, pass.startDate?.format(DateFormat).orEmpty())
        PassValidity.EXPIRED -> stringResource(R.string.pass_expired)
        PassValidity.UNKNOWN -> return
    }
    val isExpired = validity == PassValidity.EXPIRED
    Row(
        modifier = Modifier
            .background(if (isExpired) Color(0xFFFEE4E2) else Color(0xFFD1FADF), CircleShape)
            .padding(start = 6.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            if (isExpired) Icons.Rounded.Close else Icons.Rounded.Check,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier
                .size(16.dp)
                .background(
                    if (isExpired) ErrorRed else SuccessGreen,
                    CircleShape
                )
                .padding(2.dp)
        )
        Text(label, style = BodyStyle, fontSize = 13.sp, lineHeight = 18.sp, color = DarkText)
    }
}

@Composable
private fun HelpDialog(tab: PassTab, colors: PassColors, onDismiss: () -> Unit) {
    val artwork = LocalPassArtwork.current
    val photo: File?
    val icon: ImageVector
    val body: String
    when (tab) {
        PassTab.CONTACTLESS -> {
            photo = artwork.contactlessHowTo
            icon = Icons.Rounded.Nfc
            body = stringResource(R.string.pass_contactless_help_body)
        }
        PassTab.QR_CODE -> {
            photo = artwork.qrHowTo
            icon = Icons.Rounded.QrCode2
            body = stringResource(R.string.pass_qr_help_body)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        titleContentColor = colors.text,
        textContentColor = colors.text,
        shape = RoundedCornerShape(16.dp),
        title = { Text(helpTitle(tab), style = HeadingStyle) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (photo != null) {
                    AsyncImage(
                        model = photo,
                        contentDescription = null,
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    )
                } else {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(72.dp).align(Alignment.CenterHorizontally)
                    )
                }
                Text(body, style = BodyStyle)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    stringResource(R.string.ok),
                    style = BodyStyle,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.accent
                )
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailsSheet(pass: PassInfo, colors: PassColors, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        contentColor = colors.text
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(stringResource(R.string.pass_title), style = HeadingStyle)
            listOf(
                R.string.pass_detail_subscription to pass.title,
                R.string.pass_detail_holder to pass.holder,
                R.string.pass_detail_validity to pass.validityRange().orEmpty(),
                R.string.pass_detail_card_number to pass.cardNumber
            ).filter { it.second.isNotBlank() }.forEach { (label, value) ->
                Column {
                    Text(stringResource(label), style = BodyStyle, color = colors.mutedText)
                    Text(value, style = BodyStyle, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private val PreviewToday = LocalDate.of(2026, 12, 24)
private val PreviewPass = PassInfo(
    title = "Annuale Under27 urbano",
    holder = "Mario Rossi",
    cardNumber = "1234567890",
    startDate = LocalDate.of(2026, 10, 1),
    endDate = LocalDate.of(2027, 9, 30)
)

@Composable
private fun PassPreview(
    tab: PassTab,
    status: ContactlessStatus = ContactlessStatus.READY,
    pass: PassInfo = PreviewPass,
    readerDone: Boolean = false
) {
    PassContent(
        pass = pass,
        tab = tab,
        onTabChange = {},
        contactless = status,
        readerDone = readerDone,
        qrBitmap = remember {
            BarcodeEncoder.generateQr("preview".toByteArray(), 512)
        },
        secondsRemaining = 7,
        error = null,
        onBack = {},
        today = PreviewToday
    )
}

@Preview(name = "Contactless ready", locale = "it", heightDp = 800)
@Composable
private fun ContactlessReadyPreview() = PassPreview(PassTab.CONTACTLESS)

@Preview(name = "Reader finished", locale = "it", heightDp = 800)
@Composable
private fun ReaderDonePreview() = PassPreview(PassTab.CONTACTLESS, readerDone = true)

@Preview(name = "NFC off", locale = "it", heightDp = 800)
@Composable
private fun NfcOffPreview() = PassPreview(PassTab.CONTACTLESS, ContactlessStatus.NFC_OFF)

@Preview(name = "QR code", locale = "it", heightDp = 800)
@Composable
private fun QrCodePreview() = PassPreview(PassTab.QR_CODE)

@Preview(name = "Expired", heightDp = 800)
@Composable
private fun ExpiredPreview() =
    PassPreview(PassTab.QR_CODE, pass = PreviewPass.copy(endDate = LocalDate.of(2026, 11, 30)))

@Preview(
    name = "Dark",
    locale = "it",
    heightDp = 800,
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Composable
private fun DarkPreview() = PassPreview(PassTab.CONTACTLESS)
