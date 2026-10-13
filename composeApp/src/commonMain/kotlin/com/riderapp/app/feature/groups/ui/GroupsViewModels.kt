package com.riderapp.app.feature.groups.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.feature.auth.domain.AuthState
import com.riderapp.app.feature.groups.domain.GroupDetails
import com.riderapp.app.feature.groups.domain.GroupError
import com.riderapp.app.feature.groups.domain.GroupInvitation
import com.riderapp.app.feature.groups.domain.GroupUseCases
import com.riderapp.app.feature.groups.domain.MembershipRole
import com.riderapp.app.feature.groups.domain.MyGroup
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Main list of the signed-in user's groups.
 *
 * The auth gate lives in the screen: [authState] decides between the sign-in
 * call-to-action and this content state. `loadedForUid` makes repeated
 * navigation back to the list idempotent — a cached list is shown instantly
 * instead of flickering through a loading state on every visit.
 */
class GroupsViewModel(
    private val groupUseCases: GroupUseCases,
    private val logger: AppLogger,
) : ViewModel() {
    val authState: StateFlow<AuthState> = groupUseCases.authState

    private val _uiState = MutableStateFlow<GroupsUiState>(GroupsUiState.Loading)
    val uiState: StateFlow<GroupsUiState> = _uiState.asStateFlow()

    private var loadedForUid: String? = null

    fun load(force: Boolean = false) {
        val uid = (authState.value as? AuthState.SignedIn)?.user?.uid
        if (uid == null) {
            // Screen shows the signed-out gate; keep the state honest (never a fake list).
            _uiState.value = GroupsUiState.Loading
            return
        }
        if (!force && loadedForUid == uid && _uiState.value is GroupsUiState.Loaded) {
            return
        }
        viewModelScope.launch {
            _uiState.value = GroupsUiState.Loading
            val result = groupUseCases.listMyGroups()
            result.fold(
                onSuccess = { data ->
                    loadedForUid = uid
                    _uiState.value = GroupsUiState.Loaded(data.value, data.fromCache)
                },
                onFailure = { error ->
                    logger.warn("Groups list failed at UI", mapOf("error" to describe(error)))
                    _uiState.value = GroupsUiState.Error(userMessage(error))
                },
            )
        }
    }

    /** Explicit refresh (retry button, pull-to-refresh style re-entry). */
    fun refresh() = load(force = true)
}

/** Content state for the groups list; the signed-out gate is handled by the screen. */
sealed interface GroupsUiState {
    data object Loading : GroupsUiState

    /**
     * Real memberships. Empty means genuinely no groups (never fabricated
     * demo groups). [fromCache] marks offline/cached data for honest labeling.
     */
    data class Loaded(
        val groups: List<MyGroup>,
        val fromCache: Boolean,
    ) : GroupsUiState

    data class Error(
        val message: String,
    ) : GroupsUiState
}

/**
 * Create-a-group and join-by-code surface.
 *
 * One-shots ([joinedGroupId], [createdGroupId], [message]) are consumed by the
 * screen after acting so a recomposition never replays navigation or a banner.
 */
