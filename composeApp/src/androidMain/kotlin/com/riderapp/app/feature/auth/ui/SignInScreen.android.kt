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
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.riderapp.app.core.designsystem.tokens.Size
import com.riderapp.app.core.designsystem.tokens.Spacing
import com.riderapp.app.feature.auth.domain.AuthState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
actual fun SignInScreen(
    onNavigateToRegister: () -> Unit,
    onNavigateToResetPassword: () -> Unit,
    onSignedIn: () -> Unit,
    modifier: Modifier,
    viewModel: AuthViewModel,
) {
    val authState by viewModel.authState.collectAsState()
    val formError by viewModel.formError.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isPasswordVisible by remember { mutableStateOf(false) }

    val canSubmit = email.isNotBlank() && password.isNotBlank() && !isLoading

    val focusManager = LocalFocusManager.current
    val passwordFocusRequester = remember { FocusRequester() }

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
                    text = "Welcome Back",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Sign in to continue to Rider App",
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
                    value = email,
                    onValueChange = { email = it },
                    modifier =
                        Modifier
                            .fillMaxWidth()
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
                    label = { Text("Password") },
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
                            imeAction = ImeAction.Go,
                        ),
                    keyboardActions =
                        KeyboardActions(
                            onGo = {
                                focusManager.clearFocus()
                                if (canSubmit) {
                                    viewModel.signIn(email, password)
                                }
                            },
                        ),
                )

                Button(
                    onClick = { viewModel.signIn(email, password) },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(AuthTestTags.SIGN_IN_BUTTON),
                    enabled = canSubmit,
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Text(text = "Sign In", style = MaterialTheme.typography.labelLarge)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.S8),
                ) {
                    Text(
                        text = "Don't have an account?",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(
                        onClick = onNavigateToRegister,
                        modifier = Modifier.testTag(AuthTestTags.REGISTER_LINK),
                        enabled = !isLoading,
                    ) {
                        Text(text = "Sign Up", style = MaterialTheme.typography.labelLarge)
                    }
                }

                TextButton(
                    onClick = onNavigateToResetPassword,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(AuthTestTags.FORGOT_PASSWORD_LINK),
                    enabled = !isLoading,
                ) {
                    Text(text = "Forgot password?", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

/**
 * Password visibility toggle for Android auth fields. The glyph is a text
 * fallback (no icon dependency, per brick 4 UI convention); accessibility is
 * carried by an explicit [contentDescription] so TalkBack announces the action
 * rather than the glyph.
 */
@Composable
internal fun PasswordVisibilityToggle(
    isVisible: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    IconButton(
        onClick = onToggle,
        enabled = enabled,
        modifier =
            Modifier
                .testTag(AuthTestTags.PASSWORD_VISIBILITY_TOGGLE)
                .semantics {
                    contentDescription = if (isVisible) "Hide password" else "Show password"
                },
    ) {
        Text(
            text = if (isVisible) "🙈" else "👁",
            fontSize = 18.sp,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

object AuthTestTags {
    const val EMAIL_FIELD = "auth_email_field"
    const val PASSWORD_FIELD = "auth_password_field"
    const val PASSWORD_VISIBILITY_TOGGLE = "auth_password_visibility_toggle"
    const val SIGN_IN_BUTTON = "auth_sign_in_button"
    const val REGISTER_LINK = "auth_register_link"
    const val FORGOT_PASSWORD_LINK = "auth_forgot_password_link"
    const val ERROR_MESSAGE = "auth_error_message"
    const val DISPLAY_NAME_FIELD = "auth_display_name_field"
    const val CONFIRM_PASSWORD_FIELD = "auth_confirm_password_field"
    const val REGISTER_BUTTON = "auth_register_button"
    const val RESET_EMAIL_FIELD = "auth_reset_email_field"
    const val SEND_RESET_BUTTON = "auth_send_reset_button"
    const val BACK_TO_SIGN_IN_LINK = "auth_back_to_sign_in_link"
    const val VERIFICATION_SEND_BUTTON = "auth_verification_send_button"
    const val RELOAD_USER_BUTTON = "auth_reload_user_button"
}
