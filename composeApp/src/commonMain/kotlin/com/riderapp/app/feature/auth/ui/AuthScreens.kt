package com.riderapp.app.feature.auth.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.riderapp.app.core.navigation.Destination
import com.riderapp.app.feature.auth.ui.AuthViewModel
import org.koin.compose.viewmodel.koinViewModel

/**
 * Expect declaration for the SignIn screen.
 * Platform-specific implementations provide the actual UI.
 */
@Composable
expect fun SignInScreen(
    onNavigateToRegister: () -> Unit,
    onNavigateToResetPassword: () -> Unit,
    onSignedIn: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AuthViewModel = koinViewModel(),
)

/**
 * Expect declaration for the Register screen.
 * Platform-specific implementations provide the actual UI.
 */
@Composable
expect fun RegisterScreen(
    onNavigateToSignIn: () -> Unit,
    onSignedIn: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AuthViewModel = koinViewModel(),
)

/**
 * Expect declaration for the ResetPassword screen.
 * Platform-specific implementations provide the actual UI.
 */
@Composable
expect fun ResetPasswordScreen(
    onNavigateToSignIn: () -> Unit,
    onResetSent: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AuthViewModel = koinViewModel(),
)

/**
 * Expect declaration for the EmailVerification screen.
 * Platform-specific implementations provide the actual UI.
 */
@Composable
expect fun EmailVerificationScreen(
    onVerified: () -> Unit,
    onResendVerification: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AuthViewModel = koinViewModel(),
)
