package com.riderapp.app.feature.auth.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.riderapp.app.core.designsystem.tokens.Size
import com.riderapp.app.core.designsystem.tokens.Spacing
import com.riderapp.app.feature.auth.domain.AuthState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
actual fun RegisterScreen(
    onNavigateToSignIn: () -> Unit,
    onSignedIn: () -> Unit,
    modifier: Modifier,
    viewModel: AuthViewModel,
) {
    val authState by viewModel.authState.collectAsState()
    val formError by viewModel.formError.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var isPasswordVisible by remember { mutableStateOf(false) }
    var isConfirmPasswordVisible by remember { mutableStateOf(false) }

    val canSubmit = email.isNotBlank() && password.isNotBlank() && confirmPassword.isNotBlank() && !isLoading

    val focusManager = LocalFocusManager.current
    val emailFocusRequester = remember { FocusRequester() }
    val passwordFocusRequester = remember { FocusRequester() }
    val confirmPasswordFocusRequester = remember { FocusRequester() }

    // When signed in, navigate away
    LaunchedEffect(authState) {
        if (authState is AuthState.SignedIn) {
            onSignedIn()
        }
    }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(Spacing.S16)
                .verticalScroll(rememberScrollState()),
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
                    text = "Create Account",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Join Rider App to start riding with friends",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                formError?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .testTag(AuthTestTags.ERROR_MESSAGE),
                    )
                }

                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(AuthTestTags.DISPLAY_NAME_FIELD),
                    label = { Text("Display Name (optional)") },
                    singleLine = true,
                    enabled = !isLoading,
                    keyboardOptions =
                        KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Next,
                        ),
                    keyboardActions =
                        KeyboardActions(
                            onNext = { emailFocusRequester.requestFocus() },
                        ),
                )

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .focusRequester(emailFocusRequester)
                            .testTag(AuthTestTags.EMAIL_FIELD),
                    label = { Text("Email") },
                    singleLine = true,
                    enabled = !isLoading,
                    keyboardOptions =
                        KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next,
                        ),
                    keyboardActions =
                        KeyboardActions(
                            onNext = { passwordFocusRequester.requestFocus() },
                        ),
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .focusRequester(passwordFocusRequester)
                            .testTag(AuthTestTags.PASSWORD_FIELD),
                    label = { Text("Password (min. 6 characters)") },
                    singleLine = true,
                    enabled = !isLoading,
                    trailingIcon = {
                        PasswordVisibilityToggle(
                            isVisible = isPasswordVisible,
                            enabled = !isLoading,
                            onToggle = { isPasswordVisible = !isPasswordVisible },
                        )
                    },
                    visualTransformation =
                        if (isPasswordVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                    keyboardOptions =
                        KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Next,
                        ),
                    keyboardActions =
                        KeyboardActions(
                            onNext = { confirmPasswordFocusRequester.requestFocus() },
                        ),
                )

                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .focusRequester(confirmPasswordFocusRequester)
                            .testTag(AuthTestTags.CONFIRM_PASSWORD_FIELD),
                    label = { Text("Confirm Password") },
                    singleLine = true,
                    enabled = !isLoading,
                    trailingIcon = {
                        PasswordVisibilityToggle(
                            isVisible = isConfirmPasswordVisible,
                            enabled = !isLoading,
                            onToggle = { isConfirmPasswordVisible = !isConfirmPasswordVisible },
                        )
                    },
                    visualTransformation =
                        if (isConfirmPasswordVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                    keyboardOptions =
                        KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Go,
                        ),
                    keyboardActions =
                        KeyboardActions(
                            onGo = {
                                focusManager.clearFocus()
                                if (canSubmit) {
                                    viewModel.register(email, password, confirmPassword, displayName.takeIf { it.isNotBlank() })
                                }
                            },
                        ),
                )

                Button(
                    onClick = { viewModel.register(email, password, confirmPassword, displayName.takeIf { it.isNotBlank() }) },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(AuthTestTags.REGISTER_BUTTON),
                    enabled = canSubmit,
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Text(text = "Create Account", style = MaterialTheme.typography.labelLarge)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.S8),
                ) {
                    Text(
                        text = "Already have an account?",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(
                        onClick = onNavigateToSignIn,
                        modifier = Modifier.testTag(AuthTestTags.REGISTER_LINK),
                        enabled = !isLoading,
                    ) {
                        Text(text = "Sign In", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}
