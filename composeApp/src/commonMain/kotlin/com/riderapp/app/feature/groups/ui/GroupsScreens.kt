package com.riderapp.app.feature.groups.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import com.riderapp.app.core.designsystem.components.EmptyState
import com.riderapp.app.core.designsystem.components.ErrorState
import com.riderapp.app.core.designsystem.components.LoadingState
import com.riderapp.app.core.designsystem.components.OfflineNotice
import com.riderapp.app.core.designsystem.tokens.Size
import com.riderapp.app.core.designsystem.tokens.Spacing
import com.riderapp.app.feature.auth.domain.AuthState
import com.riderapp.app.feature.groups.domain.GROUP_NAME_MAX_LENGTH
import com.riderapp.app.feature.groups.domain.GroupInvitation
import com.riderapp.app.feature.groups.domain.InvitationDisplayStatus
import com.riderapp.app.feature.groups.domain.MembershipRole
import kotlinx.coroutines.delay
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import org.koin.compose.viewmodel.koinViewModel

/** Test tags for the shared groups surfaces (blueprint 07 §B/C/D). */
object GroupTestTags {
    const val TITLE = "groups_title"
    const val LIST = "groups_list"
    const val REFRESH = "groups_refresh"
    const val CREATE_OR_JOIN = "groups_create_or_join"
    const val SIGN_IN_CTA = "groups_sign_in_cta"
    const val MESSAGE = "groups_message"
    const val BUSY = "groups_busy"
    const val GROUP_ITEM_PREFIX = "group_item_"

    const val GROUP_NAME_FIELD = "create_group_name_field"
    const val CREATE_GROUP_BUTTON = "create_group_button"
    const val CODE_FIELD = "join_code_field"
    const val PREVIEW_BUTTON = "join_preview_button"
    const val PREVIEW_CARD = "join_preview_card"
    const val PREVIEW_STATUS = "join_preview_status"
    const val JOIN_BUTTON = "join_group_button"
    const val DISMISS_PREVIEW_BUTTON = "join_dismiss_button"

    const val DETAILS_NAME = "group_details_name"
    const val DETAILS_MEMBERS = "group_details_members"
    const val MEMBER_ITEM_PREFIX = "group_member_item_"
    const val SHOW_INVITE_BUTTON = "group_show_invite_button"
    const val INVITE_CODE = "group_invite_code"
    const val REVOKE_INVITE_BUTTON = "group_revoke_invite_button"
    const val LEAVE_BUTTON = "group_leave_button"
    const val LEAVE_CONFIRM_BUTTON = "group_leave_confirm_button"
    const val LEAVE_CANCEL_BUTTON = "group_leave_cancel_button"
    const val OWNER_CANNOT_LEAVE = "group_owner_cannot_leave"
    const val OPEN_RIDE_BUTTON = "group_open_ride_button"
}

/**
 * Shared groups entry screen: signed-in users see their memberships; signed-out
 * users get an honest sign-in gate (never an empty "you have no groups" lie).
 *
 * The platform difference (Firestore only on Android in this build) surfaces as
 * [com.riderapp.app.feature.groups.domain.GroupError.PlatformUnavailable],
 * rendered as the standard error state — one shared screen, no expect/actual.
 */
