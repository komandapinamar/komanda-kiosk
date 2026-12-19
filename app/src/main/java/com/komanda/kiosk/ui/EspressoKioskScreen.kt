package com.komanda.kiosk.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.komanda.kiosk.core.network.CatalogItemDto
import com.komanda.kiosk.ui.qr.KioskQrPaymentDialog
import com.komanda.kiosk.ui.theme.KomandaTokens
import com.komanda.kiosk.ui.theme.Zinc400
import com.komanda.kiosk.ui.theme.Zinc700
import com.komanda.kiosk.ui.theme.Zinc800
import com.komanda.kiosk.ui.theme.Zinc900
import com.komanda.kiosk.ui.theme.Zinc950
import kotlinx.coroutines.launch

enum class KioskViewMode {
    HUB,
    SCANNER,
    LIST
}

@Composable
fun EspressoKioskScreen(
    espressoManager: EspressoManager,
    onNavigateToBackoffice: () -> Unit,
    onNavigateToSettings: () -> Unit = onNavigateToBackoffice,
    onConfirmCheckout: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val categories by espressoManager.categories.collectAsStateWithLifecycle()
    val items by espressoManager.items.collectAsStateWithLifecycle()
    val cart by espressoManager.cart.collectAsStateWithLifecycle()
    val selectedCategory by espressoManager.selectedCategoryId.collectAsStateWithLifecycle()
    val searchQuery by espressoManager.searchQuery.collectAsStateWithLifecycle()
    val isLoading by espressoManager.isLoading.collectAsStateWithLifecycle()
    val statusMessage by espressoManager.statusMessage.collectAsStateWithLifecycle()
    val pendingLookup by espressoManager.pendingLookup.collectAsStateWithLifecycle()
    val conversionItem by espressoManager.conversionItem.collectAsStateWithLifecycle()
    val pendingDraft by espressoManager.pendingDraft.collectAsStateWithLifecycle()
    val activeShift by espressoManager.activeShift.collectAsStateWithLifecycle()
    val activeQrSession by espressoManager.activeQrSession.collectAsStateWithLifecycle()
    val qrNotice by espressoManager.qrNotice.collectAsStateWithLifecycle()
    val approvedPayment by espressoManager.approvedPayment.collectAsStateWithLifecycle()
    val activeStaffSession by espressoManager.activeStaffSession.collectAsStateWithLifecycle()
    val lastScannedProduct by espressoManager.lastScannedProduct.collectAsStateWithLifecycle()
    val discountPreview by espressoManager.discountPreview.collectAsStateWithLifecycle()
    val isDiscountPreviewLoading by espressoManager.isDiscountPreviewLoading.collectAsStateWithLifecycle()
    val managerDiscountError by espressoManager.discountError.collectAsStateWithLifecycle()

    var viewMode by remember { mutableStateOf(KioskViewMode.SCANNER) }
    var showBackofficeAuthDialog by remember { mutableStateOf(false) }
    var showCheckoutDialog by remember { mutableStateOf(false) }
    var showCartSheet by remember { mutableStateOf(false) }
    var quickAddError by remember { mutableStateOf<String?>(null) }
    var discountCodeInput by remember { mutableStateOf("") }
    val appliedDiscountCode = discountPreview?.code
    var discountInputError by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = showCartSheet) {
        showCartSheet = false
    }

    LaunchedEffect(cart.isEmpty()) {
        if (cart.isEmpty()) {
            discountCodeInput = ""
            discountInputError = null
            espressoManager.clearDiscountPreview()
        }
    }

    LaunchedEffect(cart.size, espressoManager.totalAmount) {
        appliedDiscountCode?.let { code ->
            if (cart.isNotEmpty()) {
                espressoManager.applyDiscountCode(code)
            }
        }
    }

    LaunchedEffect(lastScannedProduct?.scannedAtMillis) {
        if (lastScannedProduct != null) {
            kotlinx.coroutines.delay(6_000L)
            espressoManager.clearScannedProductFeedback()
        }
    }

    LaunchedEffect(Unit) {
        espressoManager.loadCatalog()
        espressoManager.loadCashShift()
    }

    LaunchedEffect(pendingLookup) {
        quickAddError = null
    }

    LaunchedEffect(activeStaffSession) {
        while (activeStaffSession != null) {
            kotlinx.coroutines.delay(15_000L)
            espressoManager.isStaffSessionActive()
        }
    }

    if (showCheckoutDialog) {
        var debinEnabled by remember(espressoManager) { mutableStateOf(false) }
        LaunchedEffect(espressoManager) { debinEnabled = espressoManager.debinAvailable() }
        EspressoCheckoutDialog(
            debinEnabled = debinEnabled,
            totalAmount = discountPreview?.total?.toDoubleOrNull() ?: espressoManager.totalAmount,
            onSelectPaymentMethod = { method ->
                showCheckoutDialog = false
                coroutineScope.launch {
                    if (method == "qr" || method == "debin_spot") {
                        espressoManager.startQrPayment(discountCode = appliedDiscountCode, byDebin = method == "debin_spot")
                    } else {
                        espressoManager.checkout(method, discountCode = appliedDiscountCode)
                    }
                }
            },
            onDismiss = { showCheckoutDialog = false }
        )
    }

    if (activeQrSession != null) {
        KioskQrPaymentDialog(
            session = activeQrSession!!,
            onPollStatus = { attemptId ->
                espressoManager.pollPaymentStatus(attemptId)
            },
            notice = qrNotice,
            onStatus = espressoManager::handleQrStatus,
            onCancel = { attemptId ->
                coroutineScope.launch {
                    espressoManager.cancelQrPayment(attemptId)
                }
            }
        )
    }

    if (approvedPayment != null) {
        val payment = approvedPayment!!
        KioskSuccessScreen(
            total = payment.total ?: "0.00",
            purchaseNumber = payment.purchaseNumber,
            paymentMethod = if (payment.method == "debin_spot") "DEBIN Spot" else "Mercado Pago",
            onDismiss = {
                espressoManager.dismissApprovedPayment()
                viewMode = KioskViewMode.SCANNER
            }
        )
    }

    if (showBackofficeAuthDialog) {
        var backofficeAuthError by remember { mutableStateOf<String?>(null) }
        EspressoStaffAuthDialog(
            title = "Acceso al Backoffice",
            description = "Ingresá tus credenciales de empleado o administrador para acceder al panel de control.",
            isLockedOut = espressoManager.isStaffLockedOut,
            remainingLockoutSeconds = espressoManager.remainingLockoutSeconds,
            isLoading = isLoading,
            errorMessage = backofficeAuthError,
            onConfirm = { email, password ->
                coroutineScope.launch {
                    backofficeAuthError = null
                    val success = espressoManager.verifyStaffCredentials(email, password)
                    if (success) {
                        showBackofficeAuthDialog = false
                        onNavigateToBackoffice()
                    } else {
                        backofficeAuthError = espressoManager.statusMessage.value
                    }
                }
            },
            onDismiss = {
                showBackofficeAuthDialog = false
            }
        )
    }

    if (pendingDraft != null) {
        val draft = pendingDraft!!
        var draftError by remember(draft.id) { mutableStateOf<String?>(null) }
        if (activeStaffSession?.role == "owner") {
            AlertDialog(
                onDismissRequest = { if (!isLoading) espressoManager.dismissPendingDraft() },
                title = { Text("Publicar borrador") },
                text = {
                    Text(
                        draftError ?: "Publicá «${draft.name}» y su categoría si también está en borrador para habilitar la venta."
                    )
                },
                confirmButton = {
                    TextButton(
                        enabled = !isLoading,
                        onClick = {
                            draftError = null
                            coroutineScope.launch { draftError = espressoManager.publishPendingDraft() }
                        }
                    ) {
                        Text(if (isLoading) "Publicando…" else "Publicar")
                    }
                },
                dismissButton = {
                    TextButton(
                        enabled = !isLoading,
                        onClick = espressoManager::dismissPendingDraft
                    ) { Text("Más tarde") }
                }
            )
        } else {
            EspressoStaffAuthDialog(
                title = "Autorizar publicación",
                description = "«${draft.name}» está en borrador. Pedile al propietario del comercio que ingrese para publicarlo.",
                isLockedOut = espressoManager.isStaffLockedOut,
                remainingLockoutSeconds = espressoManager.remainingLockoutSeconds,
                isLoading = isLoading,
                errorMessage = draftError,
                onConfirm = { email, password ->
                    coroutineScope.launch {
                        draftError = null
                        val success = espressoManager.verifyStaffCredentials(email, password)
                        draftError = when {
                            !success -> espressoManager.statusMessage.value
                            espressoManager.activeStaffSession.value?.role != "owner" ->
                                "Solo el propietario del comercio puede publicar borradores."
                            else -> null
                        }
                    }
                },
                onDismiss = { if (!isLoading) espressoManager.dismissPendingDraft() }
            )
        }
    } else if (pendingLookup != null) {
        val (barcode, suggestion) = pendingLookup!!

        if (activeStaffSession != null) {
            if (activeStaffSession?.role != "owner") {
                AlertDialog(
                    onDismissRequest = {
                        quickAddError = null
                        espressoManager.dismissPendingLookup()
                    },
                    title = { Text("Autorización requerida", fontWeight = FontWeight.Bold) },
                    text = {
                        Text(
                            "El alta de productos (carga rápida o manual) requiere autorización del Propietario del comercio.",
                            fontSize = 14.sp
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            quickAddError = null
                            espressoManager.dismissPendingLookup()
                        }) {
                            Text("Entendido", fontWeight = FontWeight.Bold)
                        }
                    }
                )
            } else if (conversionItem != null) {
                val item = conversionItem!!
                AlertDialog(
                    onDismissRequest = { if (!isLoading) espressoManager.dismissPendingLookup() },
                    title = { Text("¿Actualizar este ítem como pesable?") },
                    text = { Text(quickAddError ?: "«${item.name}» tiene el código ${item.barcode} y está cargado por unidad.") },
                    confirmButton = {
                        TextButton(enabled = !isLoading, onClick = {
                            coroutineScope.launch { quickAddError = espressoManager.confirmScaleConversion() }
                        }) { Text("Actualizar") }
                    },
                    dismissButton = {
                        TextButton(enabled = !isLoading, onClick = espressoManager::dismissPendingLookup) {
                            Text("Cancelar")
                        }
                    }
                )
            } else {
            EspressoQuickAddDialog(
                scannedBarcode = barcode,
                suggestion = suggestion,
                categories = categories,
                errorMessage = quickAddError,
                isLoading = isLoading,
                onSave = { name, price, categoryId, newCategoryName, code, itemType, isGeneric, icon, trackStock, stock ->
                    coroutineScope.launch {
                        quickAddError = null
                        var finalCatId = categoryId
                        if (!newCategoryName.isNullOrBlank()) {
                            val trimmedName = newCategoryName.trim()
                            val existingCat = espressoManager.categories.value.find { it.name.equals(trimmedName, ignoreCase = true) }
                            if (existingCat != null) {
                                finalCatId = existingCat.id
                            } else {
                                val createdCat = espressoManager.createCategory(trimmedName)
                                if (createdCat != null) {
                                    finalCatId = createdCat.id
                                } else {
                                    quickAddError = espressoManager.statusMessage.value ?: "Error al crear la categoría."
                                    return@launch
                                }
                            }
                        }
                        if (finalCatId.isNullOrBlank()) {
                            quickAddError = "Debe seleccionar o ingresar una categoría válida."
                            return@launch
                        }
                        val success = espressoManager.quickCreateItem(
                            name = name,
                            price = price,
                            categoryId = finalCatId,
                            barcode = code,
                            itemType = itemType,
                            isGeneric = isGeneric,
                            genericIcon = icon,
                            trackStock = trackStock,
                            stockQuantity = stock,
                            addToCart = false,
                            promptToPublish = true
                        )
                        if (success) {
                            quickAddError = null
                            espressoManager.dismissPendingLookup()
                        } else {
                            quickAddError = espressoManager.statusMessage.value ?: "No se pudo crear el producto."
                        }
                    }
                },
                onDismiss = {
                    quickAddError = null
                    espressoManager.dismissPendingLookup()
                }
            )
            }
        } else {
            var staffAuthError by remember { mutableStateOf<String?>(null) }
            EspressoStaffAuthDialog(
                scannedBarcode = barcode,
                isLockedOut = espressoManager.isStaffLockedOut,
                remainingLockoutSeconds = espressoManager.remainingLockoutSeconds,
                isLoading = isLoading,
                errorMessage = staffAuthError,
                onConfirm = { email, password ->
                    coroutineScope.launch {
                        staffAuthError = null
                        val success = espressoManager.verifyStaffCredentials(email, password)
                        if (!success) {
                            staffAuthError = espressoManager.statusMessage.value
                        }
                    }
                },
                onDismiss = {
                    espressoManager.dismissPendingLookup()
                }
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Zinc950)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            // En pantallas angostas (teléfonos) el carrito fijo de 420.dp dejaba
            // al contenido principal sin ancho. Ahí pasamos a un layout apilado:
            // contenido arriba + barra de pedido abajo + carrito a pantalla completa.
            val isCompact = maxWidth < 720.dp

            val mainContent: @Composable (Modifier) -> Unit = { mainModifier ->
                Column(
                    modifier = mainModifier
                        .fillMaxHeight()
                        .padding(if (isCompact) 16.dp else 24.dp)
                ) {
                if (activeStaffSession != null) {
                    Surface(
                        color = Zinc900,
                        border = androidx.compose.foundation.BorderStroke(1.5.dp, KomandaTokens.PrismRingBrush),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.QrCodeScanner,
                                    contentDescription = null,
                                    tint = KomandaTokens.AccentTertiary,
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Modo Carga Rápida Activo",
                                        fontWeight = FontWeight.Medium,
                                        color = KomandaTokens.TextPrimary,
                                        fontSize = 17.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Operador: ${activeStaffSession?.operatorEmail} • Escaneá para registrar productos",
                                        color = Zinc400,
                                        fontSize = 14.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Button(
                                onClick = { espressoManager.endStaffSession() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = KomandaTokens.SurfacePill,
                                    contentColor = KomandaTokens.TextPrimary
                                ),
                                border = androidx.compose.foundation.BorderStroke(1.dp, KomandaTokens.Border),
                                shape = CircleShape
                            ) {
                                Text("Salir de Modo Carga", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                            }
                        }
                    }
                }

                // Top Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp)
                    ) {
                        Text(
                            text = "Komanda Kiosk",
                            color = Zinc400,
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp),
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Bienvenidos a ${espressoManager.tenantName.ifBlank { "Komanda Espresso" }}",
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontSize = if (isCompact) 22.sp else 30.sp
                            ),
                            fontWeight = FontWeight.Medium,
                            color = KomandaTokens.TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = {
                            showBackofficeAuthDialog = true
                        },
                        modifier = Modifier
                            .size(50.dp)
                            .background(KomandaTokens.SurfacePill, CircleShape)
                            .border(1.dp, KomandaTokens.Border, CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Administración",
                            tint = KomandaTokens.TextPrimary.copy(alpha = 0.8f),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Status Message Bar
                if (statusMessage != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = KomandaTokens.AccentTertiary.copy(alpha = 0.15f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, KomandaTokens.AccentTertiary.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = statusMessage!!,
                                color = KomandaTokens.AccentTertiary,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            IconButton(
                                onClick = { espressoManager.clearStatusMessage() },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = KomandaTokens.AccentTertiary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // View Modes
                when (viewMode) {
                    KioskViewMode.HUB -> {
                        Text(
                            text = "Escaneá un producto o elegí una opción para comenzar.",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White.copy(alpha = 0.6f)
                        )

                        Spacer(modifier = Modifier.height(32.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            // Card 1: Escanear
                            Card(
                                onClick = { viewMode = KioskViewMode.SCANNER },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(220.dp),
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = Zinc900),
                                border = androidx.compose.foundation.BorderStroke(1.5.dp, Zinc800)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(24.dp),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.QrCodeScanner,
                                        contentDescription = null,
                                        modifier = Modifier.size(48.dp),
                                        tint = Color.White
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = "Escanear producto",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Apuntá el escáner al código de barras",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White.copy(alpha = 0.5f),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }

                            // Card 2: Elegir de la lista
                            Card(
                                onClick = { viewMode = KioskViewMode.LIST },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(220.dp),
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = Zinc900),
                                border = androidx.compose.foundation.BorderStroke(1.5.dp, Zinc800)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(24.dp),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Storefront,
                                        contentDescription = null,
                                        modifier = Modifier.size(48.dp),
                                        tint = Color.White
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = "Elegir de la lista",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Ver todos los productos disponibles",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White.copy(alpha = 0.5f),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }

                    KioskViewMode.SCANNER -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Escáner activo",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontSize = if (isCompact) 20.sp else 24.sp
                                ),
                                fontWeight = FontWeight.Medium,
                                color = KomandaTokens.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { viewMode = KioskViewMode.LIST },
                                shape = CircleShape,
                                border = androidx.compose.foundation.BorderStroke(1.dp, KomandaTokens.Border),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = KomandaTokens.SurfacePill,
                                    contentColor = KomandaTokens.TextPrimary
                                )
                            ) {
                                Text("Volver al catálogo", color = KomandaTokens.TextPrimary, fontWeight = FontWeight.Medium, fontSize = 16.sp)
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clip(RoundedCornerShape(28.dp))
                                .background(KomandaTokens.LiquidGlassBrush)
                                .border(1.5.dp, KomandaTokens.PrismRingBrush, RoundedCornerShape(28.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                val scanned = lastScannedProduct
                                if (scanned != null) {
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = Color(0xFF10B981).copy(alpha = 0.12f),
                                        border = androidx.compose.foundation.BorderStroke(
                                            2.dp,
                                            Color(0xFF10B981).copy(alpha = 0.6f)
                                        ),
                                        modifier = Modifier
                                            .widthIn(max = 560.dp)
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(28.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = "Producto escaneado",
                                                modifier = Modifier.size(72.dp),
                                                tint = Color(0xFF10B981)
                                            )
                                            Spacer(modifier = Modifier.height(14.dp))
                                            Text(
                                                text = "Producto escaneado",
                                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 18.sp),
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF10B981)
                                            )
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text(
                                                text = scanned.productName,
                                                style = MaterialTheme.typography.headlineLarge.copy(fontSize = 34.sp),
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White,
                                                textAlign = TextAlign.Center,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.height(10.dp))
                                            val feedbackDetail = buildString {
                                                append("$${scanned.price}")
                                                if (scanned.isWeighted) {
                                                    append("  •  Balanza")
                                                }
                                                if (!scanned.categoryName.isNullOrBlank()) {
                                                    append("  •  ${scanned.categoryName}")
                                                }
                                                append("  •  En el pedido: ${scanned.quantityInCart}")
                                            }
                                            Text(
                                                text = feedbackDetail,
                                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 20.sp),
                                                fontWeight = FontWeight.SemiBold,
                                                color = KomandaTokens.AccentTertiary
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(24.dp))
                                    Text(
                                        text = "Seguí escaneando el siguiente producto",
                                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 20.sp),
                                        color = Color.White.copy(alpha = 0.6f)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.QrCodeScanner,
                                        contentDescription = null,
                                        modifier = Modifier.size(110.dp),
                                        tint = Color.White
                                    )
                                    Spacer(modifier = Modifier.height(20.dp))
                                    Text(
                                        text = "Listo para escanear",
                                        style = MaterialTheme.typography.headlineLarge.copy(fontSize = 34.sp),
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = "Apuntá el escáner de mano al código de barras del producto",
                                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 20.sp),
                                        color = Color.White.copy(alpha = 0.7f),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }

                    KioskViewMode.LIST -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Catálogo de Productos",
                                style = MaterialTheme.typography.headlineLarge.copy(
                                    fontWeight = FontWeight.Medium,
                                    fontSize = if (isCompact) 22.sp else 32.sp
                                ),
                                color = KomandaTokens.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { viewMode = KioskViewMode.SCANNER },
                                shape = CircleShape,
                                border = androidx.compose.foundation.BorderStroke(1.dp, KomandaTokens.Border),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = KomandaTokens.SurfacePill,
                                    contentColor = KomandaTokens.TextPrimary
                                )
                            ) {
                                Text(
                                    text = if (isCompact) "Escáner" else "Volver al escáner",
                                    color = KomandaTokens.TextPrimary,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 16.sp
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        // Category chips (only published categories)
                        val activeCategories = categories.filter { it.status == "active" }
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            item {
                                FilterChip(
                                    selected = selectedCategory == null,
                                    onClick = { espressoManager.selectCategory(null) },
                                    label = { Text("Todos", fontSize = 18.sp, fontWeight = FontWeight.Medium) },
                                    shape = CircleShape,
                                    modifier = Modifier.height(56.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = KomandaTokens.SurfacePill,
                                        labelColor = Zinc400,
                                        selectedContainerColor = KomandaTokens.AccentTertiary,
                                        selectedLabelColor = KomandaTokens.AccentPrimary
                                    )
                                )
                            }
                            items(activeCategories) { cat ->
                                FilterChip(
                                    selected = selectedCategory == cat.id,
                                    onClick = { espressoManager.selectCategory(cat.id) },
                                    label = { Text(cat.name, fontSize = 18.sp, fontWeight = FontWeight.Medium) },
                                    shape = CircleShape,
                                    modifier = Modifier.height(56.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = KomandaTokens.SurfacePill,
                                        labelColor = Zinc400,
                                        selectedContainerColor = KomandaTokens.AccentTertiary,
                                        selectedLabelColor = KomandaTokens.AccentPrimary
                                    )
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        val filteredItems = items.filter { item ->
                            val isPublished = item.status == "active"
                            val isStandardUnit = item.itemType == "unit"
                            val matchCat = selectedCategory == null || item.categoryId == selectedCategory
                            val matchQuery = searchQuery.isBlank() || item.name.contains(searchQuery, ignoreCase = true)
                            isPublished && isStandardUnit && matchCat && matchQuery
                        }

                        if (filteredItems.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("No hay productos en esta categoría.", color = Color.White.copy(alpha = 0.5f), fontSize = 20.sp)
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 220.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                items(filteredItems) { item ->
                                    Card(
                                        onClick = { espressoManager.addToCart(item) },
                                        shape = RoundedCornerShape(22.dp),
                                        colors = CardDefaults.cardColors(containerColor = Zinc900),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, KomandaTokens.Border)
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(20.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            if (item.isGeneric && !item.genericIcon.isNullOrBlank()) {
                                                Text(
                                                    text = item.genericIcon,
                                                    fontSize = 16.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = KomandaTokens.AccentTertiary
                                                )
                                                Spacer(modifier = Modifier.height(6.dp))
                                            }
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text(
                                                text = item.name,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White,
                                                fontSize = 20.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Center
                                            )
                                            Spacer(modifier = Modifier.height(8.dp))
                                            AmountText(
                                                text = "$${item.price}",
                                                color = KomandaTokens.AccentTertiary,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 26.sp
                                            )
                                            if (item.barcode != null) {
                                                Spacer(modifier = Modifier.height(6.dp))
                                                Text(
                                                    text = "EAN: ${item.barcode}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontSize = 14.sp,
                                                    color = Color.White.copy(alpha = 0.4f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                }
            }

            val cartContent: @Composable (Modifier) -> Unit = { panelModifier ->
                Surface(
                    modifier = panelModifier,
                    color = Zinc900,
                    border = androidx.compose.foundation.BorderStroke(1.dp, KomandaTokens.Border)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(if (isCompact) 16.dp else 24.dp)
                    ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.ShoppingCart, contentDescription = "Carrito", tint = KomandaTokens.AccentTertiary, modifier = Modifier.size(30.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "Tu pedido",
                                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 28.sp),
                                fontWeight = FontWeight.Medium,
                                color = KomandaTokens.TextPrimary
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (cart.isNotEmpty()) {
                                TextButton(onClick = { espressoManager.clearCart() }) {
                                    Text("Vaciar", color = Color(0xFFF87171), fontSize = 16.sp)
                                }
                            }
                            if (isCompact) {
                                IconButton(onClick = { showCartSheet = false }) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Cerrar pedido",
                                        tint = KomandaTokens.TextPrimary
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    if (cart.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Default.ShoppingCart,
                                    contentDescription = null,
                                    modifier = Modifier.size(72.dp),
                                    tint = Color.White.copy(alpha = 0.25f)
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Text(
                                    text = "El carrito está vacío",
                                    color = Color.White.copy(alpha = 0.45f),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontSize = 22.sp
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Escaneá un producto o seleccionalo de la lista",
                                    color = Color.White.copy(alpha = 0.35f),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontSize = 16.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(cart, key = { it.lineId }) { line ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(KomandaTokens.SurfaceDeep, RoundedCornerShape(16.dp))
                                        .border(1.dp, KomandaTokens.BorderSubtle, RoundedCornerShape(16.dp))
                                        .padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = line.item.name,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White,
                                                fontSize = 19.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (line.isWeighted) {
                                                Surface(
                                                    color = KomandaTokens.AccentTertiary.copy(alpha = 0.2f),
                                                    shape = RoundedCornerShape(6.dp)
                                                ) {
                                                    Text(
                                                        text = "Balanza",
                                                        color = KomandaTokens.AccentTertiary,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 12.sp,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        AmountText(
                                            text = "$${String.format(java.util.Locale.US, "%.2f", line.lineTotal)}",
                                            color = KomandaTokens.AccentTertiary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 18.sp
                                        )
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        IconButton(
                                            onClick = { espressoManager.updateQuantity(line.lineId, -1) },
                                            modifier = Modifier
                                                .size(44.dp)
                                                .background(Zinc800, CircleShape)
                                        ) {
                                            Icon(Icons.Default.Remove, contentDescription = "Menos", tint = Color.White, modifier = Modifier.size(22.dp))
                                        }

                                        Text(
                                            text = "${line.quantity}",
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            fontSize = 20.sp,
                                            modifier = Modifier.padding(horizontal = 4.dp)
                                        )

                                        if (!line.isWeighted) {
                                            IconButton(
                                                onClick = { espressoManager.updateQuantity(line.lineId, 1) },
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .background(Zinc800, CircleShape)
                                            ) {
                                                Icon(Icons.Default.Add, contentDescription = "Más", tint = Color.White, modifier = Modifier.size(22.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Discount code
                    Surface(
                        color = KomandaTokens.SurfaceDeep,
                        shape = RoundedCornerShape(20.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, KomandaTokens.BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "Código de descuento",
                                color = Zinc400,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = discountCodeInput,
                                    onValueChange = {
                                        discountCodeInput = it.uppercase(java.util.Locale.US)
                                        discountInputError = null
                                        espressoManager.clearDiscountError()
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = Zinc900,
                                        unfocusedContainerColor = Zinc900,
                                        focusedBorderColor = KomandaTokens.AccentTertiary.copy(alpha = 0.45f),
                                        unfocusedBorderColor = Zinc700,
                                        focusedTextColor = KomandaTokens.TextPrimary,
                                        unfocusedTextColor = KomandaTokens.TextPrimary,
                                        cursorColor = KomandaTokens.AccentTertiary
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = {
                                        val clean = discountCodeInput.trim().uppercase(java.util.Locale.US)
                                        if (clean.isBlank()) {
                                            discountInputError = "Ingresá un código."
                                        } else {
                                            coroutineScope.launch {
                                                discountInputError = null
                                                val applied = espressoManager.applyDiscountCode(clean)
                                                if (applied) {
                                                    discountCodeInput = ""
                                                } else {
                                                    discountInputError = espressoManager.discountError.value
                                                        ?: "No se pudo aplicar el código."
                                                }
                                            }
                                        }
                                    },
                                    enabled = !isDiscountPreviewLoading && cart.isNotEmpty(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = KomandaTokens.AccentTertiary,
                                        contentColor = KomandaTokens.AccentPrimary
                                    ),
                                    shape = CircleShape
                                ) {
                                    if (isDiscountPreviewLoading) {
                                        CircularProgressIndicator(
                                            color = KomandaTokens.AccentPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    } else {
                                        Text("Aplicar", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                                    }
                                }
                            }

                            appliedDiscountCode?.let { code ->
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = "Código aplicado: $code",
                                            color = Color(0xFF10B981),
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        discountPreview?.let { preview ->
                                            Text(
                                                text = "Descuento: -$${preview.discountTotal}",
                                                color = Color(0xFF10B981),
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                            if (preview.applicableTender == "cash") {
                                                Text(
                                                    text = "Exclusivo pagos en efectivo",
                                                    color = Color(0xFFFCD34D),
                                                    fontSize = 12.sp
                                                )
                                            }
                                        }
                                    }
                                    TextButton(onClick = {
                                        espressoManager.clearDiscountPreview()
                                        discountInputError = null
                                    }) {
                                        Text("Quitar", color = Color.Red.copy(alpha = 0.8f), fontSize = 13.sp)
                                    }
                                }
                            }

                            (discountInputError ?: managerDiscountError)?.let { error ->
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(text = error, color = Color(0xFFF87171), fontSize = 13.sp)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Checkout Summary Bar
                    Surface(
                        color = KomandaTokens.SurfaceDeep,
                        shape = RoundedCornerShape(24.dp),
                        border = androidx.compose.foundation.BorderStroke(1.25.dp, KomandaTokens.PrismRingBrush),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(20.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Total a pagar", color = Zinc400, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                                AmountText(
                                    text = "$${String.format(
                                        java.util.Locale.US,
                                        "%.2f",
                                        discountPreview?.total?.toDoubleOrNull() ?: espressoManager.totalAmount
                                    )}",
                                    fontSize = 38.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = KomandaTokens.AccentTertiary
                                )
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            Button(
                                onClick = {
                                    showCartSheet = false
                                    showCheckoutDialog = true
                                },
                                enabled = cart.isNotEmpty(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(72.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = KomandaTokens.AccentTertiary,
                                    contentColor = KomandaTokens.AccentPrimary,
                                    disabledContainerColor = Zinc800,
                                    disabledContentColor = Color.White.copy(alpha = 0.3f)
                                ),
                                shape = CircleShape
                            ) {
                                Text(
                                    text = "Pagar",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 26.sp
                                )
                            }
                        }
                    }
                }
                }
            }

            if (isCompact) {
                Column(modifier = Modifier.fillMaxSize()) {
                    mainContent(Modifier.weight(1f))
                    if (!showCartSheet) {
                        CompactCartBar(
                            itemCount = cart.sumOf { it.quantity },
                            total = discountPreview?.total?.toDoubleOrNull()
                                ?: espressoManager.totalAmount,
                            onOpenCart = { showCartSheet = true }
                        )
                    }
                }

                if (showCartSheet) {
                    cartContent(Modifier.fillMaxSize())
                }
            } else {
                Row(modifier = Modifier.fillMaxSize()) {
                    mainContent(Modifier.weight(1f))
                    cartContent(
                        Modifier
                            .width(420.dp)
                            .fillMaxHeight()
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactCartBar(
    itemCount: Int,
    total: Double,
    onOpenCart: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Zinc900,
        border = androidx.compose.foundation.BorderStroke(1.dp, KomandaTokens.Border)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when (itemCount) {
                        0 -> "Pedido vacío"
                        1 -> "1 producto"
                        else -> "$itemCount productos"
                    },
                    color = Zinc400,
                    fontSize = 13.sp
                )
                AmountText(
                    text = "$${String.format(java.util.Locale.US, "%.2f", total)}",
                    color = KomandaTokens.AccentTertiary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Button(
                onClick = onOpenCart,
                modifier = Modifier.height(52.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = KomandaTokens.AccentTertiary,
                    contentColor = KomandaTokens.AccentPrimary
                ),
                shape = CircleShape
            ) {
                Icon(
                    imageVector = Icons.Default.ShoppingCart,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Ver pedido", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            }
        }
    }
}
