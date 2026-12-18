package com.komanda.kiosk.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.komanda.kiosk.ui.theme.KomandaTokens
import com.komanda.kiosk.ui.theme.Zinc900

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EspressoCheckoutDialog(
    totalAmount: Double,
    aliasEnabled: Boolean = false,
    onSelectPaymentMethod: (method: String) -> Unit,
    onDismiss: () -> Unit
) {
    BasicAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .padding(16.dp)
            .widthIn(max = 640.dp)
            .fillMaxWidth(),
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = Zinc900,
            border = androidx.compose.foundation.BorderStroke(1.25.dp, KomandaTokens.PrismRingBrush),
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(32.dp)
            ) {
                Text(
                    text = "Elegí tu medio de pago",
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.height(4.dp))

                AmountText(
                    text = "Total a pagar: $${String.format(java.util.Locale.US, "%.2f", totalAmount)} ARS",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = KomandaTokens.AccentTertiary
                )

                Spacer(modifier = Modifier.height(32.dp))

                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    // Option 1: Efectivo
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = KomandaTokens.SurfaceDeep,
                        border = androidx.compose.foundation.BorderStroke(1.25.dp, KomandaTokens.AccentTertiary.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectPaymentMethod("cash") }
                    ) {
                        Row(
                            modifier = Modifier
                                .heightIn(min = 144.dp)
                                .padding(24.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "💵",
                                modifier = Modifier.clearAndSetSemantics {},
                                style = MaterialTheme.typography.headlineLarge
                            )
                            Spacer(modifier = Modifier.padding(8.dp))
                            Column {
                                Text(
                                    text = "Efectivo",
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 30.sp,
                                    lineHeight = 36.sp,
                                    color = KomandaTokens.TextPrimary
                                )
                                Text(
                                    text = "Se imprimirá un ticket para abonar en mostrador",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontSize = 20.sp,
                                    lineHeight = 28.sp,
                                    color = KomandaTokens.TextSecondary
                                )
                            }
                        }
                    }

                    // Option 2: QR Mercado Pago
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = KomandaTokens.SurfaceDeep,
                        border = androidx.compose.foundation.BorderStroke(1.dp, KomandaTokens.Border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectPaymentMethod("qr") }
                    ) {
                        Row(
                            modifier = Modifier
                                .heightIn(min = 144.dp)
                                .padding(24.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "📱",
                                modifier = Modifier.clearAndSetSemantics {},
                                style = MaterialTheme.typography.headlineLarge
                            )
                            Spacer(modifier = Modifier.padding(8.dp))
                            Column {
                                Text(
                                    text = "QR Mercado Pago",
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 30.sp,
                                    lineHeight = 36.sp,
                                    color = KomandaTokens.TextPrimary
                                )
                                Text(
                                    text = "Escanear desde la app de MP o billeteras interoperable (saldo y tarjetas)",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontSize = 20.sp,
                                    lineHeight = 28.sp,
                                    color = KomandaTokens.TextSecondary
                                )
                            }
                        }
                    }
                    if (aliasEnabled) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = KomandaTokens.SurfaceDeep,
                            border = androidx.compose.foundation.BorderStroke(1.dp, KomandaTokens.Border),
                            modifier = Modifier.fillMaxWidth().clickable { onSelectPaymentMethod("mp_alias") }
                        ) {
                            Column(Modifier.padding(24.dp)) {
                                Text("Transferencia por alias", fontWeight = FontWeight.Medium,
                                    fontSize = 30.sp, lineHeight = 36.sp, color = KomandaTokens.TextPrimary)
                                Text("Transferí el importe exacto desde tu banco o billetera.",
                                    fontSize = 20.sp, lineHeight = 28.sp, color = KomandaTokens.TextSecondary)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text("Volver al pedido", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