@Composable
fun GroupsScreen(
    onCreateOrJoin: () -> Unit,
    onOpenGroup: (String) -> Unit,
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: GroupsViewModel = koinViewModel(),
) {
    val authState by viewModel.authState.collectAsState()
    val uiState by viewModel.uiState.collectAsState()

    LaunchedEffect(authState) {
        if (authState is AuthState.SignedIn) {
            viewModel.load()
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
        Text(
            text = "Groups",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag(GroupTestTags.TITLE),
        )

        if (authState is AuthState.SignedIn && uiState is GroupsUiState.Loaded) {
            val loaded = uiState as GroupsUiState.Loaded
            if (loaded.fromCache) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OfflineNotice(message = "You're offline — showing saved groups.")
                    TextButton(onClick = { viewModel.refresh() }) {
                        Text("Refresh", modifier = Modifier.testTag(GroupTestTags.REFRESH))
                    }
                }
            }
        }

        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f),
        ) {
            GroupListRegion(
                authState = authState,
                uiState = uiState,
                onOpenGroup = onOpenGroup,
                onSignIn = onSignIn,
                onRetry = { viewModel.refresh() },
            )
        }

        if (authState is AuthState.SignedIn) {
            Button(
                onClick = onCreateOrJoin,
                modifier =
                    Modifier
                        .widthIn(max = Size.ContentMaxWidth)
                        .fillMaxWidth()
                        .testTag(GroupTestTags.CREATE_OR_JOIN),
            ) {
                Text("Create or join a group", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun GroupListRegion(
    authState: AuthState,
    uiState: GroupsUiState,
    onOpenGroup: (String) -> Unit,
    onSignIn: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (authState) {
        AuthState.SignedOut -> {
            SignedOutGate(
                description = null,
                onSignIn = onSignIn,
                modifier = modifier,
            )
        }

        is AuthState.Error -> {
            SignedOutGate(
                description = authState.message,
                onSignIn = onSignIn,
                modifier = modifier,
            )
        }

        AuthState.Restoring,
        is AuthState.Loading,
        -> {
            LoadingState(
                label = "Restoring your session…",
                modifier = modifier,
            )
        }

        is AuthState.SignedIn -> {
            when (uiState) {
                is GroupsUiState.Loading -> {
                    LoadingState(
                        label = "Loading your groups…",
                        modifier = modifier,
                    )
                }

                is GroupsUiState.Error -> {
                    ErrorState(
                        title = "Couldn't load your groups",
                        description = uiState.message,
                        onRetry = onRetry,
                        modifier = modifier,
                    )
                }

                is GroupsUiState.Loaded -> {
                    if (uiState.groups.isEmpty()) {
                        EmptyState(
                            title = "No groups yet",
                            description = "Create a group or join one with an invitation code.",
                            modifier = modifier,
                        )
                    } else {
                        Column(
                            modifier =
                                modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .testTag(GroupTestTags.LIST),
                            verticalArrangement = Arrangement.spacedBy(Spacing.S12),
                        ) {
                            uiState.groups.forEach { myGroup ->
                                Card(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable { onOpenGroup(myGroup.group.id) }
                                            .testTag(GroupTestTags.GROUP_ITEM_PREFIX + myGroup.group.id),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(Spacing.S16),
                                        verticalArrangement = Arrangement.spacedBy(Spacing.S4),
                                    ) {
                                        Text(
                                            text = myGroup.group.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(Spacing.S8),
                                        ) {
                                            Text(
                                                text = memberCountLabel(myGroup.memberCount),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Text(
                                                text = roleLabel(myGroup.myRole),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.primary,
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
}

@Composable
private fun SignedOutGate(
    description: String?,
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = Size.ContentMaxWidth)
                    .padding(Spacing.S24),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.S16),
        ) {
            Text(
                text = "Sign in to see your groups",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = description ?: "Groups let you plan rides with people you trust.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(
                onClick = onSignIn,
                modifier = Modifier.testTag(GroupTestTags.SIGN_IN_CTA),
            ) {
                Text("Sign in", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/**
 * Create a group / join by invitation code. Success navigates to the new
 * group; failures surface as a banner with the exact policy reason.
 */
@Composable
fun CreateOrJoinGroupScreen(
    onJoined: (String) -> Unit,
    onCreated: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CreateOrJoinViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()

    var name by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }

    LaunchedEffect(uiState.joinedGroupId) {
        val joinedId = uiState.joinedGroupId ?: return@LaunchedEffect
        viewModel.consumeJoined()
        onJoined(joinedId)
    }
    LaunchedEffect(uiState.createdGroupId) {
        val createdId = uiState.createdGroupId ?: return@LaunchedEffect
        viewModel.consumeCreated()
        onCreated(createdId)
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
        Text(
            text = "Create or join",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag(GroupTestTags.TITLE),
        )

        OneShotMessage(uiState.message, onClear = { viewModel.consumeMessage() })

        if (uiState.busy) {
            LinearProgressIndicator(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .testTag(GroupTestTags.BUSY),
            )
        }

        Card(modifier = Modifier.widthIn(max = Size.ContentMaxWidth).fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(Spacing.S16),
                verticalArrangement = Arrangement.spacedBy(Spacing.S12),
            ) {
                Text(
                    text = "Create a group",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "You'll be its owner and the only one who can invite others.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(GroupTestTags.GROUP_NAME_FIELD),
                    label = { Text("Group name") },
                    singleLine = true,
                    enabled = !uiState.busy,
                    supportingText = {
                        Text("${name.trim().length}/$GROUP_NAME_MAX_LENGTH characters")
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                )
                Button(
                    onClick = { viewModel.createGroup(name) },
                    enabled = name.isNotBlank() && !uiState.busy,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(GroupTestTags.CREATE_GROUP_BUTTON),
                ) {
                    Text("Create group", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        Card(modifier = Modifier.widthIn(max = Size.ContentMaxWidth).fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(Spacing.S16),
                verticalArrangement = Arrangement.spacedBy(Spacing.S12),
            ) {
                Text(
                    text = "Join with a code",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(GroupTestTags.CODE_FIELD),
                    label = { Text("Invitation code") },
                    singleLine = true,
                    enabled = !uiState.busy,
                    keyboardOptions =
                        KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            imeAction = ImeAction.Done,
                        ),
                )
                Button(
                    onClick = { viewModel.preview(code) },
                    enabled = code.isNotBlank() && !uiState.busy,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(GroupTestTags.PREVIEW_BUTTON),
                ) {
                    Text("Preview code", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        uiState.preview?.let { preview ->
            InvitationPreviewCard(
                invitation = preview,
                busy = uiState.busy,
                onJoin = { viewModel.join(preview.code) },
                onDismiss = { viewModel.dismissPreview() },
            )
        }
    }
}

@Composable
private fun InvitationPreviewCard(
    invitation: GroupInvitation,
    busy: Boolean,
    onJoin: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier =
            modifier
                .widthIn(max = Size.ContentMaxWidth)
                .fillMaxWidth()
                .testTag(GroupTestTags.PREVIEW_CARD),
    ) {
        Column(
            modifier = Modifier.padding(Spacing.S16),
            verticalArrangement = Arrangement.spacedBy(Spacing.S12),
        ) {
            Text(
                text = "Join ${invitation.groupName}?",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text =
                    "Invited by " +
                        (invitation.invitedByName ?: "a group member") +
                        " · ${expiryLabel(invitation.expiresAt)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val displayStatus = invitation.displayStatusAt(Clock.System.now())
            if (displayStatus != InvitationDisplayStatus.PENDING) {
                Text(
                    text = displayStatusLabel(displayStatus),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag(GroupTestTags.PREVIEW_STATUS),
                )
            }
            Button(
                onClick = onJoin,
                enabled = !busy,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .testTag(GroupTestTags.JOIN_BUTTON),
            ) {
                Text("Join group", style = MaterialTheme.typography.labelLarge)
            }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag(GroupTestTags.DISMISS_PREVIEW_BUTTON),
            ) {
                Text("Not now")
            }
        }
    }
}

/**
 * Group detail: header, members, the owner's invitation section, and the
 * member's leave flow with an explicit confirmation step.
 */
@Composable
fun GroupDetailsScreen(
    groupId: String,
    onLeft: () -> Unit,
    onOpenRide: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: GroupDetailsViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()

    LaunchedEffect(groupId) { viewModel.load(groupId) }

    when (val state = uiState) {
        is GroupDetailsUiState.Loading -> {
            LoadingState(label = "Loading group…", modifier = modifier)
        }

        is GroupDetailsUiState.Error -> {
            ErrorState(
                title = "Couldn't open this group",
                description = state.message,
                onRetry = { viewModel.refresh() },
                modifier = modifier,
            )
        }

        is GroupDetailsUiState.Loaded -> {
            LaunchedEffect(state.leftGroup) {
                if (state.leftGroup) {
                    viewModel.consumeLeft()
                    onLeft()
                }
            }
            GroupDetailsContent(
                state = state,
                onLeave = { viewModel.leave() },
                onShowInvitation = { viewModel.showInvitation() },
                onRevokeInvitation = { viewModel.revokeInvitation() },
                onClearMessage = { viewModel.clearMessage() },
                onOpenRide = onOpenRide,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun GroupDetailsContent(
    state: GroupDetailsUiState.Loaded,
    onLeave: () -> Unit,
    onShowInvitation: () -> Unit,
    onRevokeInvitation: () -> Unit,
    onClearMessage: () -> Unit,
    onOpenRide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmLeave by remember { mutableStateOf(false) }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(Spacing.S16)
                .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.S16),
    ) {
        Text(
            text = state.details.group.name,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag(GroupTestTags.DETAILS_NAME),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.S8)) {
            Text(
                text = memberCountLabel(state.details.memberCount),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = roleLabel(state.details.myRole),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        OneShotMessage(state.message, onClearMessage)

        if (state.busy) {
            LinearProgressIndicator(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .testTag(GroupTestTags.BUSY),
            )
        }

        // Brick 6: opening the ride screen only reads authoritative ride
        // state — it never starts a ride (D-007).
        Button(
            onClick = onOpenRide,
            enabled = !state.busy,
            modifier =
                Modifier
                    .widthIn(max = Size.ContentMaxWidth)
                    .fillMaxWidth()
                    .testTag(GroupTestTags.OPEN_RIDE_BUTTON),
        ) {
            Text("Open ride", style = MaterialTheme.typography.labelLarge)
        }

        Card(modifier = Modifier.widthIn(max = Size.ContentMaxWidth).fillMaxWidth()) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(Spacing.S16)
                        .testTag(GroupTestTags.DETAILS_MEMBERS),
                verticalArrangement = Arrangement.spacedBy(Spacing.S8),
            ) {
                Text(
                    text = "Members",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                state.details.members.forEach { member ->
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .testTag(GroupTestTags.MEMBER_ITEM_PREFIX + member.uid),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = member.displayName ?: "Unnamed rider",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = roleLabel(member.role),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (state.details.myRole == MembershipRole.OWNER) {
            OwnerInvitationSection(
                invitation = state.invitation,
                busy = state.busy,
                onShowInvitation = onShowInvitation,
                onRevokeInvitation = onRevokeInvitation,
            )
            Text(
                text = "The owner stays in the group; a member can leave at any time.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag(GroupTestTags.OWNER_CANNOT_LEAVE),
            )
        } else {
            Button(
                onClick = { confirmLeave = true },
                enabled = !state.busy,
                modifier =
                    Modifier
                        .widthIn(max = Size.ContentMaxWidth)
                        .fillMaxWidth()
                        .testTag(GroupTestTags.LEAVE_BUTTON),
            ) {
                Text("Leave group", style = MaterialTheme.typography.labelLarge)
            }
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Leave this group?") },
            text = { Text("You'll need a new invitation code to come back.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmLeave = false
                        onLeave()
                    },
                    modifier = Modifier.testTag(GroupTestTags.LEAVE_CONFIRM_BUTTON),
                ) {
                    Text("Leave")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmLeave = false },
                    modifier = Modifier.testTag(GroupTestTags.LEAVE_CANCEL_BUTTON),
                ) {
                    Text("Stay")
                }
            },
        )
    }
}

@Composable
private fun OwnerInvitationSection(
    invitation: GroupInvitation?,
    busy: Boolean,
    onShowInvitation: () -> Unit,
    onRevokeInvitation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier =
            modifier
                .widthIn(max = Size.ContentMaxWidth)
                .fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(Spacing.S16),
            verticalArrangement = Arrangement.spacedBy(Spacing.S12),
        ) {
            Text(
                text = "Invitations",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (invitation == null) {
                Text(
                    text = "Share a one-time code so someone can join this group.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = onShowInvitation,
                    enabled = !busy,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(GroupTestTags.SHOW_INVITE_BUTTON),
                ) {
                    Text("Show invitation code", style = MaterialTheme.typography.labelLarge)
                }
            } else {
                Text(
                    text = invitation.code,
                    style = MaterialTheme.typography.headlineSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(GroupTestTags.INVITE_CODE),
                )
                Text(
                    text =
                        "Share this code. It works once " +
                            expiryLabel(invitation.expiresAt).lowercase() +
                            ", and only for someone who isn't in the group yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                TextButton(
                    onClick = onRevokeInvitation,
                    enabled = !busy,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(GroupTestTags.REVOKE_INVITE_BUTTON),
                ) {
                    Text("Cancel invitation")
                }
            }
        }
    }
}

/** One-shot banner: shown while set, auto-dismissed, and cleared by the ViewModel. */
@Composable
private fun OneShotMessage(
    message: String?,
    onClear: () -> Unit = {},
) {
    if (message == null) return
    Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        textAlign = TextAlign.Center,
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag(GroupTestTags.MESSAGE),
    )
    LaunchedEffect(message) {
        delay(6_000)
        onClear()
    }
}

private fun memberCountLabel(count: Int): String = if (count == 1) "1 member" else "$count members"

/** Display-only expiry wording; the authoritative deadline is enforced by storage rules. */
private fun expiryLabel(expiresAt: Instant): String {
    val remaining = expiresAt - Clock.System.now()
    return when {
        remaining.isNegative() -> "Expired"
        remaining.inWholeDays >= 1 -> "Expires in ${remaining.inWholeDays} days"
        remaining.inWholeHours >= 1 -> "Expires in ${remaining.inWholeHours} hours"
        else -> "Expires in ${remaining.inWholeMinutes} minutes"
    }
}

internal fun displayStatusLabel(status: InvitationDisplayStatus): String =
    when (status) {
        InvitationDisplayStatus.PENDING -> "Pending"
        InvitationDisplayStatus.EXPIRED -> "Expired"
        InvitationDisplayStatus.ACCEPTED -> "Used"
        InvitationDisplayStatus.REVOKED -> "Cancelled"
    }