class CreateOrJoinViewModel(
    private val groupUseCases: GroupUseCases,
    private val logger: AppLogger,
) : ViewModel() {
    private val _uiState = MutableStateFlow(CreateOrJoinUiState())
    val uiState: StateFlow<CreateOrJoinUiState> = _uiState.asStateFlow()

    fun createGroup(name: String) {
        if (_uiState.value.busy) return
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, message = null, preview = null) }
            val result = groupUseCases.createGroup(name)
            result.fold(
                onSuccess = { group ->
                    _uiState.update { it.copy(busy = false, createdGroupId = group.id) }
                },
                onFailure = { error ->
                    logger.warn("Group creation failed at UI", mapOf("error" to describe(error)))
                    _uiState.update { it.copy(busy = false, message = userMessage(error)) }
                },
            )
        }
    }

    /** Reads the invitation for a typed code so the user can review it before joining. */
    fun preview(code: String) {
        if (_uiState.value.busy) return
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, message = null, preview = null) }
            val result = groupUseCases.previewInvitation(code)
            result.fold(
                onSuccess = { data ->
                    _uiState.update { it.copy(busy = false, preview = data.value) }
                },
                onFailure = { error ->
                    logger.warn("Invitation preview failed at UI", mapOf("error" to describe(error)))
                    _uiState.update { it.copy(busy = false, message = userMessage(error)) }
                },
            )
        }
    }

    /** Redeems the previewed code and joins the group it points at. */
    fun join(previewedCode: String) {
        if (_uiState.value.busy) return
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, message = null) }
            val result = groupUseCases.redeemInvitation(previewedCode)
            result.fold(
                onSuccess = { group ->
                    _uiState.update { it.copy(busy = false, preview = null, joinedGroupId = group.id) }
                },
                onFailure = { error ->
                    logger.warn("Invitation redemption failed at UI", mapOf("error" to describe(error)))
                    _uiState.update { it.copy(busy = false, preview = null, message = userMessage(error)) }
                },
            )
        }
    }

    fun dismissPreview() {
        _uiState.update { it.copy(preview = null) }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }

    fun consumeJoined() {
        _uiState.update { it.copy(joinedGroupId = null) }
    }

    fun consumeCreated() {
        _uiState.update { it.copy(createdGroupId = null) }
    }
}

/** State for the create/join screen; all one-shot fields are nullable. */
data class CreateOrJoinUiState(
    val busy: Boolean = false,
    /** One-shot user-facing banner message. */
    val message: String? = null,
    /** Invitation preview awaiting the user's join/not-now decision. */
    val preview: GroupInvitation? = null,
    /** One-shot: group to open after a successful redemption. */
    val joinedGroupId: String? = null,
    /** One-shot: group to open after a successful creation. */
    val createdGroupId: String? = null,
)

/**
 * Group detail: members, the viewer's role, leaving, and the owner's
 * invitation section (show/create/revoke a single-use code).
 */
