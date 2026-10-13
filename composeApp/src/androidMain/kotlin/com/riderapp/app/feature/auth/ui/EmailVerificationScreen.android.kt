package com.riderapp.app.feature.auth.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.riderapp.app.core.designsystem.tokens.Size
import com.riderapp.app.core.designsystem.tokens.Spacing
import com.riderapp.app.feature.auth.domain.AuthState
import org.koin.compose.viewmodel.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
actual fun EmailVerificationScreen(
    onVerified: () -> Unit,
    onResendVerification: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier,
    viewModel: AuthViewModel,
) {
    val authState by viewModel.authState.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()

    // When signed in and verified, navigate away
    LaunchedEffect(authState) {
        val currentAuthState = authState
        if (currentAuthState is AuthState.SignedIn) {
            val user = currentAuthState.user
            if (user.emailVerified) {
                onVerified()
            }
        }
    }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(Spacing.S16),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.S16),
    ) {
        Card(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = Size.ContentMaxWidth)
                    .padding(Spacing.S16),
            elevation =
                androidx.compose.material3.CardDefaults
                    .cardElevation(defaultElevation = 4.dp),
        ) {
            Column(
                modifier = Modifier.padding(Spacing.S24),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.S16),
            ) {
                Text(
                    text = "📧",
                    fontSize = 64.sp,
                )

                Text(
                    text = "Verify Your Email",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text =
                        "We've sent a verification email to your address. " +
                            "Please check your inbox and click the link to verify your account.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Button(
                    onClick = { viewModel.reloadCurrentUser() },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(AuthTestTags.RELOAD_USER_BUTTON),
                    enabled = !isLoading,
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Text(text = "I've Verified My Email", style = MaterialTheme.typography.labelLarge)
                    }
                }

                TextButton(
                    onClick = onResendVerification,
                    modifier = Modifier.testTag(AuthTestTags.VERIFICATION_SEND_BUTTON),
                    enabled = !isLoading,
                ) {
                    Text(text = "Resend Verification Email", style = MaterialTheme.typography.labelMedium)
                }

                TextButton(
                    onClick = onSignOut,
                    modifier = Modifier.testTag(AuthTestTags.BACK_TO_SIGN_IN_LINK),
                    enabled = !isLoading,
                ) {
                    Text(text = "Sign Out", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
