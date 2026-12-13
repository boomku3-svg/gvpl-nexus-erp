package com.example.ui.screens

import androidx.compose.runtime.Composable
import com.example.viewmodel.ErpViewModel

@Composable
fun ConfigurationScreen(viewModel: ErpViewModel) {
    ConfigurationModuleScreen(viewModel = viewModel)
}

@Composable
fun UserMasterScreen(viewModel: ErpViewModel) {
    UserMasterModuleScreen(viewModel = viewModel)
}
