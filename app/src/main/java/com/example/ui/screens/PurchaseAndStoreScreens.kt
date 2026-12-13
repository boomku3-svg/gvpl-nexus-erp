package com.example.ui.screens

import androidx.compose.runtime.Composable
import com.example.viewmodel.ErpViewModel

@Composable
fun PurchaseScreen(viewModel: ErpViewModel) {
    PurchaseModuleScreen(viewModel = viewModel)
}

@Composable
fun StoreScreen(
    viewModel: ErpViewModel,
    onOpenQrScanner: () -> Unit
) {
    StoreModuleScreen(
        viewModel = viewModel,
        onOpenQrScanner = onOpenQrScanner
    )
}