class GroupDetailsViewModel(
    private val groupUseCases: GroupUseCases,
    private val logger: AppLogger,
) : ViewModel() {
    private val _uiState = MutableStateFlow<GroupDetailsUiState>(GroupDetailsUiState.Loading)
    val uiState: StateFlow<GroupDetailsUiState> = _uiState.asStateFlow()

    private var loadedGroupId: String? = null

    /** Loads once per [groupId] unless [force]; screens call it from LaunchedEffect. */
    fun load(
        groupId: String,
        force: Boolean = false,
    ) {
        if (groupId.isBlank()) {
            _uiState.value = GroupDetailsUiState.Error(userMessage(GroupError.GroupNotFound()))
            return
        }
        if (!force && loadedGroupId == groupId && _uiState.value is GroupDetailsUiState.Loaded) {
            return
        }
        viewModelScope.launch {
            _uiState.value = GroupDetailsUiState.Loading
            val result = groupUseCases.getGroupDetails(groupId)
            result.fold(
                onSuccess = { data ->
                    loadedGroupId = groupId
                    _uiState.value = GroupDetailsUiState.Loaded(data.value, data.fromCache)
                },
                onFailure = { error ->
                    logger.warn("Group details failed at UI", mapOf("error" to describe(error), "groupId" to groupId))
                    _uiState.value = GroupDetailsUiState.Error(userMessage(error))
                },
            )
        }
    }

    fun refresh() = load(groupId = loadedGroupId.orEmpty(), force = true)

    /** Removes the viewer's own membership (members only — owners get a policy error). */
    fun leave() {
        val loaded = _uiState.value as? GroupDetailsUiState.Loaded ?: return
        if (loaded.busy) return
        val groupId = loaded.details.group.id
        val role = loaded.details.myRole
        viewModelScope.launch {
            updateLoaded { it.copy(busy = true, message = null) }
            val result = groupUseCases.leaveGroup(groupId, role)
            result.fold(
                onSuccess = {
                    updateLoaded { it.copy(busy = false, leftGroup = true) }
                },
                onFailure = { error ->
                    logger.warn("Leave group failed at UI", mapOf("error" to describe(error), "groupId" to groupId))
                    updateLoaded { it.copy(busy = false, message = userMessage(error)) }
                },
            )
        }
    }

    /**
     * Owner action: show the invitation section — reusing the group's active
     * code when one exists, otherwise minting a fresh one.
     */
    fun showInvitation() {
        val loaded = _uiState.value as? GroupDetailsUiState.Loaded ?: return
        if (loaded.busy) return
        val groupId = loaded.details.group.id
        val role = loaded.details.myRole
        viewModelScope.launch {
            updateLoaded { it.copy(busy = true, message = null) }
            val result = groupUseCases.showInvitation(groupId, role)
            result.fold(
                onSuccess = { invitation ->
                    updateLoaded { it.copy(busy = false, invitation = invitation) }
                },
                onFailure = { error ->
                    logger.warn("Show invitation failed at UI", mapOf("error" to describe(error), "groupId" to groupId))
                    updateLoaded { it.copy(busy = false, message = userMessage(error)) }
                },
            )
        }
    }

    /** Cancels the displayed code; the code stops being redeemable immediately. */
    fun revokeInvitation() {
        val loaded = _uiState.value as? GroupDetailsUiState.Loaded ?: return
        val code = loaded.invitation?.code ?: return
        if (loaded.busy) return
        val groupId = loaded.details.group.id
        val role = loaded.details.myRole
        viewModelScope.launch {
            updateLoaded { it.copy(busy = true, message = null) }
            val result = groupUseCases.revokeInvitation(code, role)
            result.fold(
                onSuccess = {
                    updateLoaded {
                        it.copy(
                            busy = false,
                            invitation = null,
                            message = "Invitation cancelled.",
                        )
                    }
                },
                onFailure = { error ->
                    logger.warn("Revoke invitation failed at UI", mapOf("error" to describe(error), "groupId" to groupId))
                    updateLoaded { it.copy(busy = false, message = userMessage(error)) }
                },
            )
        }
    }

    fun clearMessage() {
        updateLoaded { it.copy(message = null) }
    }

    fun consumeLeft() {
        updateLoaded { it.copy(leftGroup = false) }
    }

    private fun updateLoaded(transform: (GroupDetailsUiState.Loaded) -> GroupDetailsUiState.Loaded) {
        _uiState.update { current ->
            val loaded = current as? GroupDetailsUiState.Loaded ?: return@update current
            transform(loaded)
        }
    }
}

/** Content state for the group detail screen. */
sealed interface GroupDetailsUiState {
    data object Loading : GroupDetailsUiState

    data class Loaded(
        val details: GroupDetails,
        val fromCache: Boolean,
        val busy: Boolean = false,
        /** One-shot user-facing banner. */
        val message: String? = null,
        /** The invitation code currently displayed in the owner section. */
        val invitation: GroupInvitation? = null,
        /** One-shot: the viewer just left and the screen should navigate back. */
        val leftGroup: Boolean = false,
    ) : GroupDetailsUiState

    data class Error(
        val message: String,
    ) : GroupDetailsUiState
}

private fun userMessage(throwable: Throwable?): String =
    when (throwable) {
        is GroupError -> throwable.toUserMessage()
        else -> "Something went wrong. Please try again."
    }

/** Log-safe failure description: class name only, never the payload-bearing message. */
private fun describe(throwable: Throwable?): String =
    when (throwable) {
        null -> "none"
        is GroupError -> throwable::class.simpleName ?: "GroupError"
        else -> throwable::class.simpleName ?: "unknown"
    }

internal fun roleLabel(role: MembershipRole): String =
    when (role) {
        MembershipRole.OWNER -> "Owner"
        MembershipRole.MEMBER -> "Member"
    }
