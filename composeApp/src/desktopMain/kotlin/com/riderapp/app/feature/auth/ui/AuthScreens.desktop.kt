package com.riderapp.app.feature.auth.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.riderapp.app.feature.auth.ui.AuthViewModel
import org.koin.compose.viewmodel.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
actual fun SignInScreen(
    onNavigateToRegister: () -> Unit,
    onNavigateToResetPassword: () -> Unit,
    onSignedIn: () -> Unit,
    modifier: Modifier,
    viewModel: AuthViewModel,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Card(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = "Sign In",
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    text = "Firebase Auth is not available on desktop in this build.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(
                    onClick = onNavigateToRegister,
                ) {
                    Text("Go to Register (Placeholder)")
                }
                Button(
                    onClick = onNavigateToResetPassword,
                ) {
                    Text("Go to Reset Password (Placeholder)")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
actual fun RegisterScreen(
    onNavigateToSignIn: () -> Unit,
    onSignedIn: () -> Unit,
    modifier: Modifier,
    viewModel: AuthViewModel,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Card(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = "Register",
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    text = "Firebase Auth is not available on desktop in this build.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(
                    onClick = onNavigateToSignIn,
                ) {
                    Text("Go to Sign In (Placeholder)")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
actual fun ResetPasswordScreen(
    onNavigateToSignIn: () -> Unit,
    onResetSent: () -> Unit,
    modifier: Modifier,
    viewModel: AuthViewModel,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Card(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = "Reset Password",
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    text = "Firebase Auth is not available on desktop in this build.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(
                    onClick = onNavigateToSignIn,
                ) {
                    Text("Go to Sign In (Placeholder)")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
actual fun EmailVerificationScreen(
    onVerified: () -> Unit,
    onResendVerification: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier,
    viewModel: AuthViewModel,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Card(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = "Email Verification",
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    text = "Firebase Auth is not available on desktop in this build.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(
                    onClick = onSignOut,
                ) {
                    Text("Go to Sign In (Placeholder)")
                }
            }
        }
    }
}
