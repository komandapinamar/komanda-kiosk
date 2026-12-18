package com.komanda.kiosk.ui.qr

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.komanda.kiosk.core.network.KioskPaymentSessionResponse
import com.komanda.kiosk.core.network.KioskPaymentStatusResponse
import com.komanda.kiosk.ui.theme.KomandaTokens
import com.komanda.kiosk.ui.theme.Zinc800
import com.komanda.kiosk.ui.theme.Zinc900
import com.komanda.kiosk.ui.theme.Zinc950
import kotlinx.coroutines.delay
import com.komanda.kiosk.ui.AmountText
import android.os.SystemClock
import androidx.compose.ui.window.DialogProperties

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KioskQrPaymentDialog(
    session: KioskPaymentSessionResponse,
    onPollStatus: suspend (attemptId: String) -> KioskPaymentStatusResponse?,
    onStatus: (String, KioskPaymentStatusResponse) -> Boolean,
    onCancel: (attemptId: String) -> Unit,
    notice: String?
) {
    val byAlias = !session.alias.isNullOrBlank()
    var secondsRemaining by remember(session.paymentAttemptId) {
        mutableIntStateOf(session.timeoutSeconds)
    }
    var deadline by remember(session.paymentAttemptId) {
        mutableLongStateOf(SystemClock.elapsedRealtime() + session.timeoutSeconds * 1000L)
    }

    LaunchedEffect(session.paymentAttemptId) {
        while (true) {
            secondsRemaining = ((deadline - SystemClock.elapsedRealtime() + 999L) / 1000L).coerceAtLeast(0).toInt()
            delay(250L)
        }
    }

    LaunchedEffect(session.paymentAttemptId) {
        while (true) {
            val status = onPollStatus(session.paymentAttemptId)
            if (status != null) {
                if (onStatus(session.paymentAttemptId, status)) return@LaunchedEffect
                status.secondsRemaining?.let {
                    deadline = SystemClock.elapsedRealtime() + it * 1000L
                }
            }
            delay(if (byAlias) 5000L else if (status != null) 750L else 1500L)
        }
    }

    val isUrgent = secondsRemaining <= 30
    val timerColor = if (isUrgent) Color(0xFFEF4444) else KomandaTokens.AccentTertiary
    val progress = (secondsRemaining.toFloat() / session.timeoutSeconds.coerceAtLeast(1)).coerceIn(0f, 1f)
    val minutes = secondsRemaining / 60
    val seconds = secondsRemaining % 60
    val formattedTime = String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds)

    BasicAlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = Zinc900,
            border = androidx.compose.foundation.BorderStroke(1.25.dp, KomandaTokens.PrismRingBrush),
            tonalElevation = 8.dp,
            modifier = Modifier.width(540.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(32.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (byAlias) "TRANSFERENCIA A MERCADO PAGO" else "PAGO CON QR",
                    color = KomandaTokens.AccentTertiary,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.05.em
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = if (byAlias) "Transferí el importe exacto" else "Escaneá para pagar",
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 24.sp),
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )

                Spacer(modifier = Modifier.height(6.dp))

                AmountText(
                    text = "Total: $${session.total} ${session.currency}",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = KomandaTokens.AccentTertiary
                )

                Spacer(modifier = Modifier.height(20.dp))

                // QR Code Display
                if (secondsRemaining > 0 && byAlias) {
                    Text(session.alias.orEmpty(), color = Color.White, fontSize = 30.sp,
                        fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(session.holder.orEmpty(), color = KomandaTokens.TextSecondary, fontSize = 20.sp,
                        textAlign = TextAlign.Center)
                } else if (secondsRemaining > 0) QrCodeDisplay(
                    content = session.qrData,
                    sizeDp = 360.dp,
                    quietZoneDp = 16.dp
                )

                Spacer(modifier = Modifier.height(20.dp))

                // Timer & Progress
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isUrgent) "¡Tiempo por expirar!" else "Tiempo restante:",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (isUrgent) Color(0xFFEF4444) else Color.White.copy(alpha = 0.6f)
                        )
                        Text(
                            text = formattedTime,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = timerColor
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp),
                        color = timerColor,
                        trackColor = Zinc950
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = notice ?: if (secondsRemaining == 0) "Verificando el estado del pago…"
                        else if (byAlias) "Verificá el titular e incluí los centavos. La acreditación se confirma automáticamente."
                        else "Apuntá la cámara con Mercado Pago o tu billetera interoperable favorita.",
                    fontSize = 14.sp,
                    color = Color.White.copy(alpha = 0.6f),
                    textAlign = TextAlign.Center,
                    lineHeight = 18.sp
                )

                Spacer(modifier = Modifier.height(24.dp))

                Button(
                    enabled = !byAlias || secondsRemaining > 0,
                    onClick = { onCancel(session.paymentAttemptId) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = CircleShape,
                    border = androidx.compose.foundation.BorderStroke(1.dp, KomandaTokens.Border),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = KomandaTokens.SurfacePill,
                        contentColor = KomandaTokens.TextPrimary
                    )
                ) {
                    Text(
                        text = if (byAlias) "Todavía no transferí · Cancelar" else "Cancelar y volver",
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}
